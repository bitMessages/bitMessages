package com.yet1other.bit.transport

/**
 * The neighbor on [link] wants the sound of the Live talk [talkId], or ([on] false) does not want it any more (control
 * frame SPEECH_WANT).
 */
data class SpeechWant(val link: LinkId, val talkId: Long, val on: Boolean)
