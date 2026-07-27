package de.briefsortierung.app.match

import kotlin.math.max
import kotlin.math.roundToInt

/** One row in the candidate sheet: a person (or a family sharing a room) plus a confidence. */
data class MatchCandidate(
    val residentIds: List<String>,
    val displayName: String,
    val room: String,
    val confidence: Int,
    val score: Double,
    val movedOut: Boolean,
    val isFamily: Boolean
)

data class MatchResult(
    val candidates: List<MatchCandidate>,
    /** The line the winning candidate was matched against — shown when nothing matches. */
    val usedLine: String?,
    val rawText: String,
    /**
     * Stable identifier for "the envelope currently in front of the camera", derived from the
     * name lines only. Used to avoid firing twice on the same letter while it is still in view.
     */
    val fingerprint: String,
    /** Whether the frame actually looks like an addressed envelope. See [ParsedAddress]. */
    val hasStructure: Boolean = false
) {
    val best: MatchCandidate? get() = candidates.firstOrNull()
}

data class MatchConfig(
    /** The surname carries most of the discriminating power; the given name confirms it. */
    val lastNameWeight: Double = 0.62,
    val firstNameWeight: Double = 0.38,
    /** Applied when the envelope shows no usable given name — a surname alone is weaker evidence. */
    val missingFirstNamePenalty: Double = 0.84,
    val prefilterKeep: Int = 60,
    val prefilterMinOverlap: Double = 0.22,
    /**
     * How many rows the sheet can show. Three are visible at a glance; the rest are revealed
     * when the user swipes the sheet up, which is why this is larger than the old three.
     */
    val maxCandidates: Int = 8
)

/**
 * Turns an OCR'd envelope into a ranked list of residents.
 *
 * The pipeline, in order:
 *
 *  1. [AddressParser] decides which lines could be a name at all, and how likely each is.
 *  2. A cheap bigram pre-filter narrows a few hundred residents down to a few dozen, so the
 *     expensive scoring only runs where it can matter. This is what keeps the loop fast
 *     enough to run on every camera frame instead of on a shutter press.
 *  3. Each surviving resident is scored token-by-token against each candidate line, in a way
 *     that does not care about word order — "Müller Max", "Max Müller" and "Müller, Max"
 *     all score identically, because the assignment of query tokens to name parts is chosen
 *     greedily by similarity rather than by position.
 *  4. Results are collapsed (two residents of the same room matched only on a shared surname
 *     become one "Familie" row) and the confidence is damped when the runner-up is close, so
 *     an ambiguous read looks ambiguous on screen instead of falsely certain.
 */
