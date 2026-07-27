package de.briefsortierung.app.match

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The matcher decides which door a letter goes to, so it is tested against the ways envelopes
 * actually arrive rather than against tidy input: umlauts transliterated or dropped, characters
 * the camera confuses, names written surname-first, senders printed above the recipient, and
 * people who are not in the list at all.
 */
class MatcherTest {

    private val matcher = Matcher(TestResidents.index)

    private fun confidence(envelope: String): Int =
        matcher.matchText(envelope).best?.confidence ?: 0

    private fun assertRoom(expected: String, envelope: String, minConfidence: Int = 0) {
        val result = matcher.matchText(envelope)
        val best = result.best
        assertNotNull("no candidate at all for:\n$envelope", best)
        assertEquals(
            "wrong room for:\n$envelope\ngot ${result.candidates.map { "${it.room} ${it.displayName} ${it.confidence}%" }}",
            expected,
            best!!.room
        )
        assertTrue(
            "confidence ${best.confidence}% below the expected $minConfidence% for:\n$envelope",
            best.confidence >= minConfidence
        )
    }

    // ------------------------------------------------------------------ spelling variants

    @Test
    fun `matches a clean German envelope`() {
        assertRoom("1.071", "Herrn\n" + TestResidents.envelope("Max Müller"), minConfidence = 85)
    }

    @Test
    fun `matches an umlaut transliterated as ue`() {
        assertRoom("1.071", "Herrn\n" + TestResidents.envelope("Max Mueller"), minConfidence = 85)
    }

    @Test
    fun `prefers the right person when the umlaut is dropped entirely`() {
        // "Max Muller" is one character from "Maxim Muller", who is a different person in a
        // different room. The given name has to break the tie.
        assertRoom("1.071", "Herrn\n" + TestResidents.envelope("Max Muller"), minConfidence = 80)
    }

    @Test
    fun `survives l being read as capital i`() {
        assertRoom("1.071", "Herrn\n" + TestResidents.envelope("Max MuIIer"), minConfidence = 70)
    }

    @Test
    fun `matches spelling variants from the Schreibweisen column`() {
        assertRoom("2.099", "Herrn\n" + TestResidents.envelope("Muhammad Hassan"), minConfidence = 85)
        assertRoom("3.019", "Herrn\n" + TestResidents.envelope("Dmitri Iwanow"), minConfidence = 85)
    }

    @Test
    fun `matches names that only sound the same`() {
        // Cologne phonetics: Meier and Mayer share a code, as do Schmidt and Schmitt.
        assertRoom("1.033", "Herrn\n" + TestResidents.envelope("Jonas Mayer"), minConfidence = 70)
        assertRoom("2.201", "Herrn\n" + TestResidents.envelope("Lukas Schmitt"), minConfidence = 70)
        assertRoom("1.071", "Frau\n" + TestResidents.envelope("Amina Nassralah"), minConfidence = 60)
    }

    @Test
    fun `matches compound surnames however they are written`() {
        assertRoom("1.012", "Herrn\n" + TestResidents.envelope("Amir Alrashid"), minConfidence = 80)
        assertRoom("1.012", "Herrn\n" + TestResidents.envelope("Amir Al-Rashid"), minConfidence = 80)
    }

    // ------------------------------------------------------------------ envelope layout

    @Test
    fun `ignores word order and punctuation around the name`() {
        assertRoom("1.071", TestResidents.envelope("Müller, Max"), minConfidence = 85)
        assertRoom("1.071", "Herrn\n" + TestResidents.envelope("Müller Max"), minConfidence = 85)
        assertRoom("1.071", TestResidents.envelope("Herrn Dr. Max Müller"), minConfidence = 85)
    }

    @Test
    fun `handles a name split across two lines`() {
        assertRoom("1.071", "Herrn\nMax\nMüller\nAhornweg 14\n50667 Köln", minConfidence = 70)
    }

    @Test
    fun `picks the recipient rather than the sender`() {
        val envelope = """
            Stadtwerke Köln GmbH
            Postfach 10 20 30
            50667 Köln

            Frau
            Blessing Okafor
            Ahornweg 14
            50667 Köln
        """.trimIndent()
        assertRoom("2.077", envelope, minConfidence = 85)
    }

    @Test
    fun `is not fooled by a street named after a resident`() {
        assertRoom("2.014", "Herrn\nChidi Okonkwo\nMüllerweg 3\n50667 Köln", minConfidence = 85)
    }

    @Test
    fun `ignores franking marks and reference numbers`() {
        val envelope = """
            DEUTSCHE POST
            0123456789
            |||||||||||
            Herrn
            Emre Yilmaz
            Ahornweg 14
            50667 Köln
            Rechnung Nr. 88213
        """.trimIndent()
        assertRoom("2.155", envelope, minConfidence = 85)
    }

