package com.yet1other.bit.messaging.sim

import com.yet1other.bit.common.bytes.toBytes
import com.yet1other.bit.crypto.Fingerprint
import com.yet1other.bit.crypto.group.GroupChain
import com.yet1other.bit.crypto.group.GroupEpochKeys
import com.yet1other.bit.crypto.group.GroupOuter
import com.yet1other.bit.database.group.model.GroupPerson
import com.yet1other.bit.database.group.model.GroupState
import com.yet1other.bit.domain.group.model.CreateGroupResult
import com.yet1other.bit.domain.group.model.GroupChangeResult
import com.yet1other.bit.domain.storage.NotStoredException
import com.yet1other.bit.mesh.MeshRouter
import com.yet1other.bit.mesh.wire.GroupMessage
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.messaging.group.GroupInner
import com.yet1other.bit.messaging.group.GroupList
import com.yet1other.bit.messaging.group.GroupPadding
import com.yet1other.bit.messaging.group.model.GroupHead
import com.yet1other.bit.messaging.inner.GroupPayload
import com.yet1other.bit.messaging.inner.InnerPayload
import com.yet1other.bit.messaging.model.MessageId
import com.yet1other.bit.protocol.PeerCapabilities
import com.yet1other.bit.testing.SimAir
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.PeerId
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

/** Members and creators that send what the engine never would: what it costs the others is bounded. */
@OptIn(ExperimentalCoroutinesApi::class)
class GroupLiarSimTest {

    private suspend fun TestScope.met(vararg nodes: SimNode) {
        nodes.forEach { it.start() }
        nodes.drop(1).forEach { nodes[0].send(nodes[0].chatWith(it), "hello") }
        awaitUntil("everybody has a session with the first") {
            nodes[0].invitable().containsAll(nodes.drop(1).map { it.self })
        }
    }

    /** Calls [count] for each payload to one phone that is longer than [than]; more than 300 B is a list. */
    private fun longOnes(than: Int, count: () -> Unit): (MeshRouter) -> MeshRouter = { router ->
        object : MeshRouter by router {
            override fun sendDirected(to: PeerId, type: PacketType, payload: ByteArray, padded: Boolean) =
                router.sendDirected(to, type, payload, padded).also { if (payload.size > than) count() }

            override fun sendDirected(to: PeerId, type: PacketType, payload: ByteArray, padded: Boolean, via: LinkId?) =
                router.sendDirected(to, type, payload, padded, via).also { if (payload.size > than) count() }
        }
    }

    private suspend fun TestScope.group(vararg nodes: SimNode) {
        met(*nodes)
        nodes[0].createGroup("Trip", *nodes.drop(1).toTypedArray())
        awaitUntil("asked") { nodes.all { it.group() != null } }
        nodes.drop(1).forEach { it.join() }
        awaitUntil("everybody knows that all joined") {
            nodes.all { node -> node.groups.peopleNow(node.group()!!.chat_id).all { it.joined_epoch != null } }
        }
        testScheduler.advanceTimeBy(30_000)
    }

    private val random = Random(7)

    private fun id() = MessageId.of(random.nextBytes(MessageId.SIZE))

    private suspend fun SimNode.tell(to: SimNode, payload: GroupPayload) =
        sessions.send(to.self, InnerPayload.encode(payload))

    private suspend fun SimNode.answer(to: SimNode, revision: Long, declined: Boolean = false) =
        tell(to, GroupPayload.Answer(id(), to.group()!!.group_id, revision, declined))

    private suspend fun SimNode.people() =
        groups.peopleNow(group()!!.chat_id).map {
            GroupPerson(it.idx.toInt(), it.since, it.fingerprint, it.noise_key, it.signing_key, it.nickname)
        }

    /** A list as this phone, its creator, signs it: whatever is in it. [avatar]: said, not signed. */
    private suspend fun SimNode.order(
        to: SimNode,
        revision: Long,
        epoch: Long,
        list: List<GroupPerson>,
        name: String? = null,
        avatar: Int? = null,
    ) {
        val people = list.sortedBy { it.index }
        val row = group()!!
        val key = random.nextBytes(32)
        val check = GroupEpochKeys.of(row.group_id, epoch, key).keyCheck
        val signature =
            GroupList(name ?: row.name, row.avatar.toInt(), revision, epoch, people)
                .sign(epochs().own.signing.privateKey, row.group_id, check)
        tell(
            to,
            GroupPayload.Invite(
                id(),
                row.nonce,
                revision,
                epoch,
                name ?: row.name,
                avatar ?: row.avatar.toInt(),
                key,
                people,
                signature,
                setOf(0),
            ),
        )
    }

