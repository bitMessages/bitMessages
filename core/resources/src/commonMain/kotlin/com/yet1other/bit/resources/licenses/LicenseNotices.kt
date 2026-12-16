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
