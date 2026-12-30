package com.yet1other.bit.mesh.wire

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.transport.PeerId
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FragmentsTest {

    private val sender = PeerId(1)
    private val recipient = PeerId(2)

    private fun packetFor(fragment: FragmentPayload, from: PeerId = sender) =
        MeshPacket(
            PacketType.Fragment,
            7,
            0,
            false,
            false,
            10,
            PacketId(Random.nextLong()),
            from,
            recipient,
            fragment.encode(),
            null,
        )

    @Test
    fun splitKeepsEveryFragmentInsideOnePacket() {
        val payload = Random(1).nextBytes(4_096)
        val fragments = Fragments.split(42, PacketType(0x1F), payload)

        assertEquals(5, fragments.size)
        fragments.forEach { fragment ->
            assertTrue(fragment.encode().size <= Fragments.MAX_FRAGMENT_PAYLOAD)
            assertTrue(packetFor(fragment).encodedSize <= MeshPacket.MAX_SIZE)
            assertEquals(fragment, (FragmentPayload.decode(fragment.encode()) as Decoded.Ok).value)
        }
    }

    @Test
    fun reassemblesInAnyOrderAndIgnoresDuplicates() {
        val payload = Random(2).nextBytes(3_000)
        val fragments = Fragments.split(7, PacketType(0x1F), payload).shuffled(Random(3))
        val assembler = FragmentAssembler()

        // A duplicate inside the assembly is ignored. (A copy that arrives after completion would open a new
        // assembly that times out; radio duplicates never get that far, the seen-set drops them by packetId.)
        val withDuplicate = listOf(fragments[0], fragments[0]) + fragments.drop(1)
        val results = withDuplicate.map { assembler.add(packetFor(it), it, nowMs = 0) }

        val whole = assertNotNull(results.filterNotNull().singleOrNull())
        assertContentEquals(payload, whole.payload)
        assertEquals(PacketType(0x1F), whole.type)
        assertEquals(PacketId(7), whole.packetId)
        assertEquals(0, assembler.size)
    }

    @Test
    fun anAssemblyTimesOutAfter30Seconds() {
        val fragments = Fragments.split(8, PacketType(0x1F), ByteArray(2_000))
        val assembler = FragmentAssembler()

        assertNull(assembler.add(packetFor(fragments[0]), fragments[0], nowMs = 0))
        assertNull(assembler.add(packetFor(fragments[1]), fragments[1], nowMs = 30_000))
        assertNull(assembler.add(packetFor(fragments[2]), fragments[2], nowMs = 30_001))

        assertEquals(1, assembler.timeouts)
    }

    @Test
    fun atMost16AssembliesPerSenderOldestEvictedFirst() {
        val assembler = FragmentAssembler()
        val firsts = (0L until 17L).map { id -> Fragments.split(id, PacketType(0x1F), ByteArray(1_000)) }

        firsts.forEach { assembler.add(packetFor(it[0]), it[0], nowMs = 0) }
        assertEquals(16, assembler.size)

        // The oldest (id 0) was evicted: its second half alone completes nothing.
        assertNull(assembler.add(packetFor(firsts[0][1]), firsts[0][1], nowMs = 1))
        // The newest (id 16) is still there.
        assertNotNull(assembler.add(packetFor(firsts[16][1]), firsts[16][1], nowMs = 1))
    }

    @Test
    fun atMost64AssembliesInAll() {
        val assembler = FragmentAssembler()
        for (s in 0L until 10L) for (id in 0L until 10L) {
            val f = Fragments.split(id, PacketType(0x1F), ByteArray(1_000))[0]
            assembler.add(packetFor(f, from = PeerId(100 + s)), f, nowMs = 0)
        }
        assertEquals(64, assembler.size)
    }

    @Test
    fun badFragmentHeadersAreMalformed() {
        fun header(index: Int, count: Int, type: Int) =
            FragmentPayload(1, index, count, PacketType(type), byteArrayOf(1)).encode()

        assertIs<Decoded.Malformed>(FragmentPayload.decode(header(2, 2, 0x1F)), "index beyond count")
        assertIs<Decoded.Malformed>(FragmentPayload.decode(header(0, 1, 0x1F)), "a single fragment")
        assertIs<Decoded.Malformed>(FragmentPayload.decode(header(0, 2, 0x30)), "fragment of a fragment")
        assertIs<Decoded.Malformed>(FragmentPayload.decode(header(0, 2, 0x1F).copyOf(13)), "no data")
    }

    @Test
    fun inconsistentFragmentsDropTheAssembly() {
        val a = Fragments.split(5, PacketType(0x1F), ByteArray(2_000))
        val assembler = FragmentAssembler()
        assembler.add(packetFor(a[0]), a[0], 0)
        val liar = a[1].copy(count = 4)

        assertNull(assembler.add(packetFor(liar), liar, 0))
        assertEquals(0, assembler.size)
    }
}
