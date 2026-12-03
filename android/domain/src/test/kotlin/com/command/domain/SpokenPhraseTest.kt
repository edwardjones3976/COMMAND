package com.command.domain

import com.command.domain.handshake.SpokenPhrase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The voice handshake's check (M13c): words only, any guess, and at most a quarter of the phrase may differ. */
class SpokenPhraseTest {

    private val phrase = "Up and moving now" // 17 characters as compared: a quarter is 4.25 edits

    @Test
    fun `the phrase as said is right, whatever the capitals and punctuation the recogniser writes`() {
        assertTrue(SpokenPhrase.matches(listOf("up and moving now"), phrase))
        assertTrue(SpokenPhrase.matches(listOf("Up, and moving now!"), phrase))
        assertTrue(SpokenPhrase.matches(listOf("  UP   and moving... now  "), phrase))
        assertEquals("up and moving now", SpokenPhrase.normalize("Up, and   moving—now!"))
    }

    @Test
    fun `an apostrophe is not a gap, so a contraction heard without one is the same word`() {
        assertEquals("dont stop", SpokenPhrase.normalize("Don't stop"))
        assertEquals("dont stop", SpokenPhrase.normalize("Don’t stop"))
        assertTrue(SpokenPhrase.matches(listOf("dont stop me now"), "Don't stop me now"))
    }

    @Test
    fun `a near miss within a quarter is right, and one just past it is not`() {
        assertTrue("one edit", SpokenPhrase.matches(listOf("up and movin now"), phrase))
        assertEquals(4, SpokenPhrase.distance("up an movin n", "up and moving now"))
        assertTrue("four edits", SpokenPhrase.matches(listOf("up an movin n"), phrase))
        assertEquals(5, SpokenPhrase.distance("op an movin n", "up and moving now"))
        assertFalse("five edits", SpokenPhrase.matches(listOf("op an movin n"), phrase))
        assertFalse(SpokenPhrase.matches(listOf("five more minutes"), phrase))
    }

    @Test
    fun `the bound is a quarter of the phrase, inclusive`() {
        val twenty = "abcde fghij klmno pq" // 20 characters
        assertEquals(20, SpokenPhrase.normalize(twenty).length)
        assertTrue(SpokenPhrase.matches(listOf("abcde fghij klmno pqXXXXX"), twenty)) // 5 inserts = 0.25
        assertFalse(SpokenPhrase.matches(listOf("abcde fghij klmno pqXXXXXX"), twenty)) // 6 = 0.3
        assertEquals(0.25, SpokenPhrase.MAX_DISTANCE_RATIO, 0.0)
    }

    @Test
    fun `any of the guesses will do, and none, or only blank ones, never will`() {
        assertTrue(SpokenPhrase.matches(listOf("open the door", "up and moving now"), phrase))
        assertFalse(SpokenPhrase.matches(emptyList(), phrase))
        assertFalse(SpokenPhrase.matches(listOf("", "   ", "?!"), phrase))
        assertFalse(SpokenPhrase.heardAnything(listOf("", " ", "...")))
        assertTrue(SpokenPhrase.heardAnything(listOf("", "up")))
    }

    @Test
    fun `a short phrase must be heard exactly, so a share of it cannot let a different word through`() {
        assertTrue(SpokenPhrase.matches(listOf("go now"), "Go now"))
        assertFalse("one edit in six characters", SpokenPhrase.matches(listOf("no now"), "Go now"))
        assertFalse(SpokenPhrase.matches(listOf("go"), "Go now"))
    }

    @Test
    fun `an empty phrase is never matched`() {
        assertFalse(SpokenPhrase.matches(listOf(""), ""))
        assertFalse(SpokenPhrase.matches(listOf("anything"), "  "))
    }

    @Test
    fun `the edit distance counts inserts, deletes and replacements`() {
        assertEquals(0, SpokenPhrase.distance("same", "same"))
        assertEquals(3, SpokenPhrase.distance("kitten", "sitting"))
        assertEquals(4, SpokenPhrase.distance("", "four"))
        assertEquals(4, SpokenPhrase.distance("four", ""))
        assertEquals(1, SpokenPhrase.distance("flaw", "flaws"))
    }

    @Test
    fun `letters of any script are words`() {
        assertEquals("debout maintenant", SpokenPhrase.normalize("Debout, maintenant !"))
        assertEquals("ステップ 1", SpokenPhrase.normalize("ステップ・1"))
        assertTrue(SpokenPhrase.matches(listOf("Lève-toi maintenant"), "lève toi maintenant"))
    }
}
