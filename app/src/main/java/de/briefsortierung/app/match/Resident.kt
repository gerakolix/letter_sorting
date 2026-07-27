package de.briefsortierung.app.match

/**
 * One person from the uploaded resident list. One row of the spreadsheet = one person;
 * several people sharing a room simply repeat the room value.
 */
data class Resident(
    val id: String,
    val room: String,
    val lastName: String,
    val firstName: String,
    /** Alternate spellings from the optional "Schreibweisen" column, already split. */
    val variants: List<String> = emptyList(),
    val movedOut: Boolean = false,
    /** Free-text note shown next to moved-out people, e.g. "ausgezogen 04.2026". */
    val note: String? = null
) {
    /** "Max Müller" — how a name appears on an envelope. */
    val displayName: String
        get() = if (firstName.isBlank()) lastName else "$firstName $lastName"

    /** "Müller, Max" — how a name appears in a sorted list. */
    val listName: String
        get() = if (firstName.isBlank()) lastName else "$lastName, $firstName"
}

/** A single token of a name together with all of its fold variants. */
internal class TokenKeys(val original: String, val keys: List<String>) {
    companion object {
        fun of(token: String): TokenKeys = TokenKeys(token, Normalizer.tokenKeys(token))
    }
}

/**
 * One way of writing a person's name, split into surname and given-name parts.
 * A resident has one form per spelling variant plus the base form from the spreadsheet.
 */
internal class NameForm(
    val last: List<TokenKeys>,
    val first: List<TokenKeys>,
    val lastJoinedKeys: List<String>,
    val allJoinedKeys: List<String>
)

internal class IndexedResident(
    val resident: Resident,
    val forms: List<NameForm>,
    val bigrams: Set<String>,
    /** Both fold variants of the surname, so a query in either spelling convention lands. */
    val lastFolds: List<Folded>,
    val firstFolds: List<Folded>,
    val variantFolds: List<Pair<String, List<Folded>>>,
    val roomFolded: String
)

/**
 * The resident list, pre-folded once at load time.
 *
 * Everything expensive — folding, tokenising, bigram sets — happens here rather than per
 * camera frame. With a few hundred residents the whole index builds in a few milliseconds
 * and then every frame is a cheap scan over it.
 */
class ResidentIndex(residents: List<Resident>) {

    val all: List<Resident> = residents

    internal val indexed: List<IndexedResident> = residents.map { build(it) }

    val size: Int get() = all.size

    fun byId(id: String): Resident? = all.firstOrNull { it.id == id }

    /** How many people share this surname — used to damp confidence when a room is ambiguous. */
    internal fun surnameCollisions(keys: List<String>): Int =
        indexed.count { ir -> ir.forms.any { f -> Similarity.keySimilarity(f.lastJoinedKeys, keys) > 0.95 } }

    private fun build(resident: Resident): IndexedResident {
        val lastTokens = splitTokens(resident.lastName)
        val firstTokens = splitTokens(resident.firstName)

        val forms = ArrayList<NameForm>(1 + resident.variants.size)
        forms.add(form(lastTokens, firstTokens))

        for (variant in resident.variants) {
            val trimmed = variant.trim()
            if (trimmed.isEmpty()) continue

            if (trimmed.contains(',')) {
                // "Mueller, Maximilian" — an explicit full alternate name.
                val last = splitTokens(trimmed.substringBefore(','))
                val first = splitTokens(trimmed.substringAfter(','))
                if (last.isNotEmpty()) forms.add(form(last, first.ifEmpty { firstTokens }))
                continue
            }

            val parts = splitTokens(trimmed)
            when {
                parts.isEmpty() -> Unit
                parts.size == 1 -> {
                    // A bare variant like "Mueller". Decide whether it is an alternate
                    // surname or an alternate given name by seeing which it resembles more,
                    // so "Mohamed" attaches to the given name and "Mueller" to the surname.
                    val v = parts.first()
                    val toLast = bestSimilarity(v, lastTokens)
                    val toFirst = bestSimilarity(v, firstTokens)
                    if (toFirst > toLast) {
                        forms.add(form(lastTokens, listOf(v)))
                    } else {
                        forms.add(form(listOf(v), firstTokens))
                    }
                }
                else -> {
                    // "Maxim Muller" — last token is the surname, the rest given names.
                    forms.add(form(listOf(parts.last()), parts.dropLast(1)))
                }
            }
        }

        val bigrams = HashSet<String>()
        for (f in forms) {
            for (k in f.allJoinedKeys) bigrams.addAll(Similarity.bigrams(k))
        }

        return IndexedResident(
            resident = resident,
            forms = forms,
            bigrams = bigrams,
            lastFolds = Normalizer.foldBoth(resident.lastName),
            firstFolds = Normalizer.foldBoth(resident.firstName),
            variantFolds = resident.variants.map { it to Normalizer.foldBoth(it) },
            roomFolded = resident.room.lowercase().replace(" ", "")
        )
    }

    private fun bestSimilarity(token: TokenKeys, against: List<TokenKeys>): Double {
        var best = 0.0
        for (t in against) best = maxOf(best, Similarity.keySimilarity(t.keys, token.keys))
        return best
    }

    private fun form(last: List<TokenKeys>, first: List<TokenKeys>): NameForm {
        val lastJoined = joinKeys(last)
        val allJoined = joinKeys(first + last)
        return NameForm(last, first, lastJoined, allJoined)
    }

    /**
     * Joins a token list into whole-name keys, keeping the simple and German-expanded
     * variants separate so "Al Rashid" can still be compared against "Alrashid".
     */
    private fun joinKeys(tokens: List<TokenKeys>): List<String> {
        if (tokens.isEmpty()) return listOf("")
        val simple = tokens.joinToString("") { it.keys.firstOrNull() ?: "" }
        val german = tokens.joinToString("") { it.keys.lastOrNull() ?: "" }
        return if (simple == german) listOf(simple) else listOf(simple, german)
    }

    /**
     * Splits a name on whitespace, punctuation and hyphens. Hyphenated names split into two
     * tokens on purpose: "Anna-Maria" should still match an envelope reading "Anna Maria".
     */
    private fun splitTokens(name: String): List<TokenKeys> =
        name.split(Regex("[\\s,.;/\\-]+"))
            .map { it.trim('\'', '’', '`') }
            .filter { it.isNotBlank() }
            .map { TokenKeys.of(it) }
            .filter { tk -> tk.keys.any { it.isNotBlank() } }
}
