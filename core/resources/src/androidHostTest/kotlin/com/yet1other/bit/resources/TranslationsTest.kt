package com.yet1other.bit.resources

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.w3c.dom.Element

/**
 * What a translated text must have to work: the placeholders of the English one, the plural forms of its grammar,
 * arrays of the same length. A text that is not there is no problem here, since the app shows the English one: new
 * texts are written in English only and translated before a release (scripts/translations.py, CONTRIBUTING.md).
 */
class TranslationsTest {

    private val english = strings(File(RESOURCES_PATH, "values"))

    /** The English texts of the last pass of translations: another text is one that waits for the next pass. */
    private val translatedEnglish = strings(File(TRANSLATED_PATH))
    private val languages = languageFolders(File(RESOURCES_PATH)).filter { it.name != "values" }

    @Test
    fun placeholdersAreTheSame() = noProblems { folder ->
        inEnglishToo(folder).flatMap { (name, value) ->
            val expected = english.getValue(name).values.flatMap(::placeholders).toSet()
            value.mapNotNull { (form, text) ->
                val given = placeholders(text).toSet()
                // "One photo", "two photos": these forms may say the number in words.
                val missing = (expected - given).filterNot { form in FORMS_IN_WORDS && it.endsWith("d") }
                // One that English no longer has crashes the app; one that is new there waits for the next pass.
                val wrong = (given - expected) + missing.filter { english[name] == translatedEnglish[name] }
                "$name ($form): $wrong in \"$text\"".takeIf { wrong.isNotEmpty() }
            }
        }
    }

    @Test
    fun pluralsHaveTheFormsOfTheLanguage() = noProblems { folder ->
        val forms = pluralForms(language(folder))
        strings(folder)
            .filterKeys { it.startsWith("plurals/") }
            .filterValues { it.keys != forms }
            .map { (name, value) -> "$name has ${value.keys}, needs $forms" }
    }

    @Test
    fun arraysAreAsLongAsInEnglish() = noProblems { folder ->
        inEnglishToo(folder)
            .filterKeys { it.startsWith("string-array/") }
            .filter { (name, value) -> value.size != english.getValue(name).size }
            .map { (name, value) -> "$name has ${value.size} items, needs ${english.getValue(name).size}" }
    }

    @Test
    fun noTextIsEmpty() = noProblems { folder ->
        strings(folder)
            .filterValues { value -> value.values.any(String::isBlank) }
            .map { (name, _) -> "$name is empty" }
    }

    /** Android 13 and later offer the languages of this file on the app's language page. */
    @Test
    fun androidListsEveryLanguage() {
        val file = File(ANDROID_PATH, "xml/locales_config.xml")
        val locales = parse(file).getElementsByTagName("locale")
        val listed = (0 until locales.length).map { (locales.item(it) as Element).getAttribute("android:name") }
        val expected = (languages.map(::language) + "en").map { ANDROID_TAGS[it] ?: it }
        assertEquals(expected.sorted(), listed.sorted())
    }

    @Test
    fun androidShortcutIsTranslated() {
        val folders = languageFolders(File(ANDROID_PATH)).filter { File(it, "strings.xml").exists() }
        val expected = (languages.map(File::getName) + "values").map { ANDROID_FOLDERS[it] ?: it }
        assertEquals(expected.sorted(), folders.map(File::getName).sorted())
        val names = shortcutNames(folders.first { it.name == "values" })
        assertTrue(names.isNotEmpty(), "no shortcut texts found")
        assertEquals(emptyList(), folders.filter { shortcutNames(it) != names })
    }

    /** iOS offers the languages of the project, and asks for permissions with the texts of `InfoPlist.strings`. */
    @Test
    fun iosListsEveryLanguage() {
        val expected = (languages.map(::language) + "en").map { IOS_TAGS[it] ?: it }.sorted()

        val project = File(IOS_PATH, "iosApp.xcodeproj/project.pbxproj").readText()
        val regions = project.substringAfter("knownRegions = (").substringBefore(")").split(',')
        assertEquals(
            expected,
            regions.map { it.trim(' ', '\n', '\t', '"') }.filter { it !in setOf("", "Base") }.sorted(),
        )

        val folders = File(IOS_PATH, "iosApp").listFiles { file -> file.extension == "lproj" }.orEmpty()
        assertEquals(expected, folders.map { it.nameWithoutExtension }.sorted())
        val names = infoPlistNames(folders.first { it.name == "en.lproj" })
        assertEquals(emptyList(), folders.filter { !names.containsAll(infoPlistNames(it)) })
    }

