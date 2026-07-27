package de.briefsortierung.app.match

/** What the scanner decided to do about the frames it has seen so far. */
sealed interface ScanEvent {
    /** A candidate cleared the threshold and held still across frames — vibrate and show it. */
    data class Matched(val result: MatchResult) : ScanEvent

    /** Text was read clearly and repeatedly, but nothing in the list fits it well enough. */
    data class NoMatch(val result: MatchResult) : ScanEvent
}

/**
 * Decides *when* the camera has seen enough to interrupt the user.
 *
 * A live camera produces several readings per second, and single frames are noisy: a hand
 * moves, focus hunts, half a line is cut off. Firing on the first frame that clears the
 * threshold would mean buzzing at half-read names and occasionally committing the wrong room
 * before the envelope is even flat. So a candidate has to survive a couple of consecutive
 * frames with the same identity before it counts.
 *
 * The second job is the opposite one: *not* firing again on a letter that has already been
 * handled. The envelope stays in front of the lens for a moment after the user taps
 * "Übernehmen", and without a guard the app would immediately re-detect it and ask again.
 * Frames are therefore keyed by an envelope fingerprint, compared loosely so that OCR wobble
 * between two readings of the same letter still counts as the same letter.
 *
 * Pure Kotlin with an injected clock, so the timing rules can be tested without a camera.
 */
class MatchStabilizer(
    private val windowSize: Int = 4,
    private val requiredAgreements: Int = 2,
    private val sameEnvelopeCooldownMs: Long = 6_000,
    private val emptyFramesToReset: Int = 6,
    /** Fraction of shared name tokens above which two readings are "the same envelope". */
    private val sameEnvelopeSimilarity: Double = 0.6
) {

    private class Frame(val fingerprint: String, val candidateKey: String, val confidence: Int)

    private val recent = ArrayDeque<Frame>()
    private val accepted = ArrayList<Pair<String, Long>>()
    private var firedFingerprint: String? = null
    private var emptyFrames = 0

    fun offer(result: MatchResult, thresholdPercent: Int, nowMs: Long): ScanEvent? {
        val fingerprint = result.fingerprint
        if (fingerprint.isBlank()) {
            emptyFrames++
            if (emptyFrames >= emptyFramesToReset) {
                // The camera has been pointed at nothing for a while; forget what it saw so the
                // next letter starts from a clean slate.
                recent.clear()
                firedFingerprint = null
            }
            return null
        }
        emptyFrames = 0

        expireAccepted(nowMs)
        if (accepted.any { similar(it.first, fingerprint) }) return null
        if (firedFingerprint?.let { similar(it, fingerprint) } == true) return null

        val top = result.best
        recent.addLast(
            Frame(
                fingerprint = fingerprint,
                candidateKey = top?.residentIds?.sorted()?.joinToString(",").orEmpty(),
                confidence = top?.confidence ?: 0
            )
        )
        while (recent.size > windowSize) recent.removeFirst()
        if (recent.size < requiredAgreements) return null

        val window = recent.toList().takeLast(requiredAgreements)
        if (window.any { !similar(it.fingerprint, fingerprint) }) return null
        if (window.map { it.candidateKey }.distinct().size != 1) return null

        firedFingerprint = fingerprint
        val averageConfidence = window.map { it.confidence }.average()
        return if (top != null && averageConfidence >= thresholdPercent) {
            ScanEvent.Matched(result)
        } else {
            ScanEvent.NoMatch(result)
        }
    }

    /** Called once the user has dealt with a letter, so the scanner ignores it from now on. */
    fun handled(fingerprint: String, nowMs: Long) {
        if (fingerprint.isNotBlank()) accepted.add(fingerprint to nowMs)
        firedFingerprint = null
        recent.clear()
        expireAccepted(nowMs)
    }

    /** Called when the scan screen is opened or a new stack begins. */
    fun reset() {
        recent.clear()
        accepted.clear()
        firedFingerprint = null
        emptyFrames = 0
    }

    private fun expireAccepted(nowMs: Long) {
        accepted.removeAll { nowMs - it.second > sameEnvelopeCooldownMs }
    }

    /**
     * Two fingerprints count as the same envelope when most of their name tokens agree.
     * Exact equality would be too strict — consecutive readings of one letter routinely differ
     * by a token as focus shifts — and any-overlap would be too loose, since two residents can
     * share a surname.
     */
    private fun similar(a: String, b: String): Boolean {
        if (a == b) return true
        if (a.isBlank() || b.isBlank()) return false
        val tokensA = a.split('-').filter { it.isNotBlank() }.toSet()
        val tokensB = b.split('-').filter { it.isNotBlank() }.toSet()
        if (tokensA.isEmpty() || tokensB.isEmpty()) return false
        val shared = tokensA.count { it in tokensB }
        return shared.toDouble() / minOf(tokensA.size, tokensB.size) >= sameEnvelopeSimilarity
    }
}
