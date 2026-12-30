package com.yet1other.bit.domain.file

/** What both phones hold a file to (ADR-049 §3). */
object FileLimits {
    /** Over Bluetooth, until the speed is measured. */
    const val MAX_BYTES = 1024L * 1024

    /** UTF-8. */
    const val MAX_NAME_BYTES = 255
    const val MAX_CAPTION_BYTES = 1_024

    /** With less free space than this nothing is received. */
    const val MIN_FREE_BYTES = 200L * 1024 * 1024
}

/** The name of a file as somebody else chose it: it is shown and written to disk, so it is cleaned before both. */
object FileName {
    /**
     * [raw] without a path, control characters and the marks that turn text around ("gpj.exe" that reads "exe.jpg"), at
     * most [FileLimits.MAX_NAME_BYTES] with its ending kept. Null when nothing is left, or only dots.
     */
    fun clean(raw: String): String? {
        val name =
            raw.substringAfterLast('/')
                .substringAfterLast('\\')
                .filterNot { it.isISOControl() || it in DIRECTION }
                .trim()
        if (name.all { it == '.' }) return null
        if (name.utf8() <= FileLimits.MAX_NAME_BYTES) return name
        val ending = name.substringAfterLast('.', "").let { if (it.isEmpty() || it.length > MAX_ENDING) "" else ".$it" }
        var stem = name.removeSuffix(ending)
        while (stem.isNotEmpty() && stem.utf8() + ending.utf8() > FileLimits.MAX_NAME_BYTES) {
            stem = stem.dropLast(if (stem.last().isLowSurrogate()) 2 else 1)
        }
        // The cut may end at a space: a clean name stays as it is when it is cleaned again.
        stem = stem.trimEnd()
        return (stem + ending).takeIf { cut -> stem.isNotEmpty() && cut.any { it != '.' } }
    }

    /**
     * It may be opened from the chat; otherwise it is only saved or shared, because opening it could install or run
     * something, or add a certificate. Dots and spaces at the end hide nothing: some systems drop them from "game.apk.
     * ".
     */
    fun canBeOpened(name: String): Boolean =
        name.trimEnd { it == '.' || it.isWhitespace() }.substringAfterLast('.', "").trim().lowercase() !in RUNS

    private fun String.utf8() = encodeToByteArray().size

    private const val MAX_ENDING = 10

    private val DIRECTION = ('\u200E'..'\u200F') + ('\u202A'..'\u202E') + ('\u2066'..'\u2069') + '\u061C'

    private val RUNS =
        setOf(
            "apk",
            "apks",
            "apkm",
            "xapk",
            "aab",
            "dex",
            "jar",
            "ipa",
            "exe",
            "msi",
            "bat",
            "cmd",
            "com",
            "scr",
            "ps1",
            "vbs",
            "js",
            "sh",
            "command",
            "app",
            "pkg",
            "dmg",
            "deb",
            "rpm",
            "mobileconfig",
            "mobileprovision",
            "html",
            "htm",
            "shtml",
            "xhtml",
            "xht",
            "mht",
            "mhtml",
            "webarchive",
            "svg",
            "svgz",
            "xml",
            "crt",
            "cer",
            "p12",
            "pfx",
        )
}