    @Test
    fun aHundredAnswersMakeOneEpochAndOneList() =
        runTest(timeout = 2.minutes) {
            val air = SimAir(backgroundScope, 61) { testScheduler.currentTime }
            var big = 0
            val a = groupNode("A", air, this, 611, wrapRouter = longOnes(300) { big++ })
            val b = groupNode("B", air, this, 612)
            val c = groupNode("C", air, this, 613)
            met(a, c)
            b.start()
            a.send(a.chatWith(b), "hello")
            awaitUntil("met") { b.self in a.invitable() }
            a.createGroup("Trip", b, c)
            awaitUntil("asked") { b.group() != null && c.group() != null }
            // C has not joined: no word of theirs makes an epoch.
            c.answer(a, 5)
            testScheduler.advanceTimeBy(2_000)
            assertEquals(1, a.group()!!.revision)
            b.join()
            awaitUntil("B is in") { a.groups.peopleNow(a.group()!!.chat_id).count { it.joined_epoch != null } == 2 }
            repeat(100) {
                b.answer(a, a.group()!!.revision + 5)
                testScheduler.advanceTimeBy(500)
            }
            assertEquals(7L to 7L, a.group()!!.let { it.revision to it.epoch })
            testScheduler.advanceTimeBy(30_000)
            big = 0
            repeat(100) {
                b.answer(a, 1)
                testScheduler.advanceTimeBy(500)
            }
            assertTrue(big in 0..2, "the list went out $big times")
            // An hour later it is heard again.
            testScheduler.advanceTimeBy(3_600_000)
            val before = a.group()!!.revision
            b.answer(a, before + 5)
            testScheduler.advanceTimeBy(5_000)
            assertEquals(before + 6, a.group()!!.revision)
            assertEquals(before + 6, b.group()!!.revision)
        }

    /** "No" to the first invitation, heard after the second one. */
    @Test
    fun aLateNoIsNotOneToTheNewInvitation() =
        runTest(timeout = 2.minutes) {
            val air = SimAir(backgroundScope, 62) { testScheduler.currentTime }
            val a = groupNode("A", air, this, 621)
            val b = groupNode("B", air, this, 622)
            met(a, b)
            val chat = a.createGroup("Trip", b)
            awaitUntil("asked") { b.group() != null }
            a.runtime.groups.remove(chat, b.self)
            awaitUntil("taken back") { b.group() == null }
            a.runtime.groups.add(chat, setOf(b.self))
            awaitUntil("asked again") { b.group() != null }
            b.answer(a, 1, declined = true)
            testScheduler.advanceTimeBy(5_000)
            assertEquals(2, a.groups.peopleNow(chat).size)
            b.answer(a, a.group()!!.revision, declined = true)
            testScheduler.advanceTimeBy(5_000)
            assertEquals(1, a.groups.peopleNow(chat).size)
        }

