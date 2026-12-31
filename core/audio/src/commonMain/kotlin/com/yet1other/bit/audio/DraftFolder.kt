package com.yet1other.bit.audio

/** The platform folder for [DefaultVoiceDrafts]. */
interface DraftFolder {
    /** The full path of [name] in the folder; creates the folder if needed. */
    fun path(name: String): String

    fun delete(path: String)

    fun deleteAll()
}
