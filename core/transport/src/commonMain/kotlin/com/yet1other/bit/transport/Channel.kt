package com.yet1other.bit.transport

/** Multiplexer channels, highest priority first (architecture §5.2). */
enum class Channel(val code: Int) {
    Control(0),
    Mesh(1),
    Bulk(2);

    companion object {
        fun of(code: Int): Channel? = entries.firstOrNull { it.code == code }
    }
}
