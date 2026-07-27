package de.briefsortierung.app.data

import android.util.Xml
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile

/**
 * Reads .xlsx and .csv files into plain rows of strings.
 *
 * Deliberately written by hand instead of pulling in Apache POI. POI is a large dependency
 * that needs library desugaring and a multidex configuration to work on Android, and it would
 * dwarf the rest of this app. An .xlsx file is a ZIP containing XML, and the part of that
 * format needed here — shared strings and one sheet of cells — is small enough to parse
 * directly with the XML pull parser that is already on the platform. The result is a build
 * with nothing to go wrong and an APK that stays small.
 *
 * Supported: .xlsx (Excel 2007 and later), .csv, .tsv. Not supported: the old binary .xls
 * format, which Excel can convert with "Save as".
 */
object SpreadsheetReader {

    class UnsupportedFormat(message: String) : Exception(message)

    fun read(file: File, displayName: String): List<List<String>> {
        val lower = displayName.lowercase()
        return when {
            lower.endsWith(".xlsx") || lower.endsWith(".xlsm") -> readXlsx(file)
            lower.endsWith(".csv") || lower.endsWith(".tsv") || lower.endsWith(".txt") -> readCsv(file)
            lower.endsWith(".xls") -> throw UnsupportedFormat(
                "Das alte .xls-Format wird nicht unterstützt. Bitte in Excel als .xlsx speichern."
            )
            // No usable extension: sniff the ZIP magic bytes, otherwise assume text.
            else -> if (looksLikeZip(file)) readXlsx(file) else readCsv(file)
        }
    }

    private fun looksLikeZip(file: File): Boolean = file.inputStream().use {
        val head = ByteArray(2)
        it.read(head) == 2 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()
    }

    // ------------------------------------------------------------------ xlsx

    private fun readXlsx(file: File): List<List<String>> {
        ZipFile(file).use { zip ->
            val shared = zip.getEntry("xl/sharedStrings.xml")
                ?.let { zip.getInputStream(it).use(::parseSharedStrings) }
                ?: emptyList()

            val sheetPath = firstSheetPath(zip)
            val entry = zip.getEntry(sheetPath)
                ?: throw UnsupportedFormat("Die Datei enthält kein lesbares Tabellenblatt.")

            return zip.getInputStream(entry).use { parseSheet(it, shared) }
        }
    }

    /**
     * Resolves which worksheet is the *first* one as shown in Excel. The file order inside the
     * archive does not have to match the tab order, so the workbook's sheet list and its
     * relationship file are consulted before falling back to sheet1.xml.
     */
    private fun firstSheetPath(zip: ZipFile): String {
        val fallback = "xl/worksheets/sheet1.xml"
        val workbook = zip.getEntry("xl/workbook.xml") ?: return fallback
        val relId = zip.getInputStream(workbook).use { input ->
            val parser = newParser(input)
            var found: String? = null
            while (parser.next() != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                if (parser.eventType == org.xmlpull.v1.XmlPullParser.START_TAG && parser.name == "sheet") {
                    found = parser.getAttributeValue(null, "r:id")
                        ?: parser.getAttributeValue(
                            "http://schemas.openxmlformats.org/officeDocument/2006/relationships", "id"
                        )
                    break
                }
            }
            found
        } ?: return fallback

        val rels = zip.getEntry("xl/_rels/workbook.xml.rels") ?: return fallback
        val target = zip.getInputStream(rels).use { input ->
            val parser = newParser(input)
            var found: String? = null
            while (parser.next() != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                if (parser.eventType == org.xmlpull.v1.XmlPullParser.START_TAG &&
                    parser.name == "Relationship" &&
                    parser.getAttributeValue(null, "Id") == relId
                ) {
                    found = parser.getAttributeValue(null, "Target")
                    break
                }
            }
            found
        } ?: return fallback

        val cleaned = target.removePrefix("/")
        return if (cleaned.startsWith("xl/")) cleaned else "xl/$cleaned"
    }

