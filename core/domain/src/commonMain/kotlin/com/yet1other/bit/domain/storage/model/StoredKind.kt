package com.yet1other.bit.domain.storage.model

/**
 * What takes space on this phone and can be cleared (ADR-063). Photos and voice notes of private chats are apart from
 * those in Saved messages.
 */
enum class StoredKind {
    Photos,
    Voice,
    Files,

    /**
     * Photos, voice notes and files in Saved messages. Never chosen for the person, and never cleared by
     * [MediaKeeping].
     */
    Saved,
}
