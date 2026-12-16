package com.yet1other.bit.resources.licenses

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * The bundled notices cover every library in gradle/libs.versions.toml that ships in an app. A new library
 * fails here until scripts/licenses/components.toml has an entry and generate.py has been run. (The script itself
 * checks the full resolved dependency graph, transitive libraries included.)
 */
class LicenseNoticesTest {

    private val notices = parseLicenseNotices(File(NOTICES_PATH).readText())

    @Test
    fun everyShippedCatalogLibraryHasANotice() {
        val catalog = catalogLibraries(File(CATALOG_PATH).readText())
        assertTrue(catalog.isNotEmpty(), "no [libraries] read from $CATALOG_PATH")

        val stale = NOT_SHIPPED - catalog.keys
        assertTrue(stale.isEmpty(), "NOT_SHIPPED lists aliases that are no longer in the catalog: $stale")

        val missing = catalog
            .filterKeys { it !in NOT_SHIPPED }
            .filterValues { module -> notices.components.none { component -> component.covers(module) } }
        if (missing.isNotEmpty()) {
            fail(
                "No open-source notice for ${missing.values.sorted()}. Add an entry to " +
                    "scripts/licenses/components.toml and run scripts/licenses/generate.py, or, if the " +
                    "library never ships, add its alias to NOT_SHIPPED here.",
            )
        }
    }

    @Test
    fun everyTextAComponentNamesIsBundled() {
        val named = notices.components.flatMap { component ->
            component.texts + listOfNotNull(component.notice) +
                component.parts.flatMap { it.texts + listOfNotNull(it.notice) }
        }
        val absent = named.filter { notices.texts[it].isNullOrBlank() }
        assertEquals(emptyList(), absent)
        notices.components.forEach { assertTrue(it.texts.isNotEmpty(), "${it.id} has no license text") }
    }

    private fun LicenseComponent.covers(module: String) = coordinates.any { glob(it).matches(module) }

    private fun glob(pattern: String) =
        Regex(pattern.split('*').joinToString(".*") { Regex.escape(it) })

    private companion object {
        /** The tests run in core/resources. */
        const val CATALOG_PATH = "../../gradle/libs.versions.toml"
        const val NOTICES_PATH = "src/commonMain/composeResources/$NOTICES_FILE"

        /** Catalog aliases that never ship in an app: tests and the build. */
        val NOT_SHIPPED = setOf(
            "sqldelight-driver", // JDBC driver for host tests
            "kotlin-test",
            "kotlin-testJunit",
            "kotlin-test-annotations",
            "kotlinx-coroutines-test",
            "turbine",
            "android-gradlePlugin",
            "kotlin-gradlePlugin",
            "compose-gradlePlugin",
            "compose-compiler-gradlePlugin",
            "sqldelight-gradlePlugin",
        )

        private val LIBRARY = Regex("""^([A-Za-z0-9_.-]+)\s*=\s*\{(.*)}\s*$""")
        private val MODULE = Regex("""module\s*=\s*"([^"]+)"""")
        private val GROUP = Regex("""group\s*=\s*"([^"]+)"""")
        private val NAME = Regex("""name\s*=\s*"([^"]+)"""")

        /** alias → group:artifact for the [libraries] table. */
        fun catalogLibraries(toml: String): Map<String, String> {
            val out = mutableMapOf<String, String>()
            var inLibraries = false
            for (raw in toml.lines()) {
                val line = raw.substringBefore('#').trim()
                if (line.startsWith("[")) {
                    inLibraries = line == "[libraries]"
                    continue
                }
                if (!inLibraries || line.isEmpty()) continue
                val (alias, body) = LIBRARY.find(line)?.destructured ?: fail("cannot read catalog line: $raw")
                val module = MODULE.find(body)?.groupValues?.get(1)
                    ?: "${GROUP.find(body)?.groupValues?.get(1)}:${NAME.find(body)?.groupValues?.get(1)}"
                out[alias] = module
            }
            return out
        }
    }
}
