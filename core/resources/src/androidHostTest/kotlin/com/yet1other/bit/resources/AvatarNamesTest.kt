package com.yet1other.bit.resources

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The picker names shapes and colours by their index, so a language that has these arrays needs a name for every entry
 * of the tables. After a new shape or colour delete the array in the other languages: they show the English names until
 * the translations before the next release.
 */
class AvatarNamesTest {
    @Test
    fun everyShapeAndColourHasANameOfItsOwn() {
        val folders = File(RESOURCES_PATH).list { _, name -> name == "values" || name.startsWith("values-") }.orEmpty()
        assertTrue(folders.isNotEmpty(), "no string files found in ${File(RESOURCES_PATH).absolutePath}")
        folders.forEach { folder ->
            assertNames(folder, "avatar_shape_names", AvatarShapes.all.size)
            assertNames(folder, "avatar_color_names", AvatarPalette.colors.size)
        }
        assertEquals(AvatarPalette.colors.size, names("values", "avatar_color_names")?.size)
        assertEquals(AvatarShapes.all.map { it.name }, names("values", "avatar_shape_names"))
    }

    private fun assertNames(folder: String, array: String, count: Int) {
        val names = names(folder, array) ?: return
        assertEquals(count, names.size, "$folder/$array")
        assertEquals(count, names.toSet().size, "$folder/$array has a name twice")
        assertTrue(names.none { it.isBlank() }, "$folder/$array")
    }

    private fun names(folder: String, array: String): List<String>? {
        val file = File("$RESOURCES_PATH/$folder/strings_avatar.xml").takeIf(File::exists) ?: return null
        val arrays =
            DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).getElementsByTagName("string-array")
        val element =
            (0 until arrays.length)
                .map { arrays.item(it) }
                .singleOrNull { it.attributes.getNamedItem("name").nodeValue == array } ?: return null
        val children = (0 until element.childNodes.length).map { element.childNodes.item(it) }
        return children.filter { it.nodeName == "item" }.map { it.textContent }
    }

    private companion object {
        /** The tests run in core/resources. */
        const val RESOURCES_PATH = "src/commonMain/composeResources"
    }
}
