package dev.mono.core

import org.junit.Assert.assertEquals
import org.junit.Test

class FoldTest {
    @Test
    fun foldRemovesCaseAccentsAndJoiners() {
        assertEquals("cafe del mar", fold("Café Del MAR"))
        assertEquals("میخواهم", fold("می‌خواهم"))
    }

    @Test
    fun foldUnifiesPersianAndArabicLetters() {
        assertEquals(fold("کتاب"), fold("كتاب"))
        assertEquals(fold("علی"), fold("علي"))
    }

    @Test
    fun foldUnifiesDigits() {
        assertEquals("2026", fold("٢٠٢٦"))
        assertEquals("2026", fold("۲۰۲۶"))
    }

    @Test
    fun foldDropsArabicVowelMarks() {
        assertEquals(fold("محمد"), fold("مُحَمَّد"))
    }
}
