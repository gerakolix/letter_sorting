package de.briefsortierung.app.match

/**
 * Kölner Phonetik (Cologne phonetics) — the German-language counterpart to Soundex.
 *
 * Why this is here: edit distance alone does badly on exactly the confusions that dominate
 * a German mailbox. "Meier", "Mayer", "Maier" and "Meyer" are three edits apart from each
 * other in the worst case, yet they are the same name; "Schmidt" and "Schmitt" likewise.
 * The same is true of transliterated names arriving on the same envelope in different
 * conventions ("Muhammad" / "Mohammed"). Cologne phonetics encodes what a name *sounds*
 * like, so all of the above collapse onto one code:
 *
 *   Meier, Mayer, Maier, Meyer  -> "67"
 *   Müller, Mueller, Muller     -> "657"
 *   Schmidt, Schmitt            -> "862"
 *
 * The matcher uses code agreement as a floor on similarity, never as a hard rule — two
 * genuinely different names can share a code, so a phonetic hit alone is worth about 0.88
 * rather than 1.0, and it still has to beat everything else in the list.
 *
 * Input is expected to be pre-folded to a-z by [Normalizer].
 */
object ColognePhonetic {

    private const val C_FOLLOW_INITIAL = "ahklqrux"
    private const val C_FOLLOW = "ahkoqux"

    fun encode(word: String): String {
        val s = buildString(word.length) {
            for (c in word.lowercase()) if (c in 'a'..'z') append(c)
        }
        if (s.isEmpty()) return ""

        val codes = StringBuilder(s.length + 2)
        for (i in s.indices) {
            val c = s[i]
            val next = if (i + 1 < s.length) s[i + 1] else ' '
            val prev = if (i > 0) s[i - 1] else ' '

            val code: String = when (c) {
                'a', 'e', 'i', 'j', 'o', 'u', 'y' -> "0"
                'h' -> ""
                'b' -> "1"
                'p' -> if (next == 'h') "3" else "1"
                'd', 't' -> if (next == 'c' || next == 's' || next == 'z') "8" else "2"
                'f', 'v', 'w' -> "3"
                'g', 'k', 'q' -> "4"
                'c' -> if (i == 0) {
                    if (next in C_FOLLOW_INITIAL) "4" else "8"
                } else {
                    if (prev == 's' || prev == 'z') "8"
                    else if (next in C_FOLLOW) "4"
                    else "8"
                }
                'x' -> if (prev == 'c' || prev == 'k' || prev == 'q') "8" else "48"
                'l' -> "5"
                'm', 'n' -> "6"
                'r' -> "7"
                's', 'z' -> "8"
                else -> ""
            }
            codes.append(code)
        }

        // Collapse runs of the same digit, then drop every '0' except a leading one.
        val collapsed = StringBuilder(codes.length)
        for (d in codes) {
            if (collapsed.isEmpty() || collapsed.last() != d) collapsed.append(d)
        }
        if (collapsed.isEmpty()) return ""
        val head = collapsed[0]
        val tail = collapsed.substring(1).filter { it != '0' }
        return head + tail
    }
}
