package com.splittrip.core

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TextRulesTest {
    @Test
    fun `names are non-blank, counted in code points, without invisible characters`() {
        assertTrue(TextRules.isName("리쥔이"))
        assertTrue(TextRules.isName("x".repeat(80)))
        assertFalse(TextRules.isName("x".repeat(81)))
        assertTrue(TextRules.isName("😀".repeat(80)))
        assertTrue(TextRules.isName("x".repeat(120), TextRules.TITLE_MAX))
        assertFalse(TextRules.isName("   "))
        assertFalse(TextRules.isName("Zero​width"))
        assertFalse(TextRules.isName("Line\nbreak"))
        assertFalse(TextRules.isName("Bidi‮override"))
        assertFalse(TextRules.isName("Para graph"))
        assertTrue(TextRules.hasInvisible("a‍b"))
        assertFalse(TextRules.hasInvisible("Black pork dinner"))
    }

    @Test
    fun `notes allow line breaks and tabs but no other control or format characters`() {
        assertTrue(TextRules.isNoteText("Line one\r\nLine two\tend"))
        assertFalse(TextRules.isNoteText("bell\u0007"))
        assertFalse(TextRules.isNoteText("zero​width"))
        assertTrue(TextRules.isNoteLength("x".repeat(500)))
        assertFalse(TextRules.isNoteLength("x".repeat(501)))
    }
}
