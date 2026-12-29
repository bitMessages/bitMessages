package com.yet1other.bit.messaging.sim

import com.yet1other.bit.crypto.Fingerprint
import com.yet1other.bit.crypto.group.GroupEpochKeys
import com.yet1other.bit.database.group.GroupPerson
import com.yet1other.bit.database.group.GroupState
import com.yet1other.bit.mesh.MeshRouter
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.messaging.MessageId
import com.yet1other.bit.messaging.group.GroupList
import com.yet1other.bit.messaging.inner.GroupPayload
import com.yet1other.bit.messaging.inner.InnerPayload
import com.yet1other.bit.testing.SimAir
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.PeerId
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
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
        awaitUntil("everybody has a session with the first") { nodes[0].invitable().containsAll(nodes.drop(1).map { it.self }) }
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

    private suspend fun SimNode.tell(to: SimNode, payload: GroupPayload) = sessions.send(to.self, InnerPayload.encode(payload))

    private suspend fun SimNode.answer(to: SimNode, revision: Long, declined: Boolean = false) =
        tell(to, GroupPayload.Answer(id(), to.group()!!.group_id, revision, declined))

    private suspend fun SimNode.people() = groups.peopleNow(group()!!.chat_id)
        .map { GroupPerson(it.idx.toInt(), it.since, it.fingerprint, it.noise_key, it.signing_key, it.nickname) }

    /** A list as this phone, its creator, signs it: whatever is in it. */
    private suspend fun SimNode.order(to: SimNode, revision: Long, epoch: Long, list: List<GroupPerson>) {
        val people = list.sortedBy { it.index }
        val row = group()!!
        val key = random.nextBytes(32)
        val check = GroupEpochKeys.of(row.group_id, epoch, key).keyCheck
        val signature = GroupList(row.name, revision, epoch, people).sign(epochs().own.signing.privateKey, row.group_id, check)
        tell(to, GroupPayload.Invite(id(), row.nonce, revision, epoch, row.name, key, people, signature, setOf(0)))
    }

    @Test
    fun aHundredAnswersMakeOneEpochAndOneList() = runTest(timeout = 2.minutes) {
        val air = SimAir(backgroundScope, 61) { testScheduler.currentTime }
        var big = 0
        val a = SimNode("A", air, this, 611, wrapRouter = { router ->
            object : MeshRouter by router {
                override fun sendDirected(to: PeerId, type: PacketType, payload: ByteArray, padded: Boolean, via: LinkId?) =
                    router.sendDirected(to, type, payload, padded, via).also { if (payload.size > 300) big++ }
            }
        })
        val b = SimNode("B", air, this, 612)
        val c = SimNode("C", air, this, 613)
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
        assertTrue(big <= 2, "the list went out $big times")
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
    fun aLateNoIsNotOneToTheNewInvitation() = runTest(timeout = 2.minutes) {
        val air = SimAir(backgroundScope, 62) { testScheduler.currentTime }
        val a = SimNode("A", air, this, 621)
        val b = SimNode("B", air, this, 622)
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
    fun aListWithOtherKeysForSomebodyKnownIsRefused() = runTest(timeout = 2.minutes) {
        val air = SimAir(backgroundScope, 63) { testScheduler.currentTime }
        val a = SimNode("A", air, this, 631)
        val b = SimNode("B", air, this, 632)
        val c = SimNode("C", air, this, 633)
        group(a, b, c)
        val creator = a.people().first()
        val (you, other) = listOf(b, c).map { node -> a.people().single { PeerId(Fingerprint.peerId(it.fingerprint)) == node.self } }
        fun refused() = b.runtime.diagnostics().groups.listsRefused
        fun stranger(index: Int, since: Long): GroupPerson {
            val noise = random.nextBytes(32)
            val signing = random.nextBytes(32)
            return GroupPerson(index, since, Fingerprint.of(noise, signing), noise, signing, "X")
        }
        val before = b.groups.everybody(b.group()!!.chat_id).map { it.idx to it.nickname }
        val renamed = GroupPerson(other.index, other.since, other.fingerprint, other.noiseKey, other.signingKey, "Not C")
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
        a.order(b, 3, 3, listOf(creator, you, GroupPerson(other.index, 3, other.fingerprint, other.noiseKey, other.signingKey, other.nickname)))
        testScheduler.advanceTimeBy(2_000)
        assertEquals(3, b.group()!!.revision)
        assertEquals(0, b.runtime.diagnostics().groups.failures)
    }

    /** ADR-061: from somebody blocked no invitation comes, also not to a group this phone was in. */
    @Test
    fun aBlockedCreatorCannotAskAgain() = runTest(timeout = 2.minutes) {
        val air = SimAir(backgroundScope, 64) { testScheduler.currentTime }
        val a = SimNode("A", air, this, 641)
        val b = SimNode("B", air, this, 642)
        val c = SimNode("C", air, this, 643)
        group(a, b, c)
        val chat = a.group()!!.chat_id
        val others = a.people()
        a.runtime.groups.remove(chat, b.self)
        awaitUntil("out") { b.group()!!.membership == GroupState.REMOVED }
        val before = b.group()!!
        assertTrue(b.runtime.block(a.self))
        val refused = b.runtime.diagnostics().groups.listsRefused
        val again = others.map { if (PeerId(Fingerprint.peerId(it.fingerprint)) == b.self) GroupPerson(it.index, 5, it.fingerprint, it.noiseKey, it.signingKey, it.nickname) else it }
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
}
