package com.yet1other.bit.resources

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertTrue
import org.xml.sax.SAXException

/**
 * Every XML drawable is a well-formed `<vector>`. The build copies these files without parsing them, so a broken one
 * crashes the app only when a screen first draws it. A vector has no text, so text in one is an attribute that fell out
 * of its tag.
 */
class DrawableXmlTest {

    @Test
    fun everyXmlDrawableIsAWellFormedVector() {
        val files =
            File(RESOURCES_PATH)
                .listFiles { dir -> dir.isDirectory && (dir.name == "drawable" || dir.name.startsWith("drawable-")) }
                .orEmpty()
                .flatMap { dir -> dir.walk().filter { it.isFile && it.extension == "xml" } }
                .sorted()
        assertTrue(files.isNotEmpty(), "no XML drawables found in ${File(RESOURCES_PATH).absolutePath}")

        val bad = files.mapNotNull { file ->
            problem(file)?.let { "${file.relativeTo(File(RESOURCES_PATH))}: $it" }
        }
        assertTrue(bad.isEmpty(), "${bad.size} of ${files.size} XML drawables are broken:\n${bad.joinToString("\n")}")
    }

    /** What is wrong with [file], or null. */
    private fun problem(file: File): String? =
        try {
            val root = parsers.newDocumentBuilder().parse(file).documentElement
            val text = root.textContent.trim()
            when {
                root.tagName != "vector" -> "the root is <${root.tagName}>, not <vector>"
                // A ">" too early: the attributes after it become text and do nothing.
                text.isNotEmpty() -> "text outside a tag: $text"
                else -> null
            }
        } catch (e: SAXException) {
            e.toString()
        }

    private companion object {
        /** The tests run in core/resources. */
        const val RESOURCES_PATH = "src/commonMain/composeResources"

        /** Namespace-aware, as the app's own parser is: an undeclared prefix is an error too. */
        val parsers: DocumentBuilderFactory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
    }
}
