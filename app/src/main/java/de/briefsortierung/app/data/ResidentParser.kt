package de.briefsortierung.app.data

import de.briefsortierung.app.match.Resident

/**
 * Turns the rows of a spreadsheet into residents.
 *
 * The documented format is one person per row:
 *
 *     Raum | Nachname | Vorname | Schreibweisen        | Status
 *     1.071| Müller   | Max     | Mueller; Muller      | aktiv
 *
 * but the parser is deliberately loose about how the file actually arrives, because the list
 * is maintained by hand in an office and will not always look like the template. Column order
 * does not matter, headers are matched case- and accent-insensitively against a set of common
 * spellings, English headers work, a single combined "Person" column ("Müller, Max") is
 * accepted instead of separate name columns, and a file with no recognisable header row is
 * read positionally as room / surname / given name.
 *
 * Rows it cannot use are not silently dropped: each one produces a message, and the count is
 * shown on the start screen next to the file name so a broken list is visible immediately.
 */
object ResidentParser {

    data class Result(
        val residents: List<Resident>,
        val issues: List<String>,
        val dataRowCount: Int
    )

    private val ROOM_HEADERS = setOf("raum", "raumnr", "raumnummer", "zimmer", "zimmernummer", "room", "briefkasten", "fach", "wohnung")
    private val LAST_HEADERS = setOf("nachname", "familienname", "name", "lastname", "last name", "surname", "familyname")
    private val FIRST_HEADERS = setOf("vorname", "firstname", "first name", "givenname", "given name", "rufname")
    private val PERSON_HEADERS = setOf("person", "bewohner", "bewohnerin", "vollername", "voller name", "fullname", "full name")
    private val VARIANT_HEADERS = setOf("schreibweisen", "schreibweise", "varianten", "variante", "alias", "aliasse", "aliases", "alternativ", "alternativschreibweisen", "spellings")
    private val STATUS_HEADERS = setOf("status", "zustand", "aktiv", "state")

    private val MOVED_OUT_MARKERS = listOf("ausgezogen", "ausgez", "inaktiv", "raus", "weg", "moved", "inactive", "former", "ehemalig")

    fun parse(rows: List<List<String>>): Result {
        if (rows.isEmpty()) {
            return Result(emptyList(), listOf("Die Datei enthält keine Zeilen."), 0)
        }

        val headerIndex = rows.indexOfFirst { row -> row.any { isKnownHeader(it) } }
        val columns: Columns
        val dataRows: List<List<String>>

        if (headerIndex >= 0) {
            columns = mapColumns(rows[headerIndex])
            dataRows = rows.drop(headerIndex + 1)
        } else {
            // No header we recognise: assume the documented column order.
            columns = Columns(room = 0, last = 1, first = 2, person = -1, variants = 3, status = 4)
            dataRows = rows
        }

        if (columns.room < 0) {
            return Result(
                emptyList(),
                listOf("Keine Spalte für den Raum gefunden. Erwartet wird eine Spalte „Raum“."),
                dataRows.size
            )
        }
        if (columns.last < 0 && columns.person < 0) {
            return Result(
                emptyList(),
                listOf("Keine Spalte für den Namen gefunden. Erwartet wird „Nachname“ (und optional „Vorname“) oder „Person“."),
                dataRows.size
            )
        }

        val residents = ArrayList<Resident>(dataRows.size)
        val issues = ArrayList<String>()
        val seen = HashSet<String>()

        dataRows.forEachIndexed { offset, row ->
            val lineNumber = (if (headerIndex >= 0) headerIndex + 2 else 1) + offset
            if (row.all { it.isBlank() }) return@forEachIndexed

            val room = row.getOrNull(columns.room)?.trim().orEmpty()
            if (room.isBlank()) {
                issues.add("Zeile $lineNumber: kein Raum angegeben — Zeile übersprungen.")
                return@forEachIndexed
            }

            var last = row.getOrNull(columns.last)?.trim().orEmpty()
            var first = row.getOrNull(columns.first)?.trim().orEmpty()

            if (last.isBlank() && columns.person >= 0) {
                val combined = row.getOrNull(columns.person)?.trim().orEmpty()
                val split = splitCombinedName(combined)
                last = split.first
                first = split.second
            }

            if (last.isBlank() && first.isNotBlank()) {
                // Only one name given: treat it as the surname, which is what mail is addressed to.
                last = first
                first = ""
            }
            if (last.isBlank()) {
                issues.add("Zeile $lineNumber: kein Name angegeben — Zeile übersprungen.")
                return@forEachIndexed
            }

            val variants = row.getOrNull(columns.variants).orEmpty()
                .split(';', ',', '/', '|')
                .map { it.trim() }
                .filter { it.isNotBlank() }

            val statusRaw = row.getOrNull(columns.status)?.trim().orEmpty()
            val movedOut = MOVED_OUT_MARKERS.any { statusRaw.lowercase().contains(it) }

            val key = "$room|${last.lowercase()}|${first.lowercase()}"
            if (!seen.add(key)) {
                issues.add("Zeile $lineNumber: doppelter Eintrag ($last, $first) — nur einmal übernommen.")
                return@forEachIndexed
            }

            residents.add(
                Resident(
                    id = "r$lineNumber",
                    room = room,
                    lastName = last,
                    firstName = first,
                    variants = variants,
                    movedOut = movedOut,
                    note = statusRaw.takeIf { movedOut && it.isNotBlank() }
                )
            )
        }

        if (residents.isEmpty() && issues.isEmpty()) {
            issues.add("Keine Bewohner gefunden. Bitte Spaltenüberschriften prüfen.")
        }
        checkRoomFormat(residents)?.let { issues.add(it) }
        return Result(residents, issues, dataRows.count { row -> row.any { it.isNotBlank() } })
    }

