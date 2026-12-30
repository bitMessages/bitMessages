package com.yet1other.bit.testing

/**
 * What the air does to each GATT write (architecture §10.1). [maxSegment] is the ATT payload both sides get. With a
 * [maxSegment] above the frame size, one write is one frame, so loss, duplicates and reorder hit whole frames (mesh
 * packets).
 */
data class Impairment(
    val loss: Double = 0.0,
    val duplicate: Double = 0.0,
    val reorder: Double = 0.0,
    val delayMs: IntRange = 5..40,
    val maxSegment: Int = 182,
    /** Time one write takes (one connection event); larger = a slower link. */
    val writeDelayMs: Long = 8,
    /** False = like an iOS peripheral: it is not told when a central's connection drops. */
    val peripheralToldOfDisconnect: Boolean = true,
)