    /** The creator signs lists that do not follow from the one before. */
    @Test
    fun aListWithOtherKeysForSomebodyKnownIsRefused() =
        runTest(timeout = 2.minutes) {
            val air = SimAir(backgroundScope, 63) { testScheduler.currentTime }
            val a = groupNode("A", air, this, 631)
            val b = groupNode("B", air, this, 632)
            val c = groupNode("C", air, this, 633)
            group(a, b, c)
            val creator = a.people().first()
            val (you, other) =
                listOf(b, c).map { node ->
                    a.people().single { PeerId(Fingerprint.peerId(it.fingerprint)) == node.self }
                }
            fun refused() = b.runtime.diagnostics().groups.listsRefused
            fun stranger(index: Int, since: Long): GroupPerson {
                val noise = random.nextBytes(32)
                val signing = random.nextBytes(32)
                return GroupPerson(index, since, Fingerprint.of(noise, signing), noise, signing, "X")
            }
            val before = b.groups.everybody(b.group()!!.chat_id).map { it.idx to it.nickname }
            val renamed =
                GroupPerson(other.index, other.since, other.fingerprint, other.noiseKey, other.signingKey, "Not C")
            for (bad in listOf(stranger(other.index, 1), renamed, stranger(5, 1))) {
                val count = refused()
                a.order(b, 2, 2, listOf(creator, you, bad))
                testScheduler.advanceTimeBy(2_000)
                assertEquals(count + 1, refused())
            }
            assertEquals(1, b.group()!!.revision)
            assertEquals(before, b.groups.everybody(b.group()!!.chat_id).map { it.idx to it.nickname })

            // C out, and then the same C once more.
            a.order(b, 2, 2, listOf(creator, you))
            testScheduler.advanceTimeBy(2_000)
            assertEquals(2, b.group()!!.revision)
            val count = refused()
            a.order(b, 3, 3, listOf(creator, you, other))
            testScheduler.advanceTimeBy(2_000)
            assertEquals(count + 1, refused())
            a.order(
                b,
                3,
                3,
                listOf(
                    creator,
                    you,
                    GroupPerson(other.index, 3, other.fingerprint, other.noiseKey, other.signingKey, other.nickname),
                ),
            )
            testScheduler.advanceTimeBy(2_000)
            assertEquals(3, b.group()!!.revision)
            assertEquals(0, b.runtime.diagnostics().groups.failures)
        }

    /** ADR-061: from somebody blocked no invitation comes, also not to a group this phone was in. */
    @Test
    fun aBlockedCreatorCannotAskAgain() =
        runTest(timeout = 2.minutes) {
            val air = SimAir(backgroundScope, 64) { testScheduler.currentTime }
            val a = groupNode("A", air, this, 641)
            val b = groupNode("B", air, this, 642)
            val c = groupNode("C", air, this, 643)
            group(a, b, c)
            val chat = a.group()!!.chat_id
            val others = a.people()
            a.runtime.groups.remove(chat, b.self)
            awaitUntil("out") { b.group()!!.membership == GroupState.REMOVED }
            val before = b.group()!!
            assertTrue(b.runtime.block(a.self))
            val refused = b.runtime.diagnostics().groups.listsRefused
            val again = others.map {
                if (PeerId(Fingerprint.peerId(it.fingerprint)) == b.self)
                    GroupPerson(it.index, 5, it.fingerprint, it.noiseKey, it.signingKey, it.nickname)
                else it
            }
            a.order(b, 5, 5, again)
            a.tell(b, GroupPayload.KeyUpdate(id(), before.group_id, 6, 6, ByteArray(8), ByteArray(32), ByteArray(64)))
            testScheduler.advanceTimeBy(5_000)
            assertEquals(refused + 2, b.runtime.diagnostics().groups.listsRefused)
            assertEquals(before.revision to GroupState.REMOVED, b.group()!!.let { it.revision to it.membership })

            b.runtime.unblock(a.self)
            a.order(b, 5, 5, again)
            testScheduler.advanceTimeBy(5_000)
            assertEquals(GroupState.INVITED, b.group()!!.membership)
        }

    /** Whoever invites can change the list as often as they like before the answer. */
    @Test
    fun aThousandListsBeforeJoinTakeNoRoom() =
        runTest(timeout = 4.minutes) {
            val air = SimAir(backgroundScope, 65) { testScheduler.currentTime }
            val a = groupNode("A", air, this, 651)
            val b = groupNode("B", air, this, 652)
            met(a, b)
            a.createGroup("Trip", b)
            awaitUntil("asked") { b.group() != null }
            val chat = b.group()!!.chat_id
            val (creator, you) = a.people()
            suspend fun order(revision: Long) =
                a.order(
                    b,
                    revision,
                    revision,
                    listOf(creator, you) +
                        (2..21).map { index ->
                            val noise = random.nextBytes(32)
                            val signing = random.nextBytes(32)
                            GroupPerson(index, revision, Fingerprint.of(noise, signing), noise, signing, "X")
                        },
                )
            // Fast ones: one in 10 s is taken.
            val start = testScheduler.currentTime
            for (revision in 2L..201) {
                order(revision)
                testScheduler.advanceTimeBy(500)
            }
            val taken = b.runtime.diagnostics().groups.listsRefused
            assertTrue(taken >= 200 - 11, "$taken refused in ${testScheduler.currentTime - start} ms")
            // Slow ones: all are, and the old ones go at once.
            for (revision in 202L..250) {
                order(revision)
                testScheduler.advanceTimeBy(10_500)
            }
            assertEquals(250, b.group()!!.revision)
            assertEquals(8, b.groups.epochsWithKeys().size)
            assertEquals(8, b.store.copy().getValue("group.index").split(',').size)
            val people = b.groups.everybody(chat).size
            assertTrue(people <= 2 + 9 * 20, "$people people")
            assertEquals(1, b.groupLines().size)
            b.join()
            testScheduler.advanceTimeBy(5_000)
            assertEquals(GroupState.MEMBER, b.group()!!.membership)
            assertEquals(0, b.runtime.diagnostics().groups.failures)
        }

