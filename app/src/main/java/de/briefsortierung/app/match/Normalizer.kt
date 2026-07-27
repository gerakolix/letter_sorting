package de.briefsortierung.app.match

import java.util.Locale

/**
 * Text folding for name matching.
 *
 * Everything in this package is plain Kotlin/JVM with no Android imports, so it can be
 * unit-tested on a desktop JVM without an emulator.
 *
 * The central problem: the same person shows up on envelopes in many spellings.
 *
 *   Müller / Mueller / Muller / MULLER / Müller,
 *   Al-Rashid / Al Rashid / Alrashid,
 *   and OCR noise on top of all of it.
 *
 * We therefore fold every name into a set of *keys* rather than a single canonical string.
 * "Müller" produces {"muller", "mueller"}; an envelope reading "Mueller" produces
 * {"mueller"}; the sets intersect, so the pair scores a perfect 1.0 instead of paying an
 * edit-distance penalty. Folding is applied identically to both sides, so it can never
 * make a true match look worse than a false one.
 *
 * [fold] also records, for every character of the folded output, which character of the
 * original string it came from. That index map is what lets the search screen highlight
 * "Müll" inside "Müller" even though the user typed "muell".
 */
class Folded(val text: String, val source: String, private val sourceIndex: IntArray) {

    /** Index in the original string that produced the folded character at [foldedIndex]. */
    fun originalIndex(foldedIndex: Int): Int =
        if (foldedIndex in sourceIndex.indices) sourceIndex[foldedIndex] else -1

    /**
     * Maps a range of the folded string back onto the original string, so callers can
     * highlight the matched part of a name as the user actually wrote it.
     */
    fun originalRange(startInclusive: Int, endExclusive: Int): IntRange? {
        if (startInclusive >= endExclusive) return null
        if (startInclusive !in sourceIndex.indices) return null
        val last = (endExclusive - 1).coerceAtMost(sourceIndex.size - 1)
        val from = sourceIndex[startInclusive]
        val to = sourceIndex[last]
        if (from < 0 || to < from) return null
        return from..to
    }

    val length: Int get() = text.length
    override fun toString(): String = text
}

object Normalizer {

    /**
     * Characters that German (and neighbouring) orthography expands into two letters.
     * The pair is (simple, expanded): "ü" folds to "u" in one key and "ue" in the other,
     * so both transliteration conventions are covered.
     */
    private val EXPANDING: Map<Char, Pair<String, String>> = mapOf(
        'ä' to ("a" to "ae"),
        'ö' to ("o" to "oe"),
        'ü' to ("u" to "ue"),
        'ß' to ("ss" to "ss"),
        'æ' to ("a" to "ae"),
        'œ' to ("o" to "oe"),
        'ø' to ("o" to "oe"),
        'å' to ("a" to "aa"),
        'þ' to ("t" to "th"),
        'ð' to ("d" to "dh"),
        'đ' to ("d" to "d"),
        'ł' to ("l" to "l"),
        'ı' to ("i" to "i")
    )

    /**
     * Folds [input] to lowercase ASCII letters and digits, with punctuation turned into
     * single spaces (so "Anna-Maria" splits into two tokens rather than fusing).
     *
     * @param germanExpansion when true, umlauts expand (ü→ue); when false they collapse (ü→u).
     */
    fun fold(input: String, germanExpansion: Boolean): Folded {
        val out = StringBuilder(input.length + 4)
        val map = ArrayList<Int>(input.length + 4)
        var pendingSpace = false

        for (i in input.indices) {
            val raw = input[i]
            val lower = raw.lowercaseChar()

            val expansion = EXPANDING[lower]
            val piece: String = when {
                expansion != null -> if (germanExpansion) expansion.second else expansion.first
                lower.isLetterOrDigit() -> stripDiacritics(lower)
                else -> ""
            }

            if (piece.isEmpty()) {
                // Any non-alphanumeric run collapses into a single separator.
                if (out.isNotEmpty()) pendingSpace = true
                continue
            }

            if (pendingSpace) {
                out.append(' ')
                map.add(i)
                pendingSpace = false
            }
            for (c in piece) {
                out.append(c)
                map.add(i)
            }
        }

        // Trailing separators are dropped rather than emitted.
        return Folded(out.toString(), input, map.toIntArray())
    }

    /** Strips combining marks from an already-lowercased character (é→e, ç→c, ñ→n, …). */
    private fun stripDiacritics(c: Char): String {
        if (c.code < 128) return c.toString()
        val decomposed = java.text.Normalizer.normalize(c.toString(), java.text.Normalizer.Form.NFD)
        val sb = StringBuilder(2)
        for (ch in decomposed) {
            val type = Character.getType(ch)
            val combining = type == Character.NON_SPACING_MARK.toInt() ||
                type == Character.COMBINING_SPACING_MARK.toInt() ||
                type == Character.ENCLOSING_MARK.toInt()
            if (!combining && (ch.isLetterOrDigit())) sb.append(ch)
        }
        // Characters with no ASCII equivalent (e.g. Cyrillic, Arabic) survive as themselves;
        // they simply will not match Latin input, which is the honest outcome.
        return if (sb.isEmpty()) "" else sb.toString().lowercase(Locale.ROOT)
    }

    /** The one-or-two distinct fold variants of [input], de-duplicated. */
    fun keys(input: String): List<String> {
        val simple = fold(input, germanExpansion = false).text
        val german = fold(input, germanExpansion = true).text
        return if (simple == german) listOf(simple) else listOf(simple, german)
    }

    /** Both fold variants of [input] as [Folded] objects, so highlights map back to the original. */
    fun foldBoth(input: String): List<Folded> {
        val simple = fold(input, germanExpansion = false)
        val german = fold(input, germanExpansion = true)
        return if (simple.text == german.text) listOf(simple) else listOf(simple, german)
    }

    /** Splits [input] into folded whitespace-separated tokens (simple fold). */
    fun tokens(input: String, germanExpansion: Boolean = false): List<String> =
        fold(input, germanExpansion).text.split(' ').filter { it.isNotBlank() }

    /** Key variants for a single token, de-duplicated. */
    fun tokenKeys(token: String): List<String> = keys(token).filter { it.isNotBlank() }.distinct()
}
