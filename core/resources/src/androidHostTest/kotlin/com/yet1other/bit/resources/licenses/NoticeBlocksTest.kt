package com.yet1other.bit.resources.licenses

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NoticeBlocksTest {

    @Test
    fun aLicenseSplitsAtBlankLinesAndKeepsItsIndent() {
        val text = "Title\n\n  1. First term,\n     continued.\n \n\n\n  2. Second term.\n"

        assertEquals(listOf("Title", "  1. First term,\n     continued.", "  2. Second term."), licenseBlocks(text))
    }

    @Test
    fun aLongParagraphSplitsEveryFortyLines() {
        val text = (1..90).joinToString("\n") { "line $it" }

        val blocks = licenseBlocks(text)

        assertEquals(listOf(40, 40, 10), blocks.map { it.lines().size })
        assertEquals(text, blocks.joinToString("\n"))
    }

    @Test
    fun aComponentReadsInOrderWithEachLicenseOnce() {
        val notices = LicenseNotices(
            components = emptyList(),
            texts = mapOf("apache" to "Apache\n\nTerms", "notice" to "NOTICE text", "zlib" to "zlib terms"),
        )
        val component = LicenseComponent(
            id = "c",
            name = "C",
            license = "Apache-2.0",
            url = "https://example.org",
            platforms = listOf("iOS"),
            copyright = listOf("Copyright C"),
            notice = "notice",
            texts = listOf("apache"),
            parts = listOf(
                LicensePart(name = "P", license = "Zlib", copyright = listOf("Copyright P"), texts = listOf("zlib")),
                LicensePart(name = "Q", license = "Apache-2.0", texts = listOf("apache")),
            ),
            modules = listOf("g:a 1", "g:b 1"),
        )

        assertEquals(
            listOf(
                NoticeBlock.Line("https://example.org", LineStyle.Plain),
                NoticeBlock.Line("Copyright C", LineStyle.Plain),
                NoticeBlock.Heading(HeadingKind.Notice),
                NoticeBlock.Line("NOTICE text", LineStyle.License),
                NoticeBlock.Heading(HeadingKind.Includes),
                NoticeBlock.Line("P (Zlib)", LineStyle.Strong),
                NoticeBlock.Line("Copyright P", LineStyle.Plain),
                NoticeBlock.Line("Q (Apache-2.0)", LineStyle.Strong),
                NoticeBlock.Heading(HeadingKind.Modules),
                NoticeBlock.Line("g:a 1\ng:b 1", LineStyle.Plain),
                NoticeBlock.Line("Apache", LineStyle.License),
                NoticeBlock.Line("Terms", LineStyle.License),
                NoticeBlock.Line("zlib terms", LineStyle.License),
            ),
            component.noticeBlocks(notices),
        )
    }

    @Test
    fun noBundledBlockIsLongerThanFortyLines() {
        val notices = parseLicenseNotices(File(NOTICES_PATH).readText())

        val blocks = notices.components.flatMap { it.noticeBlocks(notices) }.filterIsInstance<NoticeBlock.Line>()

        assertTrue(blocks.none { it.style == LineStyle.License && it.text.lines().size > MAX_BLOCK_LINES })
        // Nothing is lost: every non-blank line of every license text is in some block.
        val shown = blocks.flatMap { it.text.lines() }.map(String::trimEnd).toSet()
        val missing = notices.texts.values
            .flatMap { it.lines() }
            .map(String::trimEnd)
            .filter { it.isNotBlank() && it !in shown }
        assertEquals(emptyList(), missing.distinct())
    }

    private companion object {
        const val NOTICES_PATH = "src/commonMain/composeResources/$NOTICES_FILE"
    }
}
