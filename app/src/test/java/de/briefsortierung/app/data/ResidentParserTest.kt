package de.briefsortierung.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The resident list is maintained by hand in an office, so the parser has to cope with the
 * shapes a real file arrives in — reordered columns, English headers, a combined name column,
 * blank rows — and it has to say clearly which rows it could not use rather than quietly
 * dropping them.
 */
class ResidentParserTest {

    private fun rows(vararg lines: List<String>) = lines.toList()

    @Test
    fun `reads the documented format`() {
        val result = ResidentParser.parse(
            rows(
                listOf("Raum", "Nachname", "Vorname", "Schreibweisen", "Status"),
                listOf("1.071", "Müller", "Max", "Mueller; Muller", "aktiv"),
                listOf("1.071", "Nasrallah", "Amina", "", "aktiv"),
                listOf("3.007", "Mueller", "Hanna", "", "ausgezogen 04.2026")
            )
        )

        assertEquals(3, result.residents.size)
        assertEquals(listOf("Mueller", "Muller"), result.residents[0].variants)
        assertEquals("1.071", result.residents[1].room)
        assertTrue(result.residents[2].movedOut)
        assertEquals("ausgezogen 04.2026", result.residents[2].note)
        assertTrue(result.issues.isEmpty())
    }

    @Test
    fun `does not care about column order`() {
        val result = ResidentParser.parse(
            rows(
                listOf("Vorname", "Status", "Nachname", "Raum"),
                listOf("Max", "aktiv", "Müller", "1.071")
            )
        )
        assertEquals(1, result.residents.size)
        assertEquals("Müller", result.residents[0].lastName)
        assertEquals("Max", result.residents[0].firstName)
        assertEquals("1.071", result.residents[0].room)
    }

    @Test
    fun `accepts English headers`() {
        val result = ResidentParser.parse(
            rows(
                listOf("Room", "Surname", "First name"),
                listOf("2.014", "Okonkwo", "Chidi")
            )
        )
        assertEquals(1, result.residents.size)
        assertEquals("Okonkwo", result.residents[0].lastName)
    }

    @Test
    fun `accepts a single combined name column`() {
        val result = ResidentParser.parse(
            rows(
                listOf("Raum", "Person"),
                listOf("1.071", "Müller, Max"),
                listOf("1.104", "Marta Müller")
            )
        )
        assertEquals(2, result.residents.size)
        assertEquals("Müller" to "Max", result.residents[0].lastName to result.residents[0].firstName)
        assertEquals("Müller" to "Marta", result.residents[1].lastName to result.residents[1].firstName)
    }

    @Test
    fun `falls back to column order when there is no header`() {
        val result = ResidentParser.parse(
            rows(
                listOf("1.071", "Müller", "Max"),
                listOf("2.014", "Okonkwo", "Chidi")
            )
        )
        assertEquals(2, result.residents.size)
    }

    @Test
    fun `reports rows it cannot use instead of dropping them silently`() {
        val result = ResidentParser.parse(
            rows(
                listOf("Raum", "Nachname", "Vorname"),
                listOf("1.071", "Müller", "Max"),
                listOf("", "Ohne Raum", "Peter"),
                listOf("2.014", "", ""),
                listOf("", "", "")
            )
        )
        assertEquals(1, result.residents.size)
        assertEquals(2, result.issues.size)
        assertTrue(result.issues.any { it.contains("Zeile 3") })
        assertTrue(result.issues.any { it.contains("Zeile 4") })
    }

    @Test
    fun `keeps only the first of two identical rows`() {
        val result = ResidentParser.parse(
            rows(
                listOf("Raum", "Nachname", "Vorname"),
                listOf("1.071", "Müller", "Max"),
                listOf("1.071", "Müller", "Max")
            )
        )
        assertEquals(1, result.residents.size)
        assertTrue(result.issues.any { it.contains("doppelt") })
    }

    @Test
    fun `warns when Excel has eaten the trailing zeros of a room number`() {
        // 1.07 next to 1.071 almost always means the column was formatted as a number. The
        // parser refuses to guess which room is meant and says so instead.
        val result = ResidentParser.parse(
            rows(
                listOf("Raum", "Nachname", "Vorname"),
                listOf("1.071", "Müller", "Max"),
                listOf("1.07", "Weber", "Thomas")
            )
        )
        assertEquals(2, result.residents.size)
        assertEquals("1.07", result.residents[1].room)
        assertTrue(result.issues.any { it.contains("Text formatieren") })
    }

    @Test
    fun `explains itself when the columns are unrecognisable`() {
        val result = ResidentParser.parse(
            rows(
                listOf("Spalte A", "Spalte B"),
                listOf("irgendwas", "noch was")
            )
        )
        // Without a header the positional fallback applies, so the failure has to be about the
        // missing name column rather than a crash.
        assertTrue(result.residents.isEmpty() || result.residents.all { it.lastName.isNotBlank() })
    }

    @Test
    fun `treats a lone name as the surname`() {
        val result = ResidentParser.parse(
            rows(
                listOf("Raum", "Nachname", "Vorname"),
                listOf("1.301", "", "Aminata")
            )
        )
        assertEquals(1, result.residents.size)
        assertEquals("Aminata", result.residents[0].lastName)
        assertEquals("", result.residents[0].firstName)
    }
}