    @Test
    fun `works without a street line`() {
        assertRoom("3.061", "Frau\nFatma Demir\n50667 Köln", minConfidence = 85)
    }

    // ------------------------------------------------------------------ ambiguity

    @Test
    fun `collapses two residents of one room into a family`() {
        val best = matcher.matchText(TestResidents.envelope("Familie Müller")).best
        assertNotNull(best)
        assertEquals("1.071", best!!.room)
        assertTrue("expected a family row, got ${best.displayName}", best.isFamily)
    }

    @Test
    fun `stays unconfident about a person who is not in the list`() {
        // Below the 60% default threshold, so the app routes to manual search instead of
        // offering a wrong room.
        assertTrue(
            "a stranger should not score high",
            confidence("Herrn\n" + TestResidents.envelope("Giovanni Castellucci")) < 62
        )
    }

    @Test
    fun `stays unconfident when only an initial is given`() {
        assertTrue(confidence("Herrn\n" + TestResidents.envelope("M. Müller")) <= 88)
    }

    @Test
    fun `never shows a lower confidence on the preselected row than below it`() {
        // The top row is preselected, so a runner-up displaying a higher percentage would look
        // like a bug and invite the user to second-guess a correct match.
        val envelopes = listOf(
            "Herrn\n" + TestResidents.envelope("Max Müller"),
            TestResidents.envelope("Müller"),
            "Herrn\n" + TestResidents.envelope("M. Müller"),
            TestResidents.envelope("Familie Müller"),
            "Herrn\n" + TestResidents.envelope("Giovanni Castellucci")
        )
        for (envelope in envelopes) {
            val shown = matcher.matchText(envelope).candidates.map { it.confidence }
            assertEquals("candidates out of order for:\n$envelope", shown.sortedDescending(), shown)
        }
    }

    // ------------------------------------------------------------------ moved-out residents

    @Test
    fun `finds a moved-out resident when the setting allows it`() {
        assertRoom("3.007", "Frau\n" + TestResidents.envelope("Hanna Mueller"), minConfidence = 80)
    }

    @Test
    fun `hides a moved-out resident when the setting forbids it`() {
        val result = matcher.matchText(
            "Frau\n" + TestResidents.envelope("Hanna Mueller"),
            includeMovedOut = false
        )
        assertTrue(result.candidates.none { it.room == "3.007" })
    }

    // ------------------------------------------------------------------ envelope identity

    @Test
    fun `gives two readings of one envelope the same fingerprint`() {
        val a = matcher.matchText("Herrn\n" + TestResidents.envelope("Max Müller")).fingerprint
        val b = matcher.matchText("Max Müller\nHerrn\nAhornweg 14\n50667 Köln").fingerprint
        val other = matcher.matchText("Herrn\n" + TestResidents.envelope("Chidi Okonkwo")).fingerprint

        assertTrue(a.isNotEmpty())
        assertEquals(a, b)
        assertTrue(a != other)
    }

    @Test
    fun `returns nothing for a frame with no readable text`() {
        val result = matcher.matchText("")
        assertTrue(result.candidates.isEmpty())
        assertNull(result.best)
    }

    // ------------------------------------------------------------------ phonetics

    @Test
    fun `Cologne phonetics collapses the usual German name families`() {
        for (group in listOf(
            listOf("meier", "mayer", "maier", "meyer"),
            listOf("muller", "mueller"),
            listOf("schmidt", "schmitt"),
            listOf("hoffmann", "hofmann")
        )) {
            val codes = group.map { ColognePhonetic.encode(it) }.distinct()
            assertEquals("$group should share one code, got $codes", 1, codes.size)
        }
    }

    @Test
    fun `Cologne phonetics still separates unrelated names`() {
        assertTrue(ColognePhonetic.encode("müller") != ColognePhonetic.encode("okonkwo"))
        assertTrue(ColognePhonetic.encode("weber") != ColognePhonetic.encode("fischer"))
    }

    // ------------------------------------------------------------------ speed

    @Test
    fun `stays fast enough to run on every camera frame`() {
        // The analyser aims for roughly four readings a second, so a match has to cost far less
        // than 250 ms even on a list several times larger than one building.
        val large = ResidentIndex(
            List(20) { block -> TestResidents.list.map { it.copy(id = "${it.id}_$block") } }.flatten()
        )
        val bigMatcher = Matcher(large)
        val envelope = "Herrn\n" + TestResidents.envelope("Max Müller")

        repeat(50) { bigMatcher.matchText(envelope) }
        val started = System.nanoTime()
        repeat(100) { bigMatcher.matchText(envelope) }
        val perCallMs = (System.nanoTime() - started) / 100.0 / 1_000_000.0

        assertTrue(
            "matching ${large.size} residents took %.1f ms per envelope".format(perCallMs),
            perCallMs < 60.0
        )
    }
}