    /** The change is stored; that an old key stays a little longer is no reason to say that it is not. */
    @Test
    fun aKeyStoreThatRefusesAfterTheChangeDoesNotMakeItFail() =
        runTest(timeout = 2.minutes) {
            val air = SimAir(backgroundScope, 66) { testScheduler.currentTime }
            val a = groupNode("A", air, this, 661)
            val b = groupNode("B", air, this, 662)
            val c = groupNode("C", air, this, 663)
            met(a, b, c)
            // C is away, so the key of the first epoch stays.
            c.kill()
            testScheduler.advanceTimeBy(1_000)
            val chat = a.createGroup("Trip", b, c)
            awaitUntil("asked") { b.group() != null }
            b.join()
            // The index, the two entries of the new epoch, and then the old key.
            var writes = 0
            a.store.onWrite = { if (++writes == 4) error("refused") }
            assertEquals(GroupChangeResult.Done, a.runtime.groups.remove(chat, c.self))
            assertEquals(4, writes)
            assertEquals(1, a.runtime.diagnostics().groups.failures)
            awaitUntil("B has it") { b.group()!!.revision == 2L }
            awaitUntil("the old key is gone") { a.epochs().open.all { it.key == null } }
        }

    /** Nothing of a change that the key store refuses is there, and the next one works. */
    @Test
    fun aKeyStoreThatRefusesTheNewKeysLeavesTheGroupAsItWas() =
        runTest(timeout = 2.minutes) {
            val air = SimAir(backgroundScope, 67) { testScheduler.currentTime }
            val a = groupNode("A", air, this, 671)
            val b = groupNode("B", air, this, 672)
            val c = groupNode("C", air, this, 673)
            group(a, b, c)
            val chat = a.group()!!.chat_id
            for (n in 1..3) {
                var writes = 0
                a.store.onWrite = { if (++writes == n) error("refused") }
                assertFailsWith<NotStoredException> { a.runtime.groups.remove(chat, c.self) }
                a.store.onWrite = {}
                assertEquals(1, a.group()!!.revision)
                assertEquals(3, a.groups.peopleNow(chat).size)
            }
            a.say("still here")
            awaitUntil("both have it") {
                b.groupTexts() == listOf("still here") && c.groupTexts() == listOf("still here")
            }
            assertEquals(GroupChangeResult.Done, a.runtime.groups.remove(chat, c.self))
            awaitUntil("C is out") { c.group()!!.membership == GroupState.REMOVED && b.group()!!.revision == 2L }
        }

    /** Its text is over 72 h old and nowhere any more; the one after it is new. */
    @Test
    fun aGapThatNobodyCanFillIsSkippedAndTheTickComes() =
        runTest(timeout = 4.minutes) {
            val air = SimAir(backgroundScope, 68) { testScheduler.currentTime }
            val a = groupNode("A", air, this, 681)
            val b = groupNode("B", air, this, 682)
            group(a, b)
            a.say("one")
            awaitUntil("B has it") { a.receipt("one") == "1/1" }
            b.kill()
            testScheduler.advanceTimeBy(60_000)
            a.say("gone")
            testScheduler.advanceTimeBy(75 * 3_600_000L)
            b.start()
            awaitUntil("met") { b.self in a.runtime.nearby.value }
            a.say("new")
            awaitUntil("B reads it, and A knows", maxMs = 5 * 60_000L) {
                b.groupTexts() == listOf("one", "new") && a.receipt("new") == "1/1"
            }
            suspend fun receipts() = listOf("one", "gone", "new").map { a.receipt(it) }
            assertEquals(listOf<String?>("1/1", "0/1", "1/1"), receipts(), "nobody can have the second one any more")
            val before = a.groupSaid.size + b.groupSaid.size
            testScheduler.advanceTimeBy(3_600_000)
            val said = a.groupSaid.size + b.groupSaid.size - before
            assertTrue(said <= 4, "$said packets in the hour after it")
            assertEquals(listOf<String?>("1/1", "0/1", "1/1"), receipts(), "B counts it as had by now")
            // Nothing is held back in either direction.
            b.say("back")
            a.say("and on")
            awaitUntil("both have both") { a.receipt("and on") == "1/1" && b.receipt("back") == "1/1" }
            assertEquals(0L to 0L, a.runtime.diagnostics().groups.failures to b.runtime.diagnostics().groups.failures)
        }

