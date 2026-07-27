package de.briefsortierung.app.match

/** One row of the manual-search result list. Highlight ranges index into the original strings. */
data class SearchHit(
    val resident: Resident,
    val lastNameHighlight: IntRange?,
    val firstNameHighlight: IntRange?,
    /** Set when the row was found through a "Schreibweisen" entry rather than the main name. */
    val matchedViaVariant: String?,
    val score: Double
)

/**
 * Manual lookup for the moments the camera cannot help: a handwritten envelope, a smudged
 * label, a name the OCR mangles every time.
 *
 * The interaction it is built around is **"first letters of the surname, space, first letters
 * of the given name"** — `mül ma` finds Müller, Max. With a few hundred residents that reaches
 * a unique person in four or five keystrokes, which beats typing a full name and beats
 * scrolling by a mile. Everything else is a fallback around that idea:
 *
 *  - order does not matter, so `ma mül` works just as well;
 *  - a single token searches surnames, given names and spelling variants at once;
 *  - digits switch to room search (`071`, `1.0`), useful for checking who a mailbox belongs to;
 *  - `mul`, `muel` and `mül` are the same query, because both spelling conventions are folded
 *     on both sides;
 *  - from four characters on, one wrong letter is tolerated, so `schnidt` still finds Schmidt.
 *
 * Ranking is deliberately layered so the forgiving behaviour never buries the obvious answer:
 * an exact prefix always outranks a fuzzy one, and among equals the person whose name the
 * query covers most completely comes first — which is why `ma` puts Max above Maxim.
 */
object QuickSearch {

    private const val TIER_EXACT_PREFIX = 3
    private const val TIER_FUZZY_PREFIX = 2
    private const val TIER_CONTAINS = 1

    /** Minimum query length before a typo is tolerated — below this, everything matches everything. */
    private const val FUZZY_MIN_LENGTH = 4

    private const val COVERAGE_WEIGHT_LAST = 2.0
    private const val COVERAGE_WEIGHT_FIRST = 4.0
    private const val EXACT_SPELLING_BONUS = 0.5

    private class Hit(
        val tier: Int,
        val range: IntRange?,
        /** How much of the name the query covers: "ma" covers Max better than Maxim. */
        val coverage: Double,
        /** True when the query matched the name letter for letter, umlauts included. */
        val exactSpelling: Boolean
    )

    private class QueryToken(val raw: String, val folds: List<String>)

    fun search(
        query: String,
        index: ResidentIndex,
        includeMovedOut: Boolean = true,
        limit: Int = 60
    ): List<SearchHit> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()

        val pool = if (includeMovedOut) index.indexed else index.indexed.filter { !it.resident.movedOut }

        if (trimmed.any { it.isDigit() }) return searchRoom(trimmed, pool, limit)

        val tokens = trimmed.split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .map { raw -> QueryToken(raw, Normalizer.keys(raw).filter { it.isNotBlank() }) }
            .filter { it.folds.isNotEmpty() }
        if (tokens.isEmpty()) return emptyList()

        val results = ArrayList<SearchHit>()
        for (person in pool) {
            val hit = if (tokens.size == 1) {
                matchSingleToken(person, tokens[0])
            } else {
                matchTwoTokens(person, tokens[0], tokens[1])
            }
            if (hit != null) results.add(hit)
        }

