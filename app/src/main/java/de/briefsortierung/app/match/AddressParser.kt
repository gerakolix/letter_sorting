package de.briefsortierung.app.match

/**
 * A single line of text as returned by the OCR engine, with just enough geometry to tell
 * the sender block (usually small and near the top) from the recipient block (lower, larger).
 * Coordinates are in image pixels; pass zeros if geometry is unavailable and the parser will
 * fall back to purely textual heuristics.
 */
data class OcrLine(
    val text: String,
    val top: Float = 0f,
    val bottom: Float = 0f,
    val left: Float = 0f,
    val height: Float = 0f
)

/**
 * A line the parser believes could carry a person's name, with a weight expressing how
 * confident it is about that. Weight is a mild nudge on the final score, not a gate — a
 * perfect name match on an unlikely line still beats a poor match on a likely one.
 */
data class NameLine(
    val text: String,
    val weight: Double,
    val reason: String,
    /** True when the line was introduced by "Familie"/"Fam." — a missing given name is expected. */
    val familyHint: Boolean = false
)

/**
 * The result of looking at one frame: the name candidates, plus whether the frame actually
 * looks like an addressed envelope at all.
 *
 * [hasStructure] is the honest answer to "is the camera even pointed at a letter?". It is true
 * only when the frame carries at least one thing an envelope has and a random surface (a
 * keyboard, a book, a poster) does not: a postcode-and-city line, a street-and-house-number
 * line, or a leading honorific. A page of prose can happen to contain a word that matches a
 * resident's surname, and without this flag the scanner would buzz at it. See the caller in the
 * view model for how a structureless frame is held to a much higher confidence bar.
 */
data class ParsedAddress(
    val nameLines: List<NameLine>,
    val hasStructure: Boolean
)

/**
 * Pulls the plausible recipient-name lines out of a raw OCR block.
 *
 * An envelope contains far more text than the name: sender, street, postcode, country,
 * franking marks, sometimes an advertising slogan. Feeding all of it to the matcher wastes
 * time and invites false hits (a street called "Müllerweg" would happily match a resident
 * named Müller). So we first decide *which lines could be a name at all*, using the rigid
 * structure of a German address block:
 *
 *     Herrn                <- honorific, the name follows
 *     Max Müller           <- name
 *     Ahornweg 14          <- street + house number
 *     50667 Köln           <- postcode + city
 *
 * Anchoring on the postcode line and walking upwards is far more reliable than trying to
 * recognise a name directly, because postcodes have a shape that nothing else on the
 * envelope shares.
 */
object AddressParser {

    private val POSTAL = Regex("""^(?:[A-Z]{1,3}\s?-\s?)?\d{4,5}\s+\p{L}[\p{L}\s.\-/()]{1,40}$""")
    private val ONLY_DIGITS_ISH = Regex("""^[\d\s.,\-/|]+$""")
    private val HOUSE_NUMBER = Regex("""\d+\s*[a-zA-Z]?\s*$""")

    private val STREET_WORD = Regex(
        """(stra(ss|ß)e|str\.|weg|platz|allee|gasse|ring|damm|ufer|pfad|chaussee|steig|kamp|garten|park|feld|zeile|winkel|bogen|graben|markt)""",
        RegexOption.IGNORE_CASE
    )

    private val HONORIFIC = Regex(
        """^(?:an\s+)?(herrn|herr|frau|fam\.|familie|z\.?\s?hd\.?|z\.?\s?h\.?|c/o|mr\.?|mrs\.?|ms\.?|dr\.?|prof\.?|dipl\.[-\s]?\w+\.?)\s*""",
        RegexOption.IGNORE_CASE
    )
    private val FAMILY = Regex("""^(?:an\s+)?(fam\.|familie)\b""", RegexOption.IGNORE_CASE)
    private val HONORIFIC_ONLY = Regex(
        """^(?:an\s+)?(herrn|herr|frau|fam\.|familie|z\.?\s?hd\.?|an)\.?$""",
        RegexOption.IGNORE_CASE
    )

