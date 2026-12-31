package com.yet1other.bit.domain.settings.model

/**
 * C20 Text size in chats, on a 5-step slider. Only message text takes it: bubble shape, padding and spacing stay. It
 * adds to the phone's own text size, as every sp size does.
 */
enum class MessageTextSize(val sp: Int) {
    Small(14),
    Default(16),
    Large(18),
    Larger(20),
    Largest(24),
}
