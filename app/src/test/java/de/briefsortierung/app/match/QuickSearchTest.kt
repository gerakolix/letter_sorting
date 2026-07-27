package de.briefsortierung.app.match

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The manual search exists for the letters the camera cannot read, so what matters is how few
 * keystrokes it takes to reach one person — and that the forgiving matching never pushes the
 * obvious answer below a fuzzy one.
 */
class QuickSearchTest {

    private val index = TestResidents.index

    private fun topOf(query: String): String? =
        QuickSearch.search(query, index).firstOrNull()?.resident?.listName

    private fun namesOf(query: String): List<String> =
        QuickSearch.search(query, index).map { it.resident.listName }

    @Test
    fun `surname prefix then given-name prefix finds one person`() {
        assertEquals("Müller, Max", topOf("mül ma"))
    }

    @Test
    fun `works without typing the umlaut`() {
        assertEquals("Müller, Max", topOf("mul ma"))
    }

    @Test
    fun `works with the ue spelling`() {
        assertEquals("Müller, Max", topOf("muel ma"))
    }

    @Test
    fun `works with the two parts the other way round`() {
        assertEquals("Müller, Max", topOf("ma mül"))
    }

    @Test
    fun `prefers the name the query covers more completely`() {
        // "ma" is the whole of Max but only part of Maxim, and both surnames match "mul".
        val results = namesOf("mul ma")
        assertEquals("Müller, Max", results.first())
        assertTrue("Muller, Maxim" in results)
    }

    @Test
    fun `finds every spelling of a surname and nothing else`() {
        val results = namesOf("mül").toSet()
        assertEquals(
            setOf(
                "Müller, Max",
                "Müller, Elena",
                "Müller, Marta",
                "Muller, Maxim",
                "Mueller, Hanna"
            ),
            results
        )
    }

    @Test
    fun `an exact prefix outranks a fuzzy one`() {
        // "schmit" really is the start of Schmitt, so Schmitt must come first even though
        // Schmidt is one edit away.
        assertEquals("Schmitt, Petra", topOf("schmit"))
        assertTrue("Schmidt, Lukas" in namesOf("schmit"))
    }

    @Test
    fun `tolerates one wrong character from four characters on`() {
        assertEquals("Schmidt, Lukas", topOf("schnidt"))
    }

    @Test
    fun `a short query does not tolerate typos`() {
        // With one edit allowed on three characters, "jul" would match "mul" and the list would
        // fill with strangers.
        assertTrue(namesOf("mül").none { it.startsWith("Hoffmann") })
    }

    @Test
    fun `a single token searches given names too`() {
        assertEquals("Sow, Aminata", topOf("aminata"))
    }

    @Test
    fun `finds people through their spelling variants`() {
        assertEquals("Krüger, Sven", topOf("krueg"))
    }

    @Test
    fun `digits search rooms instead of names`() {
        val results = QuickSearch.search("071", index)
        assertTrue(results.isNotEmpty())
        assertTrue(results.all { it.resident.room == "1.071" })
    }

    @Test
    fun `highlights the matched part of the name as it is actually spelled`() {
        val hit = QuickSearch.search("mül", index).first()
        val range = hit.lastNameHighlight
        assertNotNull("expected a highlight range", range)
        assertEquals("Mül", hit.resident.lastName.substring(range!!))
    }

    @Test
    fun `moved-out residents can be excluded`() {
        val withThem = namesOf("mül")
        val withoutThem = QuickSearch.search("mül", index, includeMovedOut = false)
            .map { it.resident.listName }

        assertTrue("Mueller, Hanna" in withThem)
        assertTrue("Mueller, Hanna" !in withoutThem)
    }

    @Test
    fun `an empty query returns nothing rather than everyone`() {
        assertTrue(QuickSearch.search("", index).isEmpty())
        assertTrue(QuickSearch.search("   ", index).isEmpty())
    }
}