    private fun noProblems(check: (File) -> List<String>) {
        assertTrue(languages.isNotEmpty(), "no languages found in ${File(RESOURCES_PATH).absolutePath}")
        val problems = languages.flatMap { folder -> check(folder).map { "${folder.name}: $it" } }
        assertTrue(problems.isEmpty(), problems.joinToString("\n", prefix = "$HOW_TO_FIX\n"))
    }

    private fun inEnglishToo(folder: File) = strings(folder).filterKeys(english::contains)

    /**
     * "string/home_title" to its texts: one of a string, one for each form of a plural, one for each item of an array.
     */
    private fun strings(folder: File): Map<String, Map<String, String>> =
        folder
            .listFiles { file -> file.name.startsWith("strings") && file.extension == "xml" }
            .orEmpty()
            .flatMap { file -> children(parse(file).documentElement) }
            .associate { element ->
                val items = children(element)
                "${element.tagName}/${element.getAttribute("name")}" to
                    when (element.tagName) {
                        "plurals" -> items.associate { it.getAttribute("quantity") to it.textContent }
                        "string-array" -> items.withIndex().associate { "${it.index}" to it.value.textContent }
                        else -> mapOf("other" to element.textContent)
                    }
            }

    private fun parse(file: File) = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)

    private fun children(element: Element): List<Element> =
        (0 until element.childNodes.length).map(element.childNodes::item).filterIsInstance<Element>()

    private fun placeholders(text: String) = PLACEHOLDER.findAll(text).map { it.value }

    /** Without the app's name, which is the same in every language. */
    private fun shortcutNames(folder: File) = strings(folder).keys.filter { "/shortcut_" in it }.toSet()

    private fun infoPlistNames(folder: File): List<String> =
        File(folder, "InfoPlist.strings").readLines().filter { it.startsWith('"') }.map { it.substringBefore("\" = ") }

    /** "values-b+zh+Hant" is "zh-Hant", "values-pt-rBR" is "pt-BR". */
    private fun language(folder: File): String =
        folder.name.removePrefix("values-").removePrefix("b+").replace('+', '-').replace("-r", "-")

    /**
     * The forms that Compose picks from (CLDR). "many" of Spanish, French, Italian and Portuguese is for whole
     * millions, which the app never counts, so these have two forms here.
     */
    private fun pluralForms(language: String): Set<String> =
        when (language.substringBefore('-')) {
            "id",
            "ja",
            "km",
            "ko",
            "ms",
            "my",
            "th",
            "vi",
            "zh" -> setOf("other")
            "hr",
            "ro",
            "sr" -> setOf("one", "few", "other")
            "he" -> setOf("one", "two", "other")
            "be",
            "cs",
            "pl",
            "ru",
            "uk" -> setOf("one", "few", "many", "other")
            "ar" -> setOf("zero", "one", "two", "few", "many", "other")
            else -> setOf("one", "other")
        }

    private companion object {
        /** The tests run in core/resources. */
        const val RESOURCES_PATH = "src/commonMain/composeResources"
        const val TRANSLATED_PATH = "translated-english"
        const val ANDROID_PATH = "../../app/androidApp/src/main/res"
        const val IOS_PATH = "../../app/iosApp"

        const val HOW_TO_FIX =
            "After a change of the English text delete the entry in these languages: they show English until the " +
                "translations before the next release."

        val PLACEHOLDER = Regex("""%\d+\$[sd]""")
        val FORMS_IN_WORDS = setOf("zero", "one", "two")

        /** Where a system's name of a language is not the one of our folder. */
        val ANDROID_TAGS = mapOf("zh" to "zh-Hans")
        val ANDROID_FOLDERS = mapOf("values-he" to "values-iw", "values-id" to "values-in")
        val IOS_TAGS = mapOf("zh" to "zh-Hans", "zh-Hant-HK" to "zh-HK", "pt" to "pt-PT")

        fun languageFolders(parent: File): List<File> =
            parent
                .listFiles { dir -> dir.isDirectory && (dir.name == "values" || dir.name.startsWith("values-")) }
                .orEmpty()
                .filter { it.name != "values-night" }
                .sorted()
    }
}
