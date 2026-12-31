package com.yet1other.bit.transport

import kotlin.jvm.JvmInline

/** Local, per process, never on the wire. */
@JvmInline value class LinkId(val value: Long)