    private val COMPANY = Regex(
        """\b(gmbh|mbh|ag|kg|ohg|ug|se|inc|ltd|e\.?\s?v\.?|stadt|amt|bank|versicherung|sparkasse|krankenkasse|krankenversicherung|jobcenter|agentur|verwaltung|landkreis|landrat|finanzamt|bundesagentur|telekom|vodafone|dhl|dpd|hermes|ups|gls|deutsche\s+post|rundfunk)\b""",
        RegexOption.IGNORE_CASE
    )

    private val COUNTRY = setOf(
        "deutschland", "germany", "allemagne", "brd", "österreich", "osterreich",
        "austria", "schweiz", "switzerland", "suisse"
    )

    private val NOISE = Regex("""(@|https?://|www\.|€|\bwww\b)""", RegexOption.IGNORE_CASE)

    private const val MAX_CANDIDATES = 6

    /** Kept for callers and tests that only want the name candidates. */
    fun nameLines(rawLines: List<OcrLine>): List<NameLine> = parse(rawLines).nameLines

    fun parse(rawLines: List<OcrLine>): ParsedAddress {
        val lines = rawLines
            .map { it.copy(text = it.text.trim().replace(Regex("\\s+"), " ")) }
            .filter { it.text.length >= 2 }
        if (lines.isEmpty()) return ParsedAddress(emptyList(), hasStructure = false)

        val kinds = lines.map { classify(it.text) }

        // Does this frame look like an envelope at all? A postcode line, a street line or a
        // leading honorific are things a letter has and a keyboard or a book page does not.
        val hasStructure = kinds.any { it == Kind.POSTAL || it == Kind.STREET } ||
            lines.any { HONORIFIC.containsMatchIn(it.text) }

        // Recipients are usually printed larger than the sender and the surrounding address
        // lines. When the OCR engine reports line heights we use that as a mild signal, on top
        // of vertical position, to tell the recipient block from the sender block.
        val positiveHeights = lines.map { it.height }.filter { it > 0f }.sorted()
        val medianHeight = positiveHeights.getOrNull(positiveHeights.size / 2) ?: 0f

        // The recipient block sits lower than the sender block. When geometry is available we
        // pick the lowest postcode line; otherwise the last one in reading order.
        val postalIndices = kinds.indices.filter { kinds[it] == Kind.POSTAL }
        val anchor = postalIndices.maxByOrNull { lines[it].top.takeIf { t -> t > 0f } ?: it.toFloat() }

        val weights = DoubleArray(lines.size) { -1.0 }
        val reasons = arrayOfNulls<String>(lines.size)

        if (anchor != null) {
            // Walk upwards from the postcode: country lines are skipped, then the street,
            // then the name. Some envelopes omit the street, so the line directly above the
            // postcode is treated as a name too.
            var i = anchor - 1
            while (i >= 0 && kinds[i] == Kind.COUNTRY) i--

            var streetSeen = false
            if (i >= 0 && kinds[i] == Kind.STREET) {
                streetSeen = true
                i--
            }
            var assigned = 0
            while (i >= 0 && assigned < 3) {
                when (kinds[i]) {
                    Kind.NAME -> {
                        weights[i] = if (assigned == 0) (if (streetSeen) 1.0 else 0.95) else 0.85 - assigned * 0.1
                        reasons[i] = if (streetSeen) "über Straße/PLZ" else "über PLZ"
                        assigned++
                    }
                    Kind.HONORIFIC_ONLY -> {
                        // "Herrn" on its own line: whatever follows it is almost certainly the name.
                        val below = i + 1
                        if (below < lines.size && kinds[below] == Kind.NAME) {
                            weights[below] = 1.0
                            reasons[below] = "nach Anrede"
                        }
                        i--
                        continue
                    }
                    else -> break
                }
                i--
            }
        }

        // Everything else that could be a name gets a base weight, discounted if it looks like
        // a sender (high on the envelope) or an institution.
        val maxTop = lines.maxOf { it.top }
        val hasGeometry = maxTop > 0f
        for (idx in lines.indices) {
            if (weights[idx] >= 0) continue
            if (kinds[idx] != Kind.NAME) continue
            var w = 0.55
            var reason = "freie Zeile"
            if (hasGeometry && lines[idx].top < maxTop * 0.3f) {
                w = 0.35
                reason = "oben (vermutlich Absender)"
            }
            // Larger print is the recipient, smaller print near the top is the sender. Only a
            // nudge — a strong name match on a small line still wins.
            if (medianHeight > 0f && lines[idx].height > 0f) {
                val ratio = lines[idx].height / medianHeight
                if (ratio >= 1.25f) {
                    w = minOf(0.85, w + 0.2)
                    reason = "große Schrift (vermutlich Empfänger)"
                } else if (ratio <= 0.8f) {
                    w = maxOf(0.2, w - 0.1)
                    if (reason == "freie Zeile") reason = "kleine Schrift (vermutlich Absender)"
                }
            }
            if (COMPANY.containsMatchIn(lines[idx].text)) {
                w = minOf(w, 0.2)
                reason = "Firma/Behörde"
            }
            weights[idx] = w
            reasons[idx] = reason
        }

        val candidates = ArrayList<NameLine>()
        for (idx in lines.indices) {
            if (weights[idx] < 0) continue
            val raw = lines[idx].text
            val family = FAMILY.containsMatchIn(raw)
            val stripped = HONORIFIC.replace(raw, "").trim()
            val text = if (stripped.length >= 2) stripped else raw
            if (!looksLikeName(text)) continue
            candidates.add(NameLine(text, weights[idx], reasons[idx] ?: "", family))
        }

        // A name split across two lines ("Max" / "Müller") is common on window envelopes,
        // so offer the joined pair as an extra candidate.
        for (idx in 0 until lines.size - 1) {
            if (weights[idx] < 0 || weights[idx + 1] < 0) continue
            if (kinds[idx] != Kind.NAME || kinds[idx + 1] != Kind.NAME) continue
            val a = HONORIFIC.replace(lines[idx].text, "").trim()
            val b = lines[idx + 1].text.trim()
            if (a.isBlank() || b.isBlank()) continue
            val joined = "$a $b"
            if (!looksLikeName(joined)) continue
            candidates.add(
                NameLine(joined, minOf(weights[idx], weights[idx + 1]) * 0.95, "zwei Zeilen")
            )
        }

        val ranked = candidates
            .distinctBy { it.text.lowercase() }
            .sortedByDescending { it.weight }
            .take(MAX_CANDIDATES)
        return ParsedAddress(ranked, hasStructure)
    }