    private fun parseSharedStrings(input: InputStream): List<String> {
        val parser = newParser(input)
        val strings = ArrayList<String>()
        val current = StringBuilder()
        var inItem = false
        var inText = false

        while (parser.next() != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
            when (parser.eventType) {
                org.xmlpull.v1.XmlPullParser.START_TAG -> when (parser.name) {
                    "si" -> { inItem = true; current.setLength(0) }
                    "t" -> inText = true
                }
                org.xmlpull.v1.XmlPullParser.TEXT -> if (inItem && inText) current.append(parser.text)
                org.xmlpull.v1.XmlPullParser.END_TAG -> when (parser.name) {
                    "t" -> inText = false
                    "si" -> { strings.add(current.toString()); inItem = false }
                }
            }
        }
        return strings
    }

    private fun parseSheet(input: InputStream, shared: List<String>): List<List<String>> {
        val parser = newParser(input)
        val rows = ArrayList<List<String>>()

        var cells = HashMap<Int, String>()
        var maxColumn = -1
        var columnIndex = 0
        var cellType: String? = null
        var value = StringBuilder()
        var inValue = false

        while (parser.next() != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
            when (parser.eventType) {
                org.xmlpull.v1.XmlPullParser.START_TAG -> when (parser.name) {
                    "row" -> { cells = HashMap(); maxColumn = -1 }
                    "c" -> {
                        val ref = parser.getAttributeValue(null, "r")
                        columnIndex = ref?.let(::columnOf) ?: (maxColumn + 1)
                        cellType = parser.getAttributeValue(null, "t")
                        value = StringBuilder()
                    }
                    "v", "t" -> inValue = true
                }
                org.xmlpull.v1.XmlPullParser.TEXT -> if (inValue) value.append(parser.text)
                org.xmlpull.v1.XmlPullParser.END_TAG -> when (parser.name) {
                    "v", "t" -> inValue = false
                    "c" -> {
                        val raw = value.toString()
                        val resolved = when (cellType) {
                            "s" -> raw.toIntOrNull()?.let { shared.getOrNull(it) } ?: ""
                            "b" -> if (raw == "1") "TRUE" else "FALSE"
                            else -> raw
                        }
                        if (resolved.isNotEmpty()) {
                            cells[columnIndex] = resolved
                            if (columnIndex > maxColumn) maxColumn = columnIndex
                        }
                    }
                    "row" -> {
                        val row = (0..maxColumn).map { cells[it]?.trim().orEmpty() }
                        if (row.any { it.isNotBlank() }) rows.add(row)
                    }
                }
            }
        }
        return rows
    }

    /** "BC12" -> 54. Column letters are base-26 with A = 1. */
    private fun columnOf(ref: String): Int {
        var index = 0
        for (c in ref) {
            if (!c.isLetter()) break
            index = index * 26 + (c.uppercaseChar() - 'A' + 1)
        }
        return (index - 1).coerceAtLeast(0)
    }

    private fun newParser(input: InputStream): org.xmlpull.v1.XmlPullParser =
        Xml.newPullParser().apply {
            setFeature(org.xmlpull.v1.XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            setInput(input, null)
        }

    // ------------------------------------------------------------------ csv

    private fun readCsv(file: File): List<List<String>> {
        val text = file.readText(Charsets.UTF_8).removePrefix("﻿")
        val lines = text.split(Regex("\r\n|\n|\r")).filter { it.isNotBlank() }
        if (lines.isEmpty()) return emptyList()

        // German Excel writes semicolons; everyone else writes commas. Decide from the header.
        val header = lines.first()
        val delimiter = when {
            header.count { it == '\t' } > 0 -> '\t'
            header.count { it == ';' } >= header.count { it == ',' } && header.contains(';') -> ';'
            else -> ','
        }

        return lines.map { splitCsvLine(it, delimiter) }
    }

    private fun splitCsvLine(line: String, delimiter: Char): List<String> {
        val out = ArrayList<String>()
        val field = StringBuilder()
        var quoted = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                quoted && c == '"' && i + 1 < line.length && line[i + 1] == '"' -> { field.append('"'); i++ }
                c == '"' -> quoted = !quoted
                c == delimiter && !quoted -> { out.add(field.toString().trim()); field.setLength(0) }
                else -> field.append(c)
            }
            i++
        }
        out.add(field.toString().trim())
        return out
    }
}
