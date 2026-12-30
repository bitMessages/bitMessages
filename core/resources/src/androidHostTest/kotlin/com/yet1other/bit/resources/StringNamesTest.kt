package com.yet1other.bit.resources

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Every name is in one string file of a language only. The build takes the same name in two files (strings.xml and
 * strings_home.xml, say) without a word, and the app crashes when a screen first asks for it.
 */
class StringNamesTest {

    @Test
    fun noNameIsInTwoFilesOfOneLanguage() {
        val languages =
            File(RESOURCES_PATH)
                .listFiles { dir -> dir.isDirectory && (dir.name == "values" || dir.name.startsWith("values-")) }
                .orEmpty()
                .sorted()
        assertTrue(languages.isNotEmpty(), "no string files found in ${File(RESOURCES_PATH).absolutePath}")

        val twice = languages.flatMap { language ->
            language
                .listFiles { file -> file.extension == "xml" }
                .orEmpty()
                .sorted()
                .flatMap { file -> names(file).map { it to file.name } }
                .groupBy({ it.first }, { it.second })
                .filterValues { it.size > 1 }
                .map { (name, files) -> "${language.name}: $name is in ${files.joinToString()}" }
        }
        assertTrue(twice.isEmpty(), twice.joinToString("\n"))
    }

    /** "string/home_title": a string and a plural may share a name. */
    private fun names(file: File): List<String> {
        val children = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement.childNodes
        return (0 until children.length)
            .map(children::item)
            .filter { it.attributes != null }
            .map { "${it.nodeName}/${it.attributes.getNamedItem("name").nodeValue}" }
    }

    private companion object {
        /** The tests run in core/resources. */
        const val RESOURCES_PATH = "src/commonMain/composeResources"
    }
}