    private data class Columns(
        val room: Int,
        val last: Int,
        val first: Int,
        val person: Int,
        val variants: Int,
        val status: Int
    )

    private fun mapColumns(header: List<String>): Columns {
        fun find(candidates: Set<String>): Int =
            header.indexOfFirst { normaliseHeader(it) in candidates }

        return Columns(
            room = find(ROOM_HEADERS),
            last = find(LAST_HEADERS),
            first = find(FIRST_HEADERS),
            person = find(PERSON_HEADERS),
            variants = find(VARIANT_HEADERS),
            status = find(STATUS_HEADERS)
        )
    }

    private fun isKnownHeader(cell: String): Boolean {
        val n = normaliseHeader(cell)
        return n in ROOM_HEADERS || n in LAST_HEADERS || n in FIRST_HEADERS || n in PERSON_HEADERS
    }

    private fun normaliseHeader(cell: String): String =
        cell.lowercase()
            .replace("ä", "a").replace("ö", "o").replace("ü", "u").replace("ß", "ss")
            .replace(Regex("[^a-z ]"), "")
            .trim()

    /** "Müller, Max" or "Max Müller" -> (surname, given names). */
    private fun splitCombinedName(value: String): Pair<String, String> {
        if (value.isBlank()) return "" to ""
        if (value.contains(',')) {
            return value.substringBefore(',').trim() to value.substringAfter(',').trim()
        }
        val parts = value.split(Regex("\\s+")).filter { it.isNotBlank() }
        return when (parts.size) {
            0 -> "" to ""
            1 -> parts[0] to ""
            else -> parts.last() to parts.dropLast(1).joinToString(" ")
        }
    }

    /**
     * Room numbers are used exactly as typed — never reformatted.
     *
     * The temptation is to "repair" a room that arrives as 1.07 into 1.070, because Excel
     * drops trailing zeros from anything it decides is a number. The trouble is that 1.07
     * could equally be room 007 on floor 1 at a site with three-digit rooms, or room 7 at a
     * site with two-digit ones, and guessing wrong means a letter goes to the wrong door.
     * So instead of silently rewriting the value, an inconsistent column is reported and the
     * fix is left to the person who owns the list.
     */
    private fun checkRoomFormat(residents: List<Resident>): String? {
        val decimalLengths = residents
            .mapNotNull { Regex("^\\d+[.,](\\d+)$").find(it.room)?.groupValues?.get(1)?.length }
        if (decimalLengths.size < 2) return null
        if (decimalLengths.distinct().size < 2) return null
        return "Die Raumnummern haben unterschiedlich viele Stellen (z. B. 1.07 neben 1.071). " +
            "Das passiert, wenn Excel die Spalte als Zahl behandelt. Bitte die Spalte „Raum“ " +
            "als Text formatieren und die Datei neu laden."
    }
}
