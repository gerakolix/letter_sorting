package de.briefsortierung.app.match

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * String similarity tuned for OCR'd names rather than for generic typos.
 *
 * Three ingredients, combined by [tokenSimilarity]:
 *
 *  1. Jaro-Winkler — forgiving about transposed and shuffled characters, and it rewards a
 *     shared prefix, which is what a half-read surname usually gives us.
 *  2. A weighted Damerau-Levenshtein where *visually* confusable substitutions are cheap.
 *     A camera that turns "Müller" into "MuIIer" or "Nasrallah" into "Nasra11ah" should not
 *     be punished as if it had invented new letters. It also models the classic two-into-one
 *     misreads ("rn"→"m", "cl"→"d", "vv"→"w") that plain edit distance charges double for.
 *  3. Cologne phonetics agreement (see [ColognePhonetic]) as a floor, which catches the
 *     Meier/Mayer/Maier family that neither of the first two handles well.
 *
 * All functions expect input already folded by [Normalizer] (lowercase, ASCII-ish).
 */
object Similarity {

    private const val CONFUSION_COST = 0.32
    private const val TRANSPOSE_COST = 0.70
    private const val MERGE_COST = 0.50

    /** Character pairs a camera routinely mixes up, in either direction. */
    private val CONFUSABLE: Set<Int> = buildSet {
        val pairs = listOf(
            // digit/letter shape collisions
            "o0", "l1", "i1", "s5", "b8", "b6", "g9", "z2", "g6", "q9",
            // letter/letter shape collisions
            "il", "ij", "uv", "nm", "ce", "ao", "tf", "hb", "kx", "yv", "gq", "ei"
        )
        for (p in pairs) {
            add(key(p[0], p[1]))
            add(key(p[1], p[0]))
        }
    }

    /** Two source characters that OCR commonly fuses into the single character on the right. */
    private val MERGES: Map<String, Char> = mapOf(
        "rn" to 'm',
        "cl" to 'd',
        "vv" to 'w',
        "ri" to 'n',
        "ln" to 'h'
    )

    private fun key(a: Char, b: Char): Int = (a.code shl 16) or b.code

    private fun substitutionCost(a: Char, b: Char): Double = when {
        a == b -> 0.0
        key(a, b) in CONFUSABLE -> CONFUSION_COST
        else -> 1.0
    }

