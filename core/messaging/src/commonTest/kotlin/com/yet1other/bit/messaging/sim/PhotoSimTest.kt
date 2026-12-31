package com.yet1other.bit.messaging.sim

import com.yet1other.bit.crypto.Sha256
import com.yet1other.bit.database.message.MessageDao
import com.yet1other.bit.database.message.model.NewMedia
import com.yet1other.bit.database.message.model.NewOutgoing
import com.yet1other.bit.database.message.model.NewOwnPhoto
import com.yet1other.bit.database.message.model.NewPart
import com.yet1other.bit.database.message.model.OwnEdit
import com.yet1other.bit.domain.photo.Photo
import com.yet1other.bit.domain.photo.PhotoLimits
import com.yet1other.bit.mesh.MeshRouter
import com.yet1other.bit.mesh.ReceivedPacket
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.messaging.model.EditTextResult
import com.yet1other.bit.messaging.model.SendPhotosResult
import com.yet1other.bit.messaging.voice.VoiceParts
import com.yet1other.bit.protocol.PeerCapabilities
import com.yet1other.bit.testing.SimAir
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest

/**
 * Photos over the simulated mesh (ADR-049 §2): an album arrives whole, waits for a peer that does not take photos, and
 * what is no clean JPEG is broken.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PhotoSimTest {
    /** What this build announces by itself. */
    private val takesPhotos = PeerCapabilities.SUPPORTED

    /** A build from before photos. */
    private val noPhotos =
        PeerCapabilities(
            PeerCapabilities.SUPPORTED.features and (PeerCapabilities.PHOTO or PeerCapabilities.FILE).inv(),
        )

    private suspend fun TestScope.linked(
        seed: Long,
        b: PeerCapabilities = takesPhotos,
        wrapB: (MeshRouter) -> MeshRouter = { it },
    ): Pair<SimNode, SimNode> {
        val air = SimAir(backgroundScope, seed) { testScheduler.currentTime }
        val nodes =
            SimNode("A", air, this, seed * 31 + 1, capabilities = takesPhotos) to
                SimNode("B", air, this, seed * 31 + 2, capabilities = b, wrapRouter = wrapB)
        nodes.toList().forEach { it.start() }
        awaitUntil("a session both ways", maxMs = 60_000) {
            nodes.toList().all { it.runtime.nearby.value.isNotEmpty() }
        }
        return nodes
    }

    /** Neither phone is told what to announce: this fails when the build stops announcing photos. */
    @Test
    fun aPhotoArrivesBetweenTwoPhonesOfThisBuild() =
        runTest(timeout = 10.minutes) {
            val air = SimAir(backgroundScope, 159) { testScheduler.currentTime }
            val (a, b) =
                listOf("A", "B").mapIndexed { n, name -> SimNode(name, air, this, 159L * 31 + n).also { it.start() } }
            awaitUntil("a session both ways", maxMs = 60_000) {
                listOf(a, b).all { it.runtime.nearby.value.isNotEmpty() }
            }
            val sent = photo(20_000)
            val id = a.sendPhotos(a.chatWith(b), listOf(sent), "the sea").single()
            awaitUntil("whole at B") { b.mediaState(id) == "COMPLETE" }
            assertContentEquals(sent.jpeg, b.mediaContent(id))
            awaitUntil("Delivered") { a.status(id) == "DELIVERED" }
        }

    private fun photo(size: Int, width: Int = 24, height: Int = 16) = Photo(jpegOf(size), width, height, "LEHV6nWB2yk8")

    @Test
    fun anAlbumArrivesWholeWithItsCaptionOnTheFirst() =
        runTest(timeout = 10.minutes) {
            val (a, b) = linked(141)
            val photos = listOf(photo(Photo.MAX_BYTES), photo(8_192), photo(8_193))

            val ids = a.sendPhotos(a.chatWith(b), photos, " the sea ")

            assertEquals(3, ids.size)
            awaitUntil("the messages are there before the pictures", stepMs = 50) { ids.all { b.photo(it) != null } }
            assertEquals("RECEIVING", b.mediaState(ids[0]))
            awaitUntil("the album is whole at B") { ids.all { b.mediaState(it) == "COMPLETE" } }
            ids.zip(photos) { id, photo -> assertContentEquals(photo.jpeg, b.mediaContent(id)) }
            assertEquals(listOf("the sea", "", ""), b.texts(b.chatWith(a)))
            val places = ids.map { id ->
                assertEquals(a.photo(id), b.photo(id))
                b.photo(id).orEmpty().removePrefix("24x16 LEHV6nWB2yk8 ").split(" ")
            }
            assertEquals(1, places.map { it[0] }.toSet().size, "one album")
            assertEquals(listOf("0/3", "1/3", "2/3"), places.map { it[1] })
            awaitUntil("Delivered at A") {
                ids.all { a.status(it) == "DELIVERED" } && a.runtime.diagnostics().openDeliveries == 0
            }
            assertEquals(16 + 1 + 2, b.runtime.diagnostics().inbox.partsStored)
        }

    @Test
    fun aPeerThatDoesNotTakePhotosIsSentNeitherTheMessageNorAPart() =
        runTest(timeout = 10.minutes) {
            val (a, b) = linked(142, b = noPhotos)

            val id = a.sendPhotos(a.chatWith(b), listOf(photo(9_000)), "later").single()
            a.send(a.chatWith(b), "a text goes")
            awaitUntil("the text") { "a text goes" in b.received() }
            advanceTimeBy(2 * 60_000L)
            assertNull(b.mediaState(id))
            assertEquals(0, b.runtime.diagnostics().inbox.run { partsStored + partsBeforeTheirMessage })

            b.kill()
            b.capabilities = takesPhotos
            b.start()
            awaitUntil("the photo after an update") { b.mediaState(id) == "COMPLETE" }
            assertNull(
                b.photo(id)?.substringAfter("LEHV6nWB2yk8", missingDelimiterValue = "?")?.ifEmpty { null },
                "alone, so no album",
            )
        }

    @Test
    fun aPhotoWaitsAtTheSenderWhileThereIsNoRoomAndATextArrives() =
        runTest(timeout = 10.minutes) {
            val (a, b) = linked(158)
            val sent = photo(20_000)
            b.hasRoom = false
            val id = a.sendPhotos(a.chatWith(b), listOf(sent), "the sea").single()
            a.send(a.chatWith(b), "a text")

            awaitUntil("the parts came") { b.runtime.diagnostics().inbox.partsWithoutSpace >= 3 }
            assertEquals("RECEIVING" to 0L, b.mediaState(id) to b.mediaParts(id))
            assertEquals(listOf("the sea", "a text"), b.texts(b.chatWith(a)), "its bubble is there")
            advanceTimeBy(60_000)
            assertEquals("SENT", a.status(id))

            b.hasRoom = true
            awaitUntil("whole once there is room", maxMs = 6 * 60_000) { b.mediaState(id) == "COMPLETE" }
            assertContentEquals(sent.jpeg, b.mediaContent(id))
            awaitUntil("Delivered at A") { a.status(id) == "DELIVERED" }
        }

    @Test
    fun aPhotoSentAgainAfter72HoursArrivesWhole() =
        runTest(timeout = 10.minutes) {
            var deaf = true
            val (a, b) =
                linked(
                    143,
                    wrapB = { router ->
                        object : MeshRouter by router {
                            override val received: Flow<ReceivedPacket> =
                                router.received.filter {
                                    !(deaf && it.type == PacketType.NoiseTransport && it.payload.size > 2_000)
                                }
                        }
                    },
                )
            val chat = a.chatWith(b)
            val sent = photo(20_000)
            val id = a.sendPhotos(chat, listOf(sent), "caption").single()
            awaitUntil("the message at B") { b.mediaState(id) == "RECEIVING" }
            a.kill()
            b.kill()
            a.wallShiftMs += VoiceParts.PERIOD_MS
            b.wallShiftMs += VoiceParts.PERIOD_MS
            a.start()
            b.start()
            assertEquals("FAILED", a.status(id))
            assertEquals("BROKEN", b.mediaState(id))

            deaf = false
            check(a.sendAgain(chat, id))
            awaitUntil("the photo is whole at B") { b.mediaState(id) == "COMPLETE" }
            assertContentEquals(sent.jpeg, b.mediaContent(id))
            awaitUntil("Delivered at A") { a.status(id) == "DELIVERED" }
            assertEquals(listOf("caption"), b.texts(b.chatWith(a)))
        }

    @Test
    fun anAlbumDeletedForEveryoneIsGoneOnBothPhones() =
        runTest(timeout = 10.minutes) {
            val (a, b) = linked(144)
            val ids = a.sendPhotos(a.chatWith(b), listOf(photo(100_000), photo(100_000)))
            awaitUntil("a part at B") { b.mediaParts(ids[0]) > 0 }

            a.delete(*ids.toTypedArray())

            awaitUntil("gone at B") { ids.all { b.mediaState(it) == null } }
            advanceTimeBy(5 * 60_000L)
            assertEquals(0, a.runtime.diagnostics().openDeliveries)
            assertEquals(emptyList(), b.texts(b.chatWith(a)), "no late part brings one back")
        }

    @Test
    fun aCaptionIsChangedAndTakenAwayOnBothPhones() =
        runTest(timeout = 10.minutes) {
            val (a, b) = linked(149)
            val chat = a.chatWith(b)
            suspend fun both() = a.texts(chat) to b.texts(b.chatWith(a))
            val id = a.sendPhotos(chat, listOf(photo(9_000)), "first").single()
            val text = a.send(chat, "a text")
            awaitUntil("Delivered") { a.status(id) == "DELIVERED" && a.status(text) == "DELIVERED" }

            a.edit(chat, id, " second ")
            awaitUntil("changed") { both() == listOf("second*", "a text").let { it to it } }
            assertEquals(EditTextResult.Invalid, a.runtime.editText(chat, id, "a".repeat(1_025)))
            a.edit(chat, id, " ")
            awaitUntil("taken away") { both() == listOf("*", "a text").let { it to it } }

            assertEquals(EditTextResult.Invalid, a.runtime.editText(chat, text, " "))
            assertEquals("COMPLETE", b.mediaState(id), "the picture stays")
        }

    /** A has no limit of its own: its EDIT is valid on the wire, as a text may be this long. */
    @Test
    fun aReceivedCaptionOverTheLimitIsAckedAndNotShown() =
        runTest(timeout = 10.minutes) {
            val air = SimAir(backgroundScope, 152) { testScheduler.currentTime }
            val noLimit = { dao: MessageDao ->
                object : MessageDao by dao {
                    override suspend fun editOwn(
                        edit: OwnEdit,
                        allowed: (sentAtMs: Long) -> Boolean,
                        nextVersion: (lastVersion: Long?) -> Long,
                        encode: (version: Long, text: String) -> ByteArray,
                    ) =
                        dao.editOwn(
                            edit.run { OwnEdit(chatId, target, text, eventId, nowMs, expiresAtMs, caption = text) },
                            allowed,
                            nextVersion,
                            encode,
                        )
                }
            }
            val a =
                SimNode("A", air, this, 152 * 31 + 1, capabilities = takesPhotos, wrapMessages = noLimit).also {
                    it.start()
                }
            val b = SimNode("B", air, this, 152 * 31 + 2, capabilities = takesPhotos).also { it.start() }
            awaitUntil("a session both ways", maxMs = 60_000) {
                listOf(a, b).all { it.runtime.nearby.value.isNotEmpty() }
            }
            val id = a.sendPhotos(a.chatWith(b), listOf(photo(1_000)), "first").single()
            awaitUntil("Delivered") { a.status(id) == "DELIVERED" }

            assertEquals(EditTextResult.Done, a.runtime.editText(a.chatWith(b), id, "a".repeat(1_025)))
            awaitUntil("the edit at B") { b.runtime.diagnostics().inbox.editsIgnored == 1L }
            assertEquals(listOf("first"), b.texts(b.chatWith(a)))
            assertEquals(EditTextResult.Done, a.runtime.editText(a.chatWith(b), id, "a".repeat(1_024)))
            awaitUntil("one at the limit") { b.texts(b.chatWith(a)) == listOf("a".repeat(1_024) + "*") }
        }

    /** B has never had the photo when its caption changes. */
    @Test
    fun aCaptionChangedWhileThePhotoWaitsGoesWithItAndIsNotEdited() =
        runTest(timeout = 10.minutes) {
            val (a, b) = linked(150, b = noPhotos)
            val chat = a.chatWith(b)
            val id = a.sendPhotos(chat, listOf(photo(9_000)), "first").single()
            advanceTimeBy(60_000)

            a.edit(chat, id, "second")
            b.kill()
            b.capabilities = takesPhotos
            b.start()

            awaitUntil("the photo") { b.mediaState(id) == "COMPLETE" }
            assertEquals(listOf("second") to listOf("second"), a.texts(chat) to b.texts(b.chatWith(a)))
        }

    @Test
    fun aPhotoGoesOverARelayThatDoesNotTakePhotosItself() =
        runTest(timeout = 10.minutes) {
            val air = SimAir(backgroundScope, 146) { testScheduler.currentTime }
            val a = SimNode("A", air, this, 146 * 31 + 1, capabilities = takesPhotos).also { it.start() }
            val r = SimNode("R", air, this, 146 * 31 + 3, capabilities = noPhotos).also { it.start() }
            val b = SimNode("B", air, this, 146 * 31 + 2, capabilities = takesPhotos).also { it.start() }
            awaitUntil("A and B have a session", maxMs = 60_000) {
                b.self in a.runtime.nearby.value && a.self in b.runtime.nearby.value
            }
            air.setInRange("A", "B", false)
            awaitUntil("A and B only through R", maxMs = 60_000) {
                b.self !in a.runtime.nearby.value && listOf(a, b).all { r.self in it.runtime.nearby.value }
            }
            val sent = photo(20_000)

            val id = a.sendPhotos(a.chatWith(b), listOf(sent)).single()

            awaitUntil("whole over R") { b.mediaState(id) == "COMPLETE" }
            assertContentEquals(sent.jpeg, b.mediaContent(id))
            awaitUntil("Delivered at A") { a.status(id) == "DELIVERED" }
            assertNull(r.mediaState(id))
        }

    /** A phone that sends whatever it likes: the hash and the size of its message match what it sends. */
    private fun sending(jpeg: ByteArray) = { dao: MessageDao ->
        object : MessageDao by dao {
            override suspend fun insertOutgoingPhotos(
                photos: List<NewOwnPhoto>,
                encodePart: (NewOutgoing, NewPart) -> ByteArray,
            ) =
                dao.insertOutgoingPhotos(
                    photos.map { own ->
                        val part = NewPart(0, own.parts.first().partId, jpeg)
                        NewOwnPhoto(
                            own.message,
                            own.media.run { NewMedia(mime, jpeg.size, 1, Sha256.hash(jpeg), photo = photo) },
                            listOf(part),
                        )
                    },
                    encodePart,
                )
        }
    }

    @Test
    fun aPhotoWithMetadataOrOfAnotherSizeIsBrokenAtTheReceiver() =
        runTest(timeout = 10.minutes) {
            val clean = jpegOf(1_000)
            val exif = clean.copyOf(20) + byteArrayOf(-1, 0xE1.toByte(), 0, 4, 1, 1) + clean.copyOfRange(20, clean.size)
            for ((seed, forged) in listOf(147L to exif, 148L to "no picture".encodeToByteArray())) {
                val air = SimAir(backgroundScope, seed) { testScheduler.currentTime }
                val a =
                    SimNode("A", air, this, seed * 31 + 1, capabilities = takesPhotos, wrapMessages = sending(forged))
                        .also { it.start() }
                val b = SimNode("B", air, this, seed * 31 + 2, capabilities = takesPhotos).also { it.start() }
                awaitUntil("a session both ways", maxMs = 60_000) {
                    listOf(a, b).all { it.runtime.nearby.value.isNotEmpty() }
                }

                val id = a.sendPhotos(a.chatWith(b), listOf(photo(1_000))).single()

                awaitUntil("broken at B") { b.mediaState(id) == "BROKEN" }
                assertNull(b.mediaContent(id))
                assertEquals(0, b.mediaParts(id), "nothing of it is kept")
                advanceTimeBy(60_000)
                assertEquals("SENT", a.status(id), "never Delivered")
                listOf(a, b).forEach { it.kill() }
            }
        }

    @Test
    fun whatIsNoAlbumOfCleanPhotosIsRefusedAndNothingIsStored() =
        runTest(timeout = 10.minutes) {
            val (a, b) = linked(145)
            val chat = a.chatWith(b)
            val good = photo(9_000)
            val comment = byteArrayOf(-1, 0xFE.toByte(), 0, 4, 65, 65)
            val withComment = good.jpeg.copyOf(2) + comment + good.jpeg.copyOfRange(2, good.jpeg.size)
            val refused =
                mapOf(
                    "none" to (emptyList<Photo>() to ""),
                    "eleven" to (List(PhotoLimits.MAX_ALBUM + 1) { good } to ""),
                    "a long caption" to (listOf(good) to "я".repeat(513)),
                    "a comment in the second" to (listOf(good, Photo(withComment, 24, 16, good.blurhash)) to ""),
                    "another size than the frame" to (listOf(photo(9_000, width = 16, height = 24)) to ""),
                    "a blurhash the wire refuses" to (listOf(Photo(good.jpeg, 24, 16, "short")) to ""),
                )

            for ((what, album) in refused) assertEquals(
                SendPhotosResult.Invalid,
                a.runtime.sendPhotos(chat, album.first, album.second),
                what,
            )
            assertEquals(SendPhotosResult.NoSuchChat, a.runtime.sendPhotos(chat + 100, listOf(good)))

            assertEquals(emptyList(), a.texts(chat))
            assertEquals(0, a.runtime.diagnostics().openDeliveries)
        }
}