    /** What a member says to be over is over for its own texts, and nobody else's. */
    @Test
    fun nobodySaysOfAnotherOneThatItsTextsAreOver() =
        runTest(timeout = 2.minutes) {
            val air = SimAir(backgroundScope, 69) { testScheduler.currentTime }
            val a = groupNode("A", air, this, 691)
            val b = groupNode("B", air, this, 692)
            val liar = groupNode("L", air, this, 693)
            group(a, b, liar)
            val chat = b.group()!!.chat_id
            val epoch = liar.epochs().open.single()
            val index = epoch.byPeer.getValue(a.self)
            suspend fun seen() = b.groups.seenOfMember(chat, 1, b.epochs().open.single().me)
            val before = seen()
            val first = epoch.own.state.at(epoch.own.state.counter + 40)
            fun lie(n: Int, counters: Map<Int, Long>) {
                val key = first.at(first.counter + n)
                val inner = GroupPadding.pad(GroupInner.encode(GroupInner.Have(counters)))
                liar.mesh.broadcastGroup { stamp ->
                    GroupMessage(
                        GroupOuter.tag(epoch.tagKey, stamp.timestampMs),
                        GroupOuter.mask(
                            epoch.headKey,
                            stamp.sender.toBytes(),
                            stamp.timestampMs,
                            stamp.packetId.value.toBytes(),
                            GroupHead(GroupChain.State, key.counter).encode(),
                        ),
                        epoch.people.getValue(epoch.me).sender.seal(GroupChain.State, key, inner),
                    )
                }
            }
            lie(0, mapOf(index to 500L))
            testScheduler.advanceTimeBy(10_000)
            assertEquals(before, seen())
            a.say("heard")
            awaitUntil("B has it") { b.groupTexts() == listOf("heard") }

            // Of itself: too far is nothing, far is once in an hour, and it is hashed in steps.
            val tooFar = b.runtime.diagnostics().groups.tooFar
            lie(1, mapOf(epoch.me to 0xFFFF_FFF0))
            testScheduler.advanceTimeBy(5_000)
            lie(2, mapOf(epoch.me to 5_000L))
            testScheduler.advanceTimeBy(10_000)
            assertEquals(5_000, seen()[epoch.me])
            lie(3, mapOf(epoch.me to 9_000L))
            testScheduler.advanceTimeBy(10_000)
            assertEquals(5_000, seen()[epoch.me])
            assertEquals(tooFar + 2, b.runtime.diagnostics().groups.tooFar)
            a.say("still heard")
            awaitUntil("and on") { b.groupTexts() == listOf("heard", "still heard") }
        }

