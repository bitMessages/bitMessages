package com.yet1other.bit.feature.live.mapper

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class NameSkeletonTest {

    private fun assertSame(expected: String, vararg names: String) {
        val key = NameSkeleton.of(expected)
        for (name in names) assertEquals(key, NameSkeleton.of(name), "\"$name\" should look like \"$expected\"")
    }

    @Test
    fun cyrillicAndGreekLookAlikesAreTheLatinName() {
        assertSame("Alex", "Аlex", "Αlex", "Аӏех")
        assertSame("paypal", "раypal", "pаypаl", "раураl")
    }

    @Test
    fun fullwidthAndOtherCompatibilityFormsAreTheirPlainLetters() {
        assertSame("Alex", "Ａｌｅｘ", "𝐀lex")
    }

    @Test
    fun caseSpacesAndInvisibleCharactersDoNotCount() {
        assertSame("Alex", " ALEX ", "alex", "Alex​", "A⁠lex", "Alex‎", "﻿Alex️")
        assertEquals("al ex", NameSkeleton.of("Al ​  Ex"))
    }

    @Test
    fun digitsThatLookLikeLettersAreThoseLetters() {
        assertSame("Bob", "B0b")
        assertSame("Ilya", "llya", "1lya")
    }

    @Test
    fun marksInAnyOrderGiveOneKey() {
        // Re-review R1: precomposed, and decomposed with the marks in both orders, render the same.
        assertSame("Nguy\u1EC7t", "Nguye\u0323\u0302t", "Nguye\u0302\u0323t", "Nguy\u1EB9\u0302t", "Nguy\u00EA\u0323t")
        assertSame("Ph\u1EADm", "Pha\u0323\u0302m", "Pha\u0302\u0323m", "Ph\u00E2\u0323m")
    }

    @Test
    fun marksOfTheSameClassKeepTheirOrder() {
        // Both above the letter (class 230): the order is visible, so the names stay different.
        assertNotEquals(NameSkeleton.of("a\u0301\u0302"), NameSkeleton.of("a\u0302\u0301"))
    }

    @Test
    fun aHangulSyllableIsItsJamo() {
        assertSame("각", "각")
    }

    @Test
    fun differentNamesStayDifferent() {
        assertNotEquals(NameSkeleton.of("Alex"), NameSkeleton.of("Alexa"))
        assertNotEquals(NameSkeleton.of("Nino"), NameSkeleton.of("Nina"))
        assertNotEquals(NameSkeleton.of("דנה"), NameSkeleton.of("דני"), "Hebrew")
        assertNotEquals(NameSkeleton.of("علي"), NameSkeleton.of("عمر"), "Arabic")
        assertNotEquals(NameSkeleton.of("Alex"), NameSkeleton.of("Aléx"), "an accent is visible")
    }

    @Test
    fun aNameOfOnlyInvisibleCharactersHasAnEmptyKey() {
        assertEquals("", NameSkeleton.of("ㅤ⠀ ​"))
    }
}