/** 24 x 16, written by libjpeg, 360 B. */
private val SMALL: ByteArray =
    Base64.decode(
        "/9j/4AAQSkZJRgABAQAAAQABAAD/2wBDABALDA4MChAODQ4SERATGCgaGBYWGDEjJR0oOjM9PDkzODdASFxOQERXRTc4UG1RV19iZ2hnPk1xeXBkeFxlZ2P/" +
            "wAALCAAQABgBAREA/8QAHwAAAQUBAQEBAQEAAAAAAAAAAAECAwQFBgcICQoL/8QAtRAAAgEDAwIEAwUFBAQAAAF9AQIDAAQRBRIhMUEGE1FhByJxFDKBkaEI" +
            "I0KxwRVS0fAkM2JyggkKFhcYGRolJicoKSo0NTY3ODk6Q0RFRkdISUpTVFVWV1hZWmNkZWZnaGlqc3R1dnd4eXqDhIWGh4iJipKTlJWWl5iZmqKjpKWmp6ip" +
            "qrKztLW2t7i5usLDxMXGx8jJytLT1NXW19jZ2uHi4+Tl5ufo6erx8vP09fb3+Pn6/9oACAEBAAA/AOUhsfar0Nh7Vdh072q1BY+1aMFh04q8loE425PpX//Z",
    )

/**
 * A JPEG of 24 x 16 px and [size] bytes. The rest is in its scan, where a decoder skips what no pixel uses, and
 * different at every place, so that swapped parts show.
 */
internal fun jpegOf(size: Int): ByteArray =
    SMALL.copyOf(SMALL.size - 2) +
        ByteArray(size - SMALL.size) { ((it xor (it shr 7)) % 251).toByte() } +
        SMALL.copyOfRange(SMALL.size - 2, SMALL.size)
