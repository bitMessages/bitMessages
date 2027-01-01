package com.yet1other.bit.mesh.live

/** 60 ms of the talk [talkId], its signature checked. [number] counts from 0; they can come in another order. */
class LiveSound(val talkId: Long, val number: Int, val sound: ByteArray)