    /**
     * What follows a gap that stays fills each answer to who has it already: the text of the next author must come all
     * the same.
     */
    @Test
    fun aGapOfOneAuthorDoesNotHoldUpTheTextsOfAnother() =
        runTest(timeout = 4.minutes) {
            val air = SimAir(backgroundScope, 70) { testScheduler.currentTime }
            val a = groupNode("A", air, this, 701)
            val b = groupNode("B", air, this, 702)
            val c = groupNode("C", air, this, 703)
            val asker = groupNode("D", air, this, 704)
            group(a, b, c, asker)
            val byIndex = a.epochs().open.single().byPeer
            val (first, second) = listOf(b, c).sortedBy { byIndex.getValue(it.self) }
            asker.kill()
            first.say("nowhere")
            awaitUntil("the others have it") { listOf(a, second).all { "nowhere" in it.groupTexts() } }
            listOf(a, b, c).forEach {
                it.sql("DELETE FROM group_packet WHERE author = ${byIndex[first.self]} AND counter > 1")
            }
            asker.start()
            awaitUntil("back") { asker.self in a.runtime.nearby.value }
            val many = List(40) { "text $it" }
            many.forEach {
                first.say(it)
                testScheduler.advanceTimeBy(1_000)
            }
            awaitUntil("D has all but the first") { asker.groupTexts().containsAll(many) }
            asker.kill()
            second.say("hidden behind them")
            awaitUntil("A has it") { "hidden behind them" in a.groupTexts() }
            listOf(b, c).forEach { it.kill() }
            testScheduler.advanceTimeBy(60_000)
            asker.start()
            awaitUntil("A gives it", maxMs = 3 * 60_000L) { "hidden behind them" in asker.groupTexts() }
        }

    /** A build without the screens says that it knows no groups, and nobody can ask it into one. */
    @Test
    fun aBuildWithoutTheScreensGetsNoInvitation() =
        runTest(timeout = 2.minutes) {
            val air = SimAir(backgroundScope, 71) { testScheduler.currentTime }
            val a = groupNode("A", air, this, 711)
            var said = 0
            val without = PeerCapabilities(PeerCapabilities.SUPPORTED.features and PeerCapabilities.GROUPS.inv())
            val b = SimNode("B", air, this, 712, wrapRouter = longOnes(0) { said++ }, capabilities = without)
            a.start()
            b.start()
            a.send(a.chatWith(b), "hello")
            awaitUntil("a session") { b.self in a.sessions.established.value }
            testScheduler.advanceTimeBy(5_000)
            val keys = b.store.copy()
            assertEquals(emptySet(), a.invitable())
            assertEquals(CreateGroupResult.Invalid, a.runtime.groups.create("Trip", setOf(b.self)))
            assertEquals(null, a.group())
            testScheduler.advanceTimeBy(60_000)
            assertEquals(null, b.group())

            // A changed app does not ask what B knows.
            val chat = a.createGroup("Trip")
            val (me) = a.people()
            val own = b.epochs().own
            val you = GroupPerson(1, 2, own.fingerprint, own.noiseStatic.publicKey, own.signing.publicKey, "B")
            suspend fun refusedAll() {
                val before = b.runtime.diagnostics().groups.unasked
                a.order(b, 2, 2, listOf(me, you))
                a.tell(
                    b,
                    GroupPayload.KeyUpdate(
                        id(),
                        a.group()!!.group_id,
                        3,
                        3,
                        ByteArray(8),
                        ByteArray(32),
                        ByteArray(64),
                    ),
                )
                testScheduler.advanceTimeBy(10_000)
                assertEquals(before + 2, b.runtime.diagnostics().groups.unasked)
                assertEquals(null, b.group())
                assertEquals(keys, b.store.copy(), "no key")
            }
            val answers = said
            refusedAll()
            b.runtime.block(a.self)
            refusedAll()
            assertEquals(answers, said, "no ack")
            assertEquals(1, a.groups.peopleNow(chat).size)
        }

    /** The one that is here stays, and the creator hears of it once an hour. */
    @Test
    fun twoListsWithOneNumberAreAnsweredOnceInAnHour() =
        runTest(timeout = 2.minutes) {
            val air = SimAir(backgroundScope, 72) { testScheduler.currentTime }
            var answers = 0
            val a = groupNode("A", air, this, 721)
            val b = groupNode("B", air, this, 722, wrapRouter = longOnes(0) { answers++ })
            val c = groupNode("C", air, this, 723)
            group(a, b, c)
            val whole = a.people()
            suspend fun other(n: Int) =
                repeat(n) {
                    a.order(
                        b,
                        b.group()!!.revision,
                        b.group()!!.epoch,
                        whole.dropLast(if (PeerId(Fingerprint.peerId(whole.last().fingerprint)) == b.self) 0 else 1),
                    )
                    testScheduler.advanceTimeBy(10_000)
                }
            val before = b.group()!!
            val refused = b.runtime.diagnostics().groups.listsRefused
            answers = 0
            other(6)
            assertEquals(refused + 6, b.runtime.diagnostics().groups.listsRefused)
            assertEquals(1, answers)
            assertTrue(before.list_hash.contentEquals(b.group()!!.list_hash))
            testScheduler.advanceTimeBy(3_600_000)
            answers = 0
            other(3)
            assertEquals(1, answers)
        }

