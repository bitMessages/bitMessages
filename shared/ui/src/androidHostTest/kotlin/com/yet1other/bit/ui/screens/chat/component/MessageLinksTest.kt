package com.yet1other.bit.ui.screens.chat.component

import kotlin.test.Test
import kotlin.test.assertEquals

/** What a message links and what it leaves alone. Each line: the text, then the address of each link in it. */
class MessageLinksTest {

    private fun check(vararg cases: Pair<String, List<String>>) {
        assertEquals(
            cases.toList().joinToString("\n"),
            cases.map { (text, _) -> text to findLinks(text).map { it.url } }.joinToString("\n"),
        )
    }

    private fun checkNone(vararg texts: String) = check(*texts.map { it to emptyList<String>() }.toTypedArray())

    private infix fun String.links(url: String) = this to listOf(url)

    @Test
    fun webAddresses() =
        check(
            "see https://example.com/a?b=1 and http://example.org or www.example.net/x" to
                listOf("https://example.com/a?b=1", "http://example.org", "https://www.example.net/x"),
            "Look: https://example.com." links "https://example.com",
            "(see https://example.com/x)" links "https://example.com/x",
            "https://en.wikipedia.org/wiki/Mesh_(networking)!" links "https://en.wikipedia.org/wiki/Mesh_(networking)",
            "https://example.com/readme.md" links "https://example.com/readme.md",
            "https://example.com/+79991234567" links "https://example.com/+79991234567",
        )

    @Test
    fun bareDomains() =
        check(
            "example.com" links "https://example.com",
            "Try example.com, please" links "https://example.com",
            "(example.com/map?x=1#top)." links "https://example.com/map?x=1#top",
            "«bbc.co.uk»" links "https://bbc.co.uk",
            "EXAMPLE.COM" links "https://EXAMPLE.COM",
            "docs.my-site.ge:8080/a" links "https://docs.my-site.ge:8080/a",
            "163.com/news" links "https://163.com/news",
            "кто.рф" links "https://кто.рф",
            "example.rs/page" links "https://example.rs/page",
            "example.com and example.org" to listOf("https://example.com", "https://example.org"),
        )

    @Test
    fun emailAddresses() =
        check(
            "Write to sam.k+camp@example.com!" links "mailto:sam.k+camp@example.com",
            "<nino@mail.example.ge>" links "mailto:nino@mail.example.ge",
        )

    @Test
    fun phoneNumbers() =
        check(
            "+995 555 12 34 56" links "tel:+995555123456",
            "Tel:+79991234567." links "tel:+79991234567",
            "+7 (999) 123-45-67, ask for Sam" links "tel:+79991234567",
            "+1 555-123-4567" links "tel:+15551234567",
            "+49 30 1234567" links "tel:+49301234567",
            "+7 999 123 45 67 14:30" links "tel:+79991234567",
            "8 800 555 35 35" links "tel:88005553535",
            "8(999)123-45-67" links "tel:89991234567",
            "89991234567" links "tel:89991234567",
            "(555) 123-45-67" links "tel:5551234567",
            "555-123-4567" links "tel:5551234567",
        )

    @Test
    fun codes() =
        checkNone(
            "123456",
            "123-456",
            "482 913",
            "AB12.CD34",
            "1234567890",
            "1234 5678 9012 3456",
            "12345 67890 12345 67890",
            "8800 5553 5353 5000",
            "8 800 555 35 35 11 22",
            "3F2A",
            "#3F2A",
            "ID-555-123-4567",
            "A+79991234567",
            "+12",
            "+1234",
            "+7 999 123",
            "GE29NB0000000101904917",
            "555-123-45678",
            "1.2.3.4.5",
        )

    @Test
    fun timesAndDates() =
        checkNone(
            "14:30",
            "14:30-15:45",
            "14.30",
            "5.am",
            "at 5.30pm",
            "2026-12-24",
            "24.12.2026",
            "24.12.2026 14:30",
            "2026-12-24T14:30:00+04:00",
        )

    @Test
    fun versionsAndNumbers() =
        checkNone(
            "1.2.3",
            "v1.2.3",
            "2.4.0-beta.1",
            "Kotlin 2.4",
            "192.168.1.1",
            "41.7151, 44.8271",
            "3.14",
            "10.5%",
            "e.g. this",
            "i.e.",
            "a.m.",
        )

    @Test
    fun fileNames() =
        checkNone(
            "notes.txt",
            "README.md",
            "script.py",
            "main.rs",
            "run.sh",
            "backup.zip",
            "clip.mov",
            "libfoo.so",
            "photo.jpg",
            "trail-map.pdf",
            "icon@2x.png",
            "archive.tar.gz",
            "node.js",
            "BitMessage.app",
            "ChatRow.kt",
            "~/notes.txt",
            "/etc/hosts.md",
        )

    @Test
    fun prices() =
        checkNone(
            "$5.00",
            "12.50",
            "1,299.99",
            "€10.99",
            "+12 345 678 ₽",
            "+12345678$",
            "+1 555-123-4567$",
            "1 000 000",
            "8 800 555 35 35 ₽",
            "10.000.000",
            "+12.50",
        )

    @Test
    fun otherSchemesAndHalfAddressesStayPlain() =
        checkNone(
            "intent://scan",
            "javascript:alert(1)",
            "tel:123",
            "ftp://example.com",
            "tg://example.com/x",
            "just https:// and www.",
            "sam@",
            "@sam",
            "@example.com",
            "sam@example",
            "a@b@example.com",
            ".com",
            "example..com",
            "-example.com",
            "example.com:abc",
            "Come home.It was late",
            "wait...what",
            "path/to/example.com",
        )

    /** A Cyrillic letter in a Latin name: it does not open what it reads. */
    @Test fun aNameInTwoAlphabetsStaysPlain() = checkNone("\u0430pple.com", "пример.com")

    @Test
    fun theRangeAndTheTextAreAsWritten() {
        val text = "go to (www.example.net), call +995 555 12 34 56 now"
        val links = findLinks(text)
        assertEquals(listOf("www.example.net", "+995 555 12 34 56"), links.map { it.text })
        assertEquals(links.map { it.text }, links.map { text.substring(it.range) })
    }
}