    /**
     * Weighted Damerau-Levenshtein distance with OCR-aware substitutions and 2:1 merges.
     * Returns a cost, not a similarity — see [ocrSimilarity].
     */
    fun ocrDistance(a: String, b: String): Double {
        if (a == b) return 0.0
        if (a.isEmpty()) return b.length.toDouble()
        if (b.isEmpty()) return a.length.toDouble()

        val n = a.length
        val m = b.length
        // Full matrix (names are short; the clarity is worth more than the rolling-array trick,
        // and we need row i-2 for the merge transitions anyway).
        val d = Array(n + 1) { DoubleArray(m + 1) }
        for (i in 0..n) d[i][0] = i.toDouble()
        for (j in 0..m) d[0][j] = j.toDouble()

        for (i in 1..n) {
            for (j in 1..m) {
                var best = d[i - 1][j] + 1.0                      // delete a[i-1]
                best = min(best, d[i][j - 1] + 1.0)               // insert b[j-1]
                best = min(best, d[i - 1][j - 1] + substitutionCost(a[i - 1], b[j - 1]))

                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    best = min(best, d[i - 2][j - 2] + TRANSPOSE_COST)
                }
                if (i > 1 && MERGES[a.substring(i - 2, i)] == b[j - 1]) {
                    best = min(best, d[i - 2][j - 1] + MERGE_COST)
                }
                if (j > 1 && MERGES[b.substring(j - 2, j)] == a[i - 1]) {
                    best = min(best, d[i - 1][j - 2] + MERGE_COST)
                }
                d[i][j] = best
            }
        }
        return d[n][m]
    }

    /** [ocrDistance] rescaled into a 0..1 similarity. */
    fun ocrSimilarity(a: String, b: String): Double {
        if (a.isEmpty() && b.isEmpty()) return 1.0
        val longest = max(a.length, b.length)
        if (longest == 0) return 1.0
        return (1.0 - ocrDistance(a, b) / longest).coerceIn(0.0, 1.0)
    }

    /** Standard Jaro-Winkler similarity. */
    fun jaroWinkler(a: String, b: String): Double {
        val jaro = jaro(a, b)
        if (jaro < 0.7) return jaro
        var prefix = 0
        val limit = min(4, min(a.length, b.length))
        while (prefix < limit && a[prefix] == b[prefix]) prefix++
        return jaro + prefix * 0.1 * (1 - jaro)
    }

    private fun jaro(a: String, b: String): Double {
        if (a == b) return 1.0
        if (a.isEmpty() || b.isEmpty()) return 0.0

        val window = max(a.length, b.length) / 2 - 1
        val aMatched = BooleanArray(a.length)
        val bMatched = BooleanArray(b.length)

        var matches = 0
        for (i in a.indices) {
            val from = max(0, i - window)
            val to = min(b.length - 1, i + window)
            for (j in from..to) {
                if (bMatched[j] || a[i] != b[j]) continue
                aMatched[i] = true
                bMatched[j] = true
                matches++
                break
            }
        }
        if (matches == 0) return 0.0

        var transpositions = 0
        var k = 0
        for (i in a.indices) {
            if (!aMatched[i]) continue
            while (!bMatched[k]) k++
            if (a[i] != b[k]) transpositions++
            k++
        }

        val m = matches.toDouble()
        return (m / a.length + m / b.length + (m - transpositions / 2.0) / m) / 3.0
    }

    /** Padded character bigrams, used as a cheap pre-filter before the expensive scoring. */
    fun bigrams(s: String): Set<String> {
        if (s.isEmpty()) return emptySet()
        val padded = " $s "
        val out = HashSet<String>(padded.length)
        for (i in 0 until padded.length - 1) out.add(padded.substring(i, i + 2))
        return out
    }

    /** Overlap of two bigram sets relative to the smaller one (0..1). */
    fun bigramOverlap(a: Set<String>, b: Set<String>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        var shared = 0
        val (small, large) = if (a.size <= b.size) a to b else b to a
        for (g in small) if (g in large) shared++
        return shared.toDouble() / small.size
    }

    /**
     * Similarity of two single name tokens: the best of edit-distance and Jaro-Winkler,
     * with a phonetic floor for tokens long enough for phonetics to mean anything.
     */
    fun tokenSimilarity(a: String, b: String): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        if (a == b) return 1.0

        // A large length gap is strong evidence against a match; skip the expensive part.
        if (abs(a.length - b.length) > max(a.length, b.length) * 0.6) {
            return max(jaroWinkler(a, b) * 0.8, 0.0)
        }

        var score = max(jaroWinkler(a, b), ocrSimilarity(a, b))

        if (min(a.length, b.length) >= 3) {
            val pa = ColognePhonetic.encode(a)
            val pb = ColognePhonetic.encode(b)
            if (pa.isNotEmpty() && pa == pb) {
                score = max(score, 0.88)
            } else if (pa.length >= 3 && pb.length >= 3 &&
                (pa.startsWith(pb) || pb.startsWith(pa))
            ) {
                score = max(score, 0.80)
            }
        }
        return score.coerceIn(0.0, 1.0)
    }

    /**
     * Best similarity across the fold variants of both sides. "Müller" carries the keys
     * {muller, mueller} and an OCR read of "Mueller" carries {mueller}; comparing the sets
     * rather than single strings turns that from a two-edit penalty into an exact hit.
     */
    fun keySimilarity(aKeys: List<String>, bKeys: List<String>): Double {
        var best = 0.0
        for (a in aKeys) {
            for (b in bKeys) {
                val s = tokenSimilarity(a, b)
                if (s > best) best = s
                if (best >= 1.0) return 1.0
            }
        }
        return best
    }
}