    /** Whoever leaves while the mesh is off says it when somebody is there. */
    @Test
    fun aGroupLeftWhileTheMeshIsOffIsSaidLater() =
        runTest(timeout = 2.minutes) {
            val air = SimAir(backgroundScope, 73) { testScheduler.currentTime }
            val a = groupNode("A", air, this, 731)
            val b = groupNode("B", air, this, 732)
            val c = groupNode("C", air, this, 733)
            group(a, b, c)
            // The creator is away: only the word of B itself can tell C.
            a.kill()
            b.runtime.stop()
            b.runtime.groups.leave(b.group()!!.chat_id)
            testScheduler.advanceTimeBy(120_000)
            b.runtime.start()
            awaitUntil("C knows", maxMs = 5 * 60_000L) {
                c.groups.peopleNow(c.group()!!.chat_id).single { PeerId.of(it.peer_id) == b.self }.left_epoch != null
            }
        }

    /** A write that says "refused" may be there all the same: the next text never uses its key. */
    @Test
    fun aRefusedTextNeverGivesItsKeyToTheNextOne() =
        runTest(timeout = 2.minutes) {
            val air = SimAir(backgroundScope, 74) { testScheduler.currentTime }
            val a = groupNode("A", air, this, 741)
            val b = groupNode("B", air, this, 742)
            group(a, b)
            a.say("one")
            val before = a.groupSaid.size
            a.disk.fails = { sql -> sql.contains("INTO group_message(") }
            assertFailsWith<Exception> { a.runtime.groups.sendText(a.group()!!.chat_id, "refused", null) }
            a.disk.works()
            assertEquals(before, a.groupSaid.size)
            val used = a.epochs().open.single().stored.content.counter
            a.say("two")
            awaitUntil("and on, with the tick") { b.groupTexts() == listOf("one", "two") && a.receipt("two") == "1/1" }
            assertEquals(used, a.epochs().open.single().lastOwn)
        }

    /**
     * Signed by the creator, and wrong all the same: a name no app of ours makes, and an avatar that is not the one in
     * the hash.
     */
    @Test
    fun aNameThatIsNotNormalAndAnotherAvatarThanTheSignedOneAreRefused() =
        runTest(timeout = 2.minutes) {
            val air = SimAir(backgroundScope, 75) { testScheduler.currentTime }
            val a = groupNode("A", air, this, 751)
            val b = groupNode("B", air, this, 752)
            group(a, b)
            a.send(a.chatWith(b), "a session")
            awaitUntil("a session") { b.self in a.sessions.established.value }
            val row = a.group()!!
            val people = a.people()
            suspend fun update(name: String, avatar: Int, said: Int) {
                val list = GroupList(name, avatar, 2, 1, people)
                val signature = list.sign(a.epochs().own.signing.privateKey, row.group_id, row.key_check)
                a.tell(
                    b,
                    GroupPayload.KeyUpdate(
                        id(),
                        row.group_id,
                        2,
                        1,
                        row.key_check,
                        list.hash,
                        signature,
                        base = 1,
                        name = name,
                        avatar = said,
                    ),
                )
                testScheduler.advanceTimeBy(5_000)
            }
            val refused = b.runtime.diagnostics().groups.listsRefused
            for (name in listOf("Tr\u202Eip", " Trip", "\u200B")) {
                a.order(b, 2, 2, people, name)
                update(name, avatar = 5, said = 5)
            }
            testScheduler.advanceTimeBy(5_000)
            assertEquals(refused + 3, b.runtime.diagnostics().groups.listsRefused, "the whole lists")
            // One byte of the avatar is another one than what was signed, in the whole list and in the change.
            a.order(b, 2, 2, people, avatar = row.avatar.toInt() xor 1)
            testScheduler.advanceTimeBy(5_000)
            assertEquals(refused + 4, b.runtime.diagnostics().groups.listsRefused)
            update("Trip", avatar = 5, said = 6)
            assertEquals(
                listOf<Any>("Trip", row.avatar, 1L),
                b.group()!!.let { listOf(it.name, it.avatar, it.revision) },
            )
            // The same way with nothing wrong.
            update("Trip", avatar = 5, said = 5)
            assertEquals(5L to 2L, b.group()!!.let { it.avatar to it.revision })
        }