    private enum class Kind { POSTAL, STREET, COUNTRY, HONORIFIC_ONLY, NAME, JUNK }

    private fun classify(text: String): Kind {
        val lower = text.lowercase()
        if (NOISE.containsMatchIn(text)) return Kind.JUNK
        if (lower in COUNTRY) return Kind.COUNTRY
        if (POSTAL.matches(text)) return Kind.POSTAL
        if (ONLY_DIGITS_ISH.matches(text)) return Kind.JUNK
        if (HONORIFIC_ONLY.matches(text)) return Kind.HONORIFIC_ONLY
        if (lower.contains("postfach")) return Kind.JUNK

        val hasDigit = text.any { it.isDigit() }
        if (hasDigit && (STREET_WORD.containsMatchIn(lower) || HOUSE_NUMBER.containsMatchIn(text))) {
            return Kind.STREET
        }
        // A line that is mostly digits or symbols is franking, a customer number, a barcode.
        val letters = text.count { it.isLetter() }
        if (letters < 2 || letters < text.length * 0.5) return Kind.JUNK

        return if (looksLikeName(HONORIFIC.replace(text, "").trim())) Kind.NAME else Kind.JUNK
    }

    private fun looksLikeName(text: String): Boolean {
        val t = text.trim()
        if (t.length < 2) return false
        if (t.any { it.isDigit() }) return false
        val tokens = t.split(Regex("[\\s,.]+")).filter { it.isNotBlank() }
        if (tokens.isEmpty() || tokens.size > 5) return false
        // At least one token long enough to carry information — "M. K." alone is not enough.
        return tokens.any { it.trim('-', '\'').length >= 3 }
    }
}
