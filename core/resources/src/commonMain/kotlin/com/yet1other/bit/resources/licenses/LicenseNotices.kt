package com.yet1other.bit.resources.licenses

import com.yet1other.bit.resources.Res
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.jetbrains.compose.resources.ExperimentalResourceApi

/**
 * The open-source notices of everything that ships in the apps, bundled as [NOTICES_FILE] (no network).
 * scripts/licenses/generate.py writes that file from scripts/licenses/components.toml and the license texts
 * next to it; edit those and run the script, never the JSON.
 */
@Serializable
data class LicenseNotices(
    val components: List<LicenseComponent>,
    /** Full license and NOTICE texts by id; [LicenseComponent.texts] and the notices point here. */
    val texts: Map<String, String>,
) {
    fun text(id: String): String = texts.getValue(id)
}

/** One library or bundled asset, with the third-party code inside it in [parts]. */
@Serializable
data class LicenseComponent(
    val id: String,
    val name: String,
    /** Null when its modules ship at several versions; [modules] lists each one. */
    val version: String? = null,
    val license: String,
    val url: String,
    /** "Android" and/or "iOS". */
    val platforms: List<String>,
    val copyright: List<String> = emptyList(),
    val note: String? = null,
    /** The id of its Apache NOTICE file in [LicenseNotices.texts], if it has one. */
    val notice: String? = null,
    val texts: List<String> = emptyList(),
    val parts: List<LicensePart> = emptyList(),
    /** "group:artifact version" for each Maven module it covers. */
    val modules: List<String> = emptyList(),
    /** The group:artifact globs it covers (`*` matches anything); used by the completeness test. */
    val coordinates: List<String> = emptyList(),
)

/** Third-party code bundled inside a [LicenseComponent], under its own license. */
@Serializable
data class LicensePart(
    val name: String,
    val license: String,
    val copyright: List<String> = emptyList(),
    val note: String? = null,
    val notice: String? = null,
    val texts: List<String> = emptyList(),
)

/** Path of the notices file in the compose resources. */
const val NOTICES_FILE: String = "files/licenses/notices.json"

private val noticesJson = Json { ignoreUnknownKeys = true }

fun parseLicenseNotices(json: String): LicenseNotices = noticesJson.decodeFromString(LicenseNotices.serializer(), json)

/** Reads the bundled notices. */
@OptIn(ExperimentalResourceApi::class)
suspend fun loadLicenseNotices(): LicenseNotices = parseLicenseNotices(Res.readBytes(NOTICES_FILE).decodeToString())

/**
 * One block of a component's full notice, in reading order. The license page lays out one block at a time (a long
 * license is many blocks), so it never measures a whole license text at once.
 */
sealed interface NoticeBlock {
    /** A heading whose words the UI supplies (they are translated; the notices themselves stay in English). */
    data class Heading(val kind: HeadingKind) : NoticeBlock

    data class Line(val text: String, val style: LineStyle) : NoticeBlock
}

enum class HeadingKind { Notice, Includes, Modules }

enum class LineStyle {
    Plain,

    /** The name and license of a bundled part. */
    Strong,

    /** License and NOTICE file text, set in a monospace font. */
    License,
}

/** A license paragraph longer than this many lines is split into several blocks. */
internal const val MAX_BLOCK_LINES: Int = 40

/**
 * The full notice of this component as blocks: its address, copyright and note, its NOTICE file, the bundled parts,
 * its modules, then each license text once (the Apache License covers most components and most of their parts).
 * License texts are split at blank lines, and long paragraphs every [MAX_BLOCK_LINES] lines.
 */
fun LicenseComponent.noticeBlocks(notices: LicenseNotices): List<NoticeBlock> = buildList {
    fun plain(text: String) = add(NoticeBlock.Line(text, LineStyle.Plain))
    fun license(id: String) = licenseBlocks(notices.text(id)).forEach { add(NoticeBlock.Line(it, LineStyle.License)) }

    plain(url)
    copyright.forEach(::plain)
    note?.let(::plain)
    notice?.let {
        add(NoticeBlock.Heading(HeadingKind.Notice))
        license(it)
    }
    if (parts.isNotEmpty()) {
        add(NoticeBlock.Heading(HeadingKind.Includes))
        parts.forEach { part ->
            add(NoticeBlock.Line("${part.name} (${part.license})", LineStyle.Strong))
            part.copyright.forEach(::plain)
            part.note?.let(::plain)
            part.notice?.let(::license)
        }
    }
    if (modules.isNotEmpty()) {
        add(NoticeBlock.Heading(HeadingKind.Modules))
        plain(modules.joinToString("\n"))
    }
    (texts + parts.flatMap { it.texts }).distinct().forEach(::license)
}

/** [text] split at blank lines into paragraphs of at most [MAX_BLOCK_LINES] lines, blank paragraphs dropped. */
internal fun licenseBlocks(text: String): List<String> =
    text.replace("\r\n", "\n")
        .split(Regex("\n[ \t]*\n"))
        .map { it.trimEnd().trimStart('\n') }
        .filter { it.isNotBlank() }
        .flatMap { paragraph -> paragraph.lines().chunked(MAX_BLOCK_LINES) { it.joinToString("\n") } }