    /** The next change goes out while the word of the last one is on its way. */
    @Test
    fun changesInARowNeedNoNewKeyAndNoHour() =
        runTest(timeout = 2.minutes) {
            val air = SimAir(backgroundScope, 76) { testScheduler.currentTime }
            val a = groupNode("A", air, this, 761)
            val b = groupNode("B", air, this, 762)
            group(a, b)
            val chat = a.group()!!.chat_id
            for (n in 1L..5L) {
                a.runtime.groups.rename(chat, "Trip $n")
                awaitUntil("B has it", stepMs = 1) { b.group()!!.revision == 1 + n }
            }
            a.runtime.groups.rename(chat, "Last")
            awaitUntil("the last one", maxMs = 30_000) { b.group()!!.name == "Last" }
            assertEquals(1L to 1L, a.group()!!.epoch to b.group()!!.epoch)
        }

    /**
     * B and C have the lists of two changes that the phone of the creator forgot, and it adds E before it meets them.
     */
    @Test
    fun aCreatorSetBackWhoAddsSomebodyFirstEndsWithOneListForAll() =
        runTest(timeout = 3.minutes) {
            val air = SimAir(backgroundScope, 74) { testScheduler.currentTime }
            val a = groupNode("A", air, this, 741)
            val b = groupNode("B", air, this, 742)
            val c = groupNode("C", air, this, 743)
            val e = groupNode("E", air, this, 744)
            group(a, b, c)
            e.start()
            a.send(a.chatWith(e), "hello")
            awaitUntil("A met E") { e.self in a.invitable() }
            val people = a.people()
            for (node in listOf(b, c)) a.order(node, 3, 3, people)
            awaitUntil("they are ahead") { listOf(b, c).all { it.group()!!.revision == 3L } }
            listOf(b, c, e).forEach { it.kill() }
            testScheduler.advanceTimeBy(60_000)
            a.runtime.groups.add(a.group()!!.chat_id, setOf(e.self))
            assertEquals(2, a.group()!!.revision)
            listOf(b, c).forEach { it.start() }
            awaitUntil("one list") {
                listOf(b, c).all { it.group()!!.revision == a.group()!!.revision && a.group()!!.revision > 3 }
            }
            e.start()
            awaitUntil("E is asked") { e.group()?.membership == GroupState.INVITED }
            e.join()
            a.say("for all")
            awaitUntil("all four are in it") { listOf(b, c, e).all { "for all" in it.groupTexts() } }
            val lists =
                listOf(a, b, c, e).map { node ->
                    node.group()!!.let { it.revision to it.epoch } to node.people().map { it.index to it.since }
                }
            assertEquals(1, lists.distinct().size, "$lists")
        }

    /**
     * A claim to have a list that they did not confirm is answered at once, the next ones only with what is repeated
     * anyway.
     */
    @Test
    fun whoClaimsOneListAfterTheOtherGetsNoMessageForEach() =
        runTest(timeout = 2.minutes) {
            val air = SimAir(backgroundScope, 78) { testScheduler.currentTime }
            val a = groupNode("A", air, this, 781)
            var said = 0
            val b = groupNode("B", air, this, 782, wrapRouter = longOnes(0) { said++ })
            group(a, b)
            // B stores nothing of the group, so it confirms nothing, and asks for the whole list after each change that
            // does not begin at its own.
            b.disk.fails = { sql -> "group_" in sql && "SELECT" !in sql.uppercase().take(12) }
            repeat(8) { a.runtime.groups.rename(a.group()!!.chat_id, "Trip $it") }
            testScheduler.advanceTimeBy(5_000)
            assertEquals(9L to 1L, a.group()!!.revision to a.groups.peopleNow(a.group()!!.chat_id).last().has_revision)
            said = 0
            for (revision in 2L..8L) {
                b.answer(a, revision)
                testScheduler.advanceTimeBy(1_000)
            }
            val got = said - 7
            assertTrue(got in 1..2, "$got messages for seven claims")
        }
}