        return results
            .sortedWith(
                compareByDescending<SearchHit> { it.score }
                    .thenBy { it.resident.movedOut }
                    .thenBy { it.resident.lastName.lowercase() }
                    .thenBy { it.resident.firstName.lowercase() }
            )
            .take(limit)
    }

    /** `mül` — surname first, then given name, then spelling variants. */
    private fun matchSingleToken(person: IndexedResident, token: QueryToken): SearchHit? {
        val last = prefixHit(person.lastFolds, token)
        val first = prefixHit(person.firstFolds, token)
        val variant = person.variantFolds
            .mapNotNull { (original, folds) -> prefixHit(folds, token)?.let { original to it } }
            .maxByOrNull { it.second.tier }

        val fromLast = last?.let { score(it, COVERAGE_WEIGHT_LAST) + 3.0 } ?: -1.0
        val fromFirst = first?.let { score(it, COVERAGE_WEIGHT_LAST) + 2.0 } ?: -1.0
        // A hit that only exists in the variants column is real but weaker than the main name.
        val fromVariant = variant?.let { score(it.second, COVERAGE_WEIGHT_LAST) + 1.0 - 10.0 } ?: -1.0

        val best = maxOf(fromLast, fromFirst, fromVariant)
        if (best < 0) return null

        return SearchHit(
            resident = person.resident,
            lastNameHighlight = if (best == fromLast) last?.range else null,
            firstNameHighlight = if (best == fromFirst) first?.range else null,
            matchedViaVariant = if (best == fromVariant) variant?.first else null,
            score = best
        )
    }

    /** `mül ma` — surname prefix then given-name prefix, tried in both orders. */
    private fun matchTwoTokens(person: IndexedResident, a: QueryToken, b: QueryToken): SearchHit? {
        val forward = pairHit(person, surname = a, given = b)
        val reversed = pairHit(person, surname = b, given = a)
        return listOfNotNull(forward, reversed).maxByOrNull { it.score }
    }

    private fun pairHit(person: IndexedResident, surname: QueryToken, given: QueryToken): SearchHit? {
        var viaVariant: String? = null
        var lastHit = prefixHit(person.lastFolds, surname)
        if (lastHit == null) {
            val v = person.variantFolds
                .mapNotNull { (original, folds) -> prefixHit(folds, surname)?.let { original to it } }
                .maxByOrNull { it.second.tier }
            if (v != null) {
                viaVariant = v.first
                lastHit = Hit(v.second.tier - 1, null, v.second.coverage, false)
            }
        }
        if (lastHit == null || lastHit.tier <= 0) return null

        val firstHit = prefixHit(person.firstFolds, given) ?: return null

        return SearchHit(
            resident = person.resident,
            lastNameHighlight = lastHit.range,
            firstNameHighlight = firstHit.range,
            matchedViaVariant = viaVariant,
            score = score(lastHit, COVERAGE_WEIGHT_LAST) + score(firstHit, COVERAGE_WEIGHT_FIRST) + 5.0
        )
    }

    private fun score(hit: Hit, coverageWeight: Double): Double =
        hit.tier * 10.0 +
            hit.coverage * coverageWeight +
            if (hit.exactSpelling) EXACT_SPELLING_BONUS else 0.0

    /**
     * Matches a query token against the start of a name, or the start of any word inside it
     * (so `rashid` finds "Al Rashid"), across both fold variants of both sides. Falls back to
     * a one-character-tolerant prefix and finally to a plain substring.
     */
    private fun prefixHit(targets: List<Folded>, token: QueryToken): Hit? {
        var best: Hit? = null

        fun offer(candidate: Hit) {
            val current = best
            if (current == null ||
                candidate.tier > current.tier ||
                (candidate.tier == current.tier && candidate.exactSpelling && !current.exactSpelling) ||
                (candidate.tier == current.tier && candidate.exactSpelling == current.exactSpelling &&
                    candidate.coverage > current.coverage)
            ) {
                best = candidate
            }
        }

        for (target in targets) {
            val text = target.text
            if (text.isEmpty()) continue
            val starts = wordStarts(text)

            for (q in token.folds) {
                if (q.isEmpty()) continue

                for (start in starts) {
                    if (!text.startsWith(q, start)) continue
                    val range = target.originalRange(start, start + q.length)
                    offer(
                        Hit(
                            tier = TIER_EXACT_PREFIX,
                            range = range,
                            coverage = q.length.toDouble() / (text.length - start).coerceAtLeast(1),
                            exactSpelling = isExactSpelling(target, range, token.raw)
                        )
                    )
                }

                // One wrong character, but only for queries long enough that a single edit does
                // not turn the search into "show me everyone".
                if (q.length >= FUZZY_MIN_LENGTH) {
                    for (start in starts) {
                        if (text[start] != q[0]) continue
                        for (width in intArrayOf(q.length, q.length - 1, q.length + 1)) {
                            if (width <= 0 || start + width > text.length) continue
                            val window = text.substring(start, start + width)
                            if (Similarity.ocrDistance(window, q) <= 1.0) {
                                offer(
                                    Hit(
                                        tier = TIER_FUZZY_PREFIX,
                                        range = target.originalRange(start, start + width),
                                        coverage = width.toDouble() / (text.length - start).coerceAtLeast(1),
                                        exactSpelling = false
                                    )
                                )
                            }
                        }
                    }
                }

                val idx = text.indexOf(q)
                if (idx >= 0) {
                    offer(
                        Hit(
                            tier = TIER_CONTAINS,
                            range = target.originalRange(idx, idx + q.length),
                            coverage = q.length.toDouble() / text.length,
                            exactSpelling = false
                        )
                    )
                }
            }
        }
        return best
    }

    /** True when the matched span reads exactly as typed, umlauts and all. */
    private fun isExactSpelling(target: Folded, range: IntRange?, raw: String): Boolean {
        if (range == null) return false
        val length = range.last - range.first + 1
        if (length != raw.length) return false
        return target.source.regionMatches(range.first, raw, 0, raw.length, ignoreCase = true)
    }

    private fun wordStarts(text: String): List<Int> {
        val starts = ArrayList<Int>(3)
        starts.add(0)
        for (i in 1 until text.length) {
            if (text[i - 1] == ' ' && text[i] != ' ') starts.add(i)
        }
        return starts
    }

    /** Digits in the query mean "who lives in this room?" rather than "who is this?". */
    private fun searchRoom(query: String, pool: List<IndexedResident>, limit: Int): List<SearchHit> {
        val q = query.lowercase().replace(" ", "")
        return pool
            .mapNotNull { person ->
                val room = person.roomFolded
                val score = when {
                    room == q -> 40.0
                    room.startsWith(q) -> 30.0
                    room.substringAfter('.', room).startsWith(q) -> 25.0
                    room.contains(q) -> 10.0
                    else -> 0.0
                }
                if (score == 0.0) null else SearchHit(person.resident, null, null, null, score)
            }
            .sortedWith(
                compareByDescending<SearchHit> { it.score }
                    .thenBy { it.resident.room }
                    .thenBy { it.resident.lastName.lowercase() }
            )
            .take(limit)
    }
}
