package de.briefsortierung.app.match

import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The stabiliser decides when to buzz. Two failure modes matter more than anything else here:
 * firing on a half-read frame, and firing a second time on a letter the user has already dealt
 * with while it is still in front of the lens.
 */
class MatchStabilizerTest {

    private val matcher = Matcher(TestResidents.index)

    private val mueller = matcher.matchText("Herrn\n" + TestResidents.envelope("Max Müller"))
    private val muellerPartial = matcher.matchText("Herrn\nMax Müller\nAhornweg 14")
    private val okonkwo = matcher.matchText("Herrn\n" + TestResidents.envelope("Chidi Okonkwo"))
    private val stranger = matcher.matchText("Herrn\n" + TestResidents.envelope("Giovanni Castellucci"))
    private val blank = matcher.matchText("")

    @Test
    fun `a single frame is not enough`() {
        val stabilizer = MatchStabilizer()
        assertNull(stabilizer.offer(mueller, 60, 1_000))
    }

    @Test
    fun `two agreeing frames fire once`() {
        val stabilizer = MatchStabilizer()
        stabilizer.offer(mueller, 60, 1_000)
        assertTrue(stabilizer.offer(mueller, 60, 1_200) is ScanEvent.Matched)
        assertNull("must not fire twice for the same letter", stabilizer.offer(mueller, 60, 1_400))
    }

    @Test
    fun `a slightly different reading counts as the same letter`() {
        val stabilizer = MatchStabilizer()
        stabilizer.offer(mueller, 60, 1_000)
        stabilizer.offer(mueller, 60, 1_200)
        assertNull(stabilizer.offer(muellerPartial, 60, 1_400))
    }

    @Test
    fun `a handled letter stays quiet while it is still in view`() {
        val stabilizer = MatchStabilizer()
        stabilizer.offer(mueller, 60, 1_000)
        stabilizer.offer(mueller, 60, 1_200)
        stabilizer.handled(mueller.fingerprint, 1_400)

        assertNull(stabilizer.offer(mueller, 60, 1_600))
        assertNull(stabilizer.offer(mueller, 60, 1_800))
        assertNull(stabilizer.offer(mueller, 60, 2_000))
    }

    @Test
    fun `the next letter fires normally`() {
        val stabilizer = MatchStabilizer()
        stabilizer.offer(mueller, 60, 1_000)
        stabilizer.offer(mueller, 60, 1_200)
        stabilizer.handled(mueller.fingerprint, 1_400)

        stabilizer.offer(okonkwo, 60, 1_600)
        assertTrue(stabilizer.offer(okonkwo, 60, 1_800) is ScanEvent.Matched)
    }

    @Test
    fun `the same letter can be scanned again deliberately after the cooldown`() {
        val stabilizer = MatchStabilizer()
        stabilizer.offer(mueller, 60, 1_000)
        stabilizer.offer(mueller, 60, 1_200)
        stabilizer.handled(mueller.fingerprint, 1_400)

        stabilizer.offer(mueller, 60, 30_000)
        assertTrue(stabilizer.offer(mueller, 60, 30_200) is ScanEvent.Matched)
    }

    @Test
    fun `stable text with no good match reports a miss rather than silence`() {
        // Silence would look like the camera had not seen anything, and the user would keep
        // holding the envelope there. A miss tells them to reach for the search button.
        val stabilizer = MatchStabilizer()
        stabilizer.offer(stranger, 60, 100)
        assertTrue(stabilizer.offer(stranger, 60, 300) is ScanEvent.NoMatch)
    }

    @Test
    fun `a high threshold turns a weak match into a miss`() {
        val stabilizer = MatchStabilizer()
        stabilizer.offer(mueller, 95, 100)
        val event = stabilizer.offer(mueller, 95, 300)
        assertTrue(event is ScanEvent.NoMatch || event == null)
    }

    @Test
    fun `frames without text never fire`() {
        val stabilizer = MatchStabilizer()
        repeat(10) { assertNull(stabilizer.offer(blank, 60, 100L + it * 100)) }
    }

    @Test
    fun `an empty stretch does not leave stale evidence behind`() {
        val stabilizer = MatchStabilizer()
        stabilizer.offer(mueller, 60, 100)
        repeat(8) { stabilizer.offer(blank, 60, 200L + it * 100) }

        assertNull("the earlier frame must not count any more", stabilizer.offer(mueller, 60, 2_000))
        assertTrue(stabilizer.offer(mueller, 60, 2_200) is ScanEvent.Matched)
    }

    @Test
    fun `reset clears everything`() {
        val stabilizer = MatchStabilizer()
        stabilizer.offer(mueller, 60, 1_000)
        stabilizer.offer(mueller, 60, 1_200)
        stabilizer.handled(mueller.fingerprint, 1_400)
        stabilizer.reset()

        stabilizer.offer(mueller, 60, 1_600)
        assertTrue(stabilizer.offer(mueller, 60, 1_800) is ScanEvent.Matched)
    }
}