class Matcher(
    private val index: ResidentIndex,
    private val config: MatchConfig = MatchConfig()
) {

    private class QueryToken(val text: String, val keys: List<String>, val isInitial: Boolean)

    private class FormScore(val score: Double, val hasFirstEvidence: Boolean)

    private class Scored(
        val indexed: IndexedResident,
        var score: Double,
        var hasFirstEvidence: Boolean,
        var line: String
    )

    /** Per-call memo: the same token pair comes up repeatedly across residents. */
    private val memo = HashMap<String, Double>(512)

    fun match(lines: List<OcrLine>, includeMovedOut: Boolean = true): MatchResult {
        memo.clear()
        val rawText = lines.joinToString("\n") { it.text }
        val parsed = AddressParser.parse(lines)
        val nameLines = parsed.nameLines
        val hasStructure = parsed.hasStructure
        if (nameLines.isEmpty()) {
            return MatchResult(emptyList(), null, rawText, "", hasStructure)
        }

        val fingerprint = fingerprintOf(nameLines)
        val pool = if (includeMovedOut) index.indexed else index.indexed.filter { !it.resident.movedOut }
        if (pool.isEmpty()) return MatchResult(emptyList(), nameLines.first().text, rawText, fingerprint, hasStructure)

        val bestByResident = HashMap<String, Scored>(pool.size)

        for (nameLine in nameLines) {
            val tokens = queryTokens(nameLine.text)
            if (tokens.isEmpty()) continue
            val queryJoined = joinedKeys(tokens)
            val queryBigrams = Similarity.bigrams(queryJoined.first())

            for (candidate in prefilter(pool, queryBigrams)) {
                var bestForm: FormScore? = null
                for (form in candidate.forms) {
                    val s = scoreForm(tokens, queryJoined, form, nameLine.familyHint)
                    val current = bestForm
                    if (current == null || s.score > current.score) bestForm = s
                }
                val formScore = bestForm ?: continue

                // A line the parser considers unlikely (e.g. high on the envelope, probably the
                // sender) is nudged down, but can still win outright on a strong match.
                val adjusted = formScore.score - (1.0 - nameLine.weight) * 0.07
                val existing = bestByResident[candidate.resident.id]
                if (existing == null) {
                    bestByResident[candidate.resident.id] =
                        Scored(candidate, adjusted, formScore.hasFirstEvidence, nameLine.text)
                } else if (adjusted > existing.score) {
                    existing.score = adjusted
                    existing.hasFirstEvidence = formScore.hasFirstEvidence
                    existing.line = nameLine.text
                }
            }
        }

        val ranked = bestByResident.values.sortedByDescending { it.score }
        if (ranked.isEmpty()) {
            return MatchResult(emptyList(), nameLines.first().text, rawText, fingerprint, hasStructure)
        }

        val candidates = buildCandidates(ranked)
        return MatchResult(candidates, ranked.first().line, rawText, fingerprint, hasStructure)
    }

    /** Convenience entry point for plain text (tests, manual paste, single-line input). */
    fun matchText(text: String, includeMovedOut: Boolean = true): MatchResult =
        match(text.split('\n').map { OcrLine(it) }, includeMovedOut)

    // ---------------------------------------------------------------- scoring

    private fun scoreForm(
        query: List<QueryToken>,
        queryJoined: List<String>,
        form: NameForm,
        familyHint: Boolean
    ): FormScore {
        val used = BooleanArray(query.size)

        // Surname first: it is the discriminating part, so it gets first pick of the tokens.
        var lastSum = 0.0
        var lastBest = 0.0
        for (target in form.last) {
            var bestIdx = -1
            var best = 0.0
            for (i in query.indices) {
                if (used[i]) continue
                val s = similarity(target, query[i])
                if (s > best) {
                    best = s
                    bestIdx = i
                }
            }
            if (bestIdx >= 0 && best >= 0.45) used[bestIdx] = true
            lastSum += best
            lastBest = max(lastBest, best)
        }
        var lastScore = if (form.last.isEmpty()) 0.0 else lastSum / form.last.size
        // A compound surname written as one word ("Alrashid" for "Al Rashid") loses on the
        // token-wise average, so compare the joined form as well.
        if (form.last.size > 1) lastScore = max(lastScore, lastBest * 0.85)
        for (i in query.indices) {
            val joined = Similarity.keySimilarity(form.lastJoinedKeys, query[i].keys)
            if (joined > lastScore) {
                lastScore = joined
                used[i] = true
            }
        }

        // Given name: envelopes often carry only one of several given names, so take the best
        // rather than the average.
        var firstScore = 0.0
        var firstIdx = -1
        for (target in form.first) {
            for (i in query.indices) {
                if (used[i]) continue
                val s = similarity(target, query[i])
                if (s > firstScore) {
                    firstScore = s
                    firstIdx = i
                }
            }
        }
        val hasFirstEvidence = form.first.isNotEmpty() && firstScore >= 0.55
        if (hasFirstEvidence && firstIdx >= 0) used[firstIdx] = true

        var score = if (hasFirstEvidence) {
            config.lastNameWeight * lastScore + config.firstNameWeight * firstScore
        } else {
            // "Familie Müller" legitimately has no given name, so do not penalise it as hard.
            val penalty = if (familyHint) 0.94 else config.missingFirstNamePenalty
            lastScore * penalty
        }

        // Whole-name comparison as a safety net for readings the token logic mangles.
        val flat = Similarity.keySimilarity(form.allJoinedKeys, queryJoined)
        score = max(score, flat * 0.95)

        // Leftover words that belong to no part of the name are weak evidence against.
        var leftovers = 0
        for (i in query.indices) {
            if (!used[i] && !query[i].isInitial && (query[i].keys.firstOrNull()?.length ?: 0) >= 4) leftovers++
        }
        score -= minOf(leftovers, 3) * 0.02

        return FormScore(score.coerceIn(0.0, 1.0), hasFirstEvidence)
    }

    private fun similarity(target: TokenKeys, query: QueryToken): Double {
        if (query.isInitial) {
            val initial = query.keys.firstOrNull()?.firstOrNull() ?: return 0.0
            // "M. Müller" — an initial confirms a given name, but only partially.
            return if (target.keys.any { it.isNotEmpty() && it[0] == initial }) 0.75 else 0.0
        }
        val a = target.keys.firstOrNull() ?: return 0.0
        val b = query.keys.firstOrNull() ?: return 0.0
        // Identical spelling, umlauts and all, is stronger evidence than a match that only
        // survives folding. Reserving 1.0 for it means "Max Müller" edges out "Maxim Muller"
        // on an envelope that actually carries the umlaut.
        if (target.original.equals(query.text, ignoreCase = true)) return 1.0
        val key = if (a < b) "$a\u0001$b" else "$b\u0001$a"
        memo[key]?.let { return it }
        val value = Similarity.keySimilarity(target.keys, query.keys).coerceAtMost(0.99)
        memo[key] = value
        return value
    }

    // ---------------------------------------------------------------- shaping the result

    private fun buildCandidates(ranked: List<Scored>): List<MatchCandidate> {
        val top = ranked.take(24)
        val out = ArrayList<MatchCandidate>(config.maxCandidates)
        val consumed = HashSet<String>()

        for (scored in top) {
            if (out.size >= config.maxCandidates) break
            if (scored.resident.id in consumed) continue

            // Two residents of the same room matched only on a shared surname are one delivery,
            // not two choices — the letter goes to that room either way.
            val family = top.filter {
                it.resident.id !in consumed &&
                    it.indexed.resident.room == scored.indexed.resident.room &&
                    !it.hasFirstEvidence && !scored.hasFirstEvidence &&
                    sameSurname(it, scored) &&
                    kotlin.math.abs(it.score - scored.score) <= 0.03
            }

            val group = if (family.size > 1) family else listOf(scored)
            group.forEach { consumed.add(it.resident.id) }

            val isFamily = group.size > 1
            out.add(
                MatchCandidate(
                    residentIds = group.map { it.resident.id },
                    displayName = if (isFamily) {
                        "Familie ${scored.indexed.resident.lastName}"
                    } else {
                        scored.indexed.resident.displayName
                    },
                    room = scored.indexed.resident.room,
                    confidence = 0, // filled in below, once the margin is known
                    score = scored.score,
                    movedOut = group.all { it.indexed.resident.movedOut },
                    isFamily = isFamily
                )
            )
        }

        return calibrate(out)
    }

    private val Scored.resident get() = indexed.resident

    private fun sameSurname(a: Scored, b: Scored): Boolean =
        Similarity.keySimilarity(
            Normalizer.tokenKeys(a.indexed.resident.lastName),
            Normalizer.tokenKeys(b.indexed.resident.lastName)
        ) > 0.92

    /**
     * Turns raw scores into the percentages shown on screen.
     *
     * Two adjustments matter more than the exact curve. First, nothing is ever shown as 100% —
     * an OCR match is evidence, not proof, and a number that says "certain" discourages the
     * half-second glance at the name that catches the rare wrong hit. Second, when the
     * runner-up is nearly as good, the leader's confidence is pulled down: the honest signal
     * in that situation is "check the alternatives", and a bare 94% would not convey it.
     */
    private fun calibrate(candidates: List<MatchCandidate>): List<MatchCandidate> {
        if (candidates.isEmpty()) return candidates
        val margin = if (candidates.size > 1) candidates[0].score - candidates[1].score else 1.0
        // Damp the whole list, not just the leader: if the read is ambiguous, every number in
        // it is less trustworthy. Damping only the top row would also let the runner-up display
        // a higher percentage than the preselected row, which reads as a bug.
        val damping = if (margin < 0.06) 0.9 else 1.0
        return candidates.map { c ->
            val pct = (c.score * 99 * damping).roundToInt()
            c.copy(confidence = pct.coerceIn(0, 99))
        }
    }

    // ---------------------------------------------------------------- helpers

    private fun prefilter(pool: List<IndexedResident>, queryBigrams: Set<String>): List<IndexedResident> {
        if (pool.size <= config.prefilterKeep) return pool
        val scored = pool
            .map { it to Similarity.bigramOverlap(queryBigrams, it.bigrams) }
            .sortedByDescending { it.second }
        val strong = scored.filter { it.second >= config.prefilterMinOverlap }
        // Keep everything that clears the bar, but never fewer than a sensible floor: a badly
        // mangled read can have low overlap with the very row it belongs to.
        val keep = maxOf(strong.size, minOf(config.prefilterKeep, scored.size))
        return scored.take(keep).map { it.first }
    }

    private fun queryTokens(line: String): List<QueryToken> =
        line.split(Regex("[\\s,.;/\\-]+"))
            .map { it.trim('\'', '’', '`', '"') }
            .filter { it.isNotBlank() }
            .mapNotNull { token ->
                val keys = Normalizer.tokenKeys(token).filter { it.isNotBlank() }
                if (keys.isEmpty()) return@mapNotNull null
                QueryToken(token, keys, keys.first().length == 1)
            }
            .take(6)

    private fun joinedKeys(tokens: List<QueryToken>): List<String> {
        if (tokens.isEmpty()) return listOf("")
        val simple = tokens.joinToString("") { it.keys.first() }
        val german = tokens.joinToString("") { it.keys.last() }
        return if (simple == german) listOf(simple) else listOf(simple, german)
    }

    /**
     * An order-independent digest of the name lines. Two consecutive frames of the same
     * envelope produce the same fingerprint even if the OCR line order wobbles, which is what
     * lets the scanner tell "still the same letter" from "a new letter".
     */
    private fun fingerprintOf(lines: List<NameLine>): String =
        lines.take(3)
            .flatMap { Normalizer.tokens(it.text) }
            .filter { it.length >= 3 }
            .distinct()
            .sorted()
            .joinToString("-")
}
