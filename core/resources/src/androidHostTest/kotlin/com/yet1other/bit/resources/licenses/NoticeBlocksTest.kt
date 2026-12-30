package com.yet1other.bit.resources.licenses

import com.mikepenz.aboutlibraries.entity.Developer
import com.mikepenz.aboutlibraries.entity.Library
import com.mikepenz.aboutlibraries.entity.License
import com.mikepenz.aboutlibraries.entity.Organization
import kotlin.test.Test
import kotlin.test.assertEquals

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
    fun aLibraryReadsInOrderWithItsLicenseTextsOnly() {
        val library =
            Library(
                uniqueId = "g:a",
                artifactVersion = "1",
                name = "A",
                description = "Includes:\n• P (Zlib)",
                website = "https://example.org",
                developers = listOf(Developer("Dev", null)),
                organization = Organization("Org", null),
                scm = null,
                licenses =
                    linkedSetOf(
                        License("MIT", null, spdxId = "MIT", hash = "MIT"),
                        License("MIT License (A)", null, licenseContent = "Copyright A\n\nTerms", hash = "mit-a"),
                        License("NOTICE (A)", null, licenseContent = "NOTICE text", hash = "notice-a"),
                    ),
            )

        assertEquals(
            listOf(
                NoticeBlock.Line("g:a\nhttps://example.org", LineStyle.Plain),
                NoticeBlock.Line("Org, Dev", LineStyle.Plain),
                NoticeBlock.Line("Includes:\n• P (Zlib)", LineStyle.Plain),
                NoticeBlock.Heading("MIT License (A)"),
                NoticeBlock.Line("Copyright A", LineStyle.License),
                NoticeBlock.Line("Terms", LineStyle.License),
                NoticeBlock.Heading("NOTICE (A)"),
                NoticeBlock.Line("NOTICE text", LineStyle.License),
            ),
            library.noticeBlocks(),
        )
    }
}
