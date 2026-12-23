package com.yet1other.bit.domain.audio

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class VoiceCodecTest {
    @Test
    fun id_1_is_aac_lc_in_mpeg_4() {
        assertEquals(VoiceCodec.AacLcMp4, VoiceCodec.of(1))
    }

    @Test
    fun id_2_is_opus_frames() {
        assertEquals(VoiceCodec.OpusFrames, VoiceCodec.of(2))
        assertEquals(VoiceCodec.OpusFrames, VoiceFormat.CODEC, "notes are sent in Opus")
    }

    @Test
    fun zero_and_unknown_ids_have_no_codec() {
        assertNull(VoiceCodec.of(0), "0 is invalid")
        assertNull(VoiceCodec.of(3), "a codec this build does not know")
        assertNull(VoiceCodec.of(-1))
    }

    @Test
    fun ids_are_unique() {
        val ids = VoiceCodec.entries.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }
}
