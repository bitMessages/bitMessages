package com.yet1other.bit.database.saved

import com.yet1other.bit.database.AppDatabase

/** The setting "Also erase Saved messages" (C10): erased unless the value is [OFF]. */
object EraseSavedOnWipe {
    const val KEY = "saved_erase_on_wipe"
    const val ON = "on"
    const val OFF = "off"
}

/** A Saved message that outlives a wipe: its text and the author's label of a forwarded copy. */
data class SavedToKeep(val text: String, val from: String?)

/**
 * What an emergency wipe keeps of Saved messages (ADR-052, wipe rules 3, 4 and 7: texts only), oldest first; null when the user did
 * not choose to keep them. [rows] runs one statement on a read-only connection of the wipe's own to the old database
 * and returns its columns as text: no graph, no driver, no migration. SQL by hand for that reason; its test runs it on
 * the real schema.
 *
 * Null also for a schema before [FIRST_SCHEMA], which had no Saved messages, and for one this build does not know.
 * Throws what [rows] throws; the wipe then erases.
 */
fun savedToKeep(rows: (sql: String) -> List<List<String?>>): List<SavedToKeep>? {
    val version = rows("PRAGMA user_version").single().single()?.toLongOrNull()
    if (version == null || version !in FIRST_SCHEMA..AppDatabase.Schema.version) return null
    val choice = rows("SELECT value FROM setting WHERE key = '${EraseSavedOnWipe.KEY}'").singleOrNull()?.single()
    if (choice != EraseSavedOnWipe.OFF) return null
    // Schema 8 split Saved rows into saved_message (forwarded_from); before that they were `message` rows of the
    // SAVED chat (sender_name). Both read oldest first, as the restore writes them back in order. From schema 12 a voice
    // note is left out altogether (ADR-052 amendment 1, wipe rules 6 and 7): its audio is always erased, and no empty
    // note comes back. The same for a photo from schema 16 and a file from 17 (ADR-049 §4), their captions too. An older file has no such table to ask.
    return rows(
        if (version >= FILE_SCHEMA) {
            "SELECT m.body, m.forwarded_from FROM saved_message m " +
                "WHERE NOT EXISTS (SELECT 1 FROM saved_voice v WHERE v.message_id = m.message_id) " +
                "AND NOT EXISTS (SELECT 1 FROM saved_photo p WHERE p.message_id = m.message_id) " +
                "AND NOT EXISTS (SELECT 1 FROM saved_file f WHERE f.message_id = m.message_id) ORDER BY m.sort_key, m.message_id"
        } else if (version >= PHOTO_SCHEMA) {
            "SELECT m.body, m.forwarded_from FROM saved_message m " +
                "WHERE NOT EXISTS (SELECT 1 FROM saved_voice v WHERE v.message_id = m.message_id) " +
                "AND NOT EXISTS (SELECT 1 FROM saved_photo p WHERE p.message_id = m.message_id) ORDER BY m.sort_key, m.message_id"
        } else if (version >= VOICE_SCHEMA) {
            "SELECT m.body, m.forwarded_from FROM saved_message m " +
                "WHERE NOT EXISTS (SELECT 1 FROM saved_voice v WHERE v.message_id = m.message_id) ORDER BY m.sort_key, m.message_id"
        } else if (version >= SPLIT_SCHEMA) {
            "SELECT m.body, m.forwarded_from FROM saved_message m ORDER BY m.sort_key, m.message_id"
        } else {
            "SELECT m.body, m.sender_name FROM message m JOIN chat c ON c.chat_id = m.chat_id " +
                "WHERE c.kind = 'SAVED' ORDER BY m.sort_key, m.message_id"
        },
    ).mapNotNull { (text, from) -> text?.takeIf { it.isNotEmpty() }?.let { SavedToKeep(it, from) } }
}

private const val FIRST_SCHEMA = 6L

/** The schema that split `message` into one table per chat kind (see Saved.sq). */
private const val SPLIT_SCHEMA = 8L

/** The schema that added `saved_voice` (see Saved.sq). */
private const val VOICE_SCHEMA = 12L

/** The schema that added `saved_photo` (see Saved.sq). */
private const val PHOTO_SCHEMA = 16L

/** The schema that added `saved_file` (see Saved.sq). */
private const val FILE_SCHEMA = 17L
