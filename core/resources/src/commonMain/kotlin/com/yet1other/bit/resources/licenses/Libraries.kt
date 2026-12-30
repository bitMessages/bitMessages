package com.yet1other.bit.resources.licenses

import com.mikepenz.aboutlibraries.Libs
import com.mikepenz.aboutlibraries.entity.Library
import com.mikepenz.aboutlibraries.entity.License
import com.yet1other.bit.resources.Res
import org.jetbrains.compose.resources.ExperimentalResourceApi

/**
 * The open-source libraries and assets that ship in the apps, with their license texts, bundled as [LIBRARIES_FILE] (no
 * network). `./gradlew :sharedUI:exportLibraryDefinitions` writes it with the AboutLibraries plugin (see
 * shared/ui/build.gradle.kts and shared/ui/aboutlibraries); never edit the JSON by hand.
 */
const val LIBRARIES_FILE: String = "files/aboutlibraries.json"

fun parseLibraries(json: String): Libs = Libs.Builder().withJson(json).build()

/** Reads the bundled libraries, sorted by name. */
@OptIn(ExperimentalResourceApi::class)
suspend fun loadLibraries(): List<Library> =
    parseLibraries(Res.readBytes(LIBRARIES_FILE).decodeToString()).libraries.sortedBy { it.name.lowercase() }

/**
 * The licenses of this library that come with their text, in the order the export lists them. The Maven POM's own
 * generic entry (plain "MIT", say) has no text and is left out: the library's own text, with its copyright, stands
 * beside it (shared/ui/aboutlibraries/libraries).
 */
val Library.licenseTexts: List<License>
    get() = licenses.filter { !it.licenseContent.isNullOrBlank() }

/**
 * One block of a library's full notice, in reading order. The license page lays out one block at a time (a long license
 * is many blocks), so it never measures a whole license text at once.
 */
sealed interface NoticeBlock {
    /** The name of a license or NOTICE file. */
    data class Heading(val text: String) : NoticeBlock

    data class Line(val text: String, val style: LineStyle) : NoticeBlock
}

enum class LineStyle {
    Plain,

    /** License and NOTICE file text, set in a monospace font. */
    License,
}

/** A license paragraph longer than this many lines is split into several blocks. */
internal const val MAX_BLOCK_LINES: Int = 40

/**
 * The full notice of this library as blocks: its module and address, its makers, its description (for a library that
 * bundles third-party code, the parts and their copyright), then each license text under its name. License texts are
 * split at blank lines, and long paragraphs every [MAX_BLOCK_LINES] lines.
 */
fun Library.noticeBlocks(): List<NoticeBlock> = buildList {
    fun plain(text: String?) = text?.takeIf { it.isNotBlank() }?.let { add(NoticeBlock.Line(it, LineStyle.Plain)) }

    plain(listOfNotNull(uniqueId.takeIf { ':' in it && !it.startsWith("bitmessage:") }, website).joinToString("\n"))
    plain((listOfNotNull(organization?.name) + developers.mapNotNull { it.name }).distinct().joinToString(", "))
    plain(description)
    licenseTexts.forEach { license ->
        add(NoticeBlock.Heading(license.name))
        licenseBlocks(license.licenseContent.orEmpty()).forEach { add(NoticeBlock.Line(it, LineStyle.License)) }
    }
}

/** [text] split at blank lines into paragraphs of at most [MAX_BLOCK_LINES] lines, blank paragraphs dropped. */
internal fun licenseBlocks(text: String): List<String> =
    text
        .replace("\r\n", "\n")
        .split(Regex("\n[ \t]*\n"))
        .map { it.trimEnd().trimStart('\n') }
        .filter { it.isNotBlank() }
        .flatMap { paragraph -> paragraph.lines().chunked(MAX_BLOCK_LINES) { it.joinToString("\n") } }
