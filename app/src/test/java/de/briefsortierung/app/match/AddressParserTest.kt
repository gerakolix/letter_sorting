package de.briefsortierung.app.match

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The parser has two jobs the matcher relies on: deciding which lines could be a name, and
 * deciding whether the frame even looks like a letter. The second one is what stops the
 * scanner buzzing at a keyboard or a book page that happens to contain a name-like word.
 */
class AddressParserTest {

    private fun lines(vararg text: String) = text.map { OcrLine(it) }

    // ------------------------------------------------------------------ envelope structure

    @Test
    fun `a postcode line marks the frame as an envelope`() {
        val parsed = AddressParser.parse(lines("Max Müller", "Ahornweg 14", "50667 Köln"))
        assertTrue(parsed.hasStructure)
    }

    @Test
    fun `a leading honorific marks the frame as an envelope`() {
        val parsed = AddressParser.parse(lines("Herrn", "Max Müller"))
        assertTrue(parsed.hasStructure)
    }

    @Test
    fun `a street and house number marks the frame as an envelope`() {
        val parsed = AddressParser.parse(lines("Max Müller", "Ahornweg 14"))
        assertTrue(parsed.hasStructure)
    }

    @Test
    fun `random text with a name-like word is not an envelope`() {
        // The failure this guards against: hovering over a keyboard or a page of prose and
        // catching a word that happens to match a resident's surname.
        val parsed = AddressParser.parse(lines("asdf qwer", "the quick brown", "Müller notes"))
        assertFalse(parsed.hasStructure)
    }

    @Test
    fun `a bare name on its own is not enough structure`() {
        val parsed = AddressParser.parse(lines("Max Müller"))
        assertFalse(parsed.hasStructure)
    }

    // ------------------------------------------------------------------ sender vs recipient by size

    @Test
    fun `the larger printed line outranks a smaller one`() {
        // No postcode to anchor on, so only geometry can tell them apart: the sender is small
        // text near the top, the recipient is larger text below.
        val geometry = listOf(
            OcrLine("Kleiner Absender", top = 10f, bottom = 22f, height = 12f),
            OcrLine("Max Müller", top = 120f, bottom = 150f, height = 30f)
        )
        val names = AddressParser.parse(geometry).nameLines
        val recipient = names.maxByOrNull { it.weight }
        assertTrue("expected the larger line to win", recipient?.text == "Max Müller")
    }
}
