package de.briefsortierung.app.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
// The single-argument reified encodeToString is an extension on StringFormat, not a member
// of Json, so it has to be imported explicitly — unlike decodeFromString.
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * All persistent state, kept as a handful of JSON files in the app's private directory.
 *
 * A database would be over-engineering here: the whole data set is a few hundred residents and
 * at most a few dozen letters at a time, and it is written a few times per stack. Plain files
 * also keep the build free of an annotation processor, which is one less thing to go wrong on
 * a first sync.
 *
 * The resident list itself is stored as the original spreadsheet and re-parsed at launch,
 * rather than being converted into a second, derived copy that could drift out of step with
 * the file the user actually chose.
 */
class AppStorage(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    private val dir: File get() = context.filesDir

    private val settingsFile get() = File(dir, "settings.json")
    private val metaFile get() = File(dir, "list_meta.json")
    private val stackFile get() = File(dir, "current_stack.json")
    private val historyFile get() = File(dir, "history.json")
    val residentSourceFile: File get() = File(dir, "residents.source")

    // ---------------------------------------------------------------- settings

    fun loadSettings(): AppSettings = read(settingsFile, AppSettings())

    fun saveSettings(settings: AppSettings) = write(settingsFile, settings)

    // ---------------------------------------------------------------- resident list

    fun loadListMeta(): ListMeta? =
        if (metaFile.exists()) runCatching { json.decodeFromString<ListMeta>(metaFile.readText()) }.getOrNull()
        else null

    fun saveListMeta(meta: ListMeta) = write(metaFile, meta)

    /**
     * Copies the picked spreadsheet into private storage. The content URI handed over by the
     * file picker is only valid for this moment, so the bytes have to be taken now if the list
     * is to survive a restart.
     */
    fun importResidentFile(uri: Uri): String {
        val name = displayNameOf(uri)
        context.contentResolver.openInputStream(uri).use { input ->
            requireNotNull(input) { "Die Datei konnte nicht geöffnet werden." }
            residentSourceFile.outputStream().use { output -> input.copyTo(output) }
        }
        return name
    }

    private fun displayNameOf(uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0 && cursor.moveToFirst()) {
                    cursor.getString(index)?.let { return it }
                }
            }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "bewohner.xlsx"
    }

    // ---------------------------------------------------------------- stack

    fun loadStack(): StackSession? =
        if (stackFile.exists()) runCatching { json.decodeFromString<StackSession>(stackFile.readText()) }.getOrNull()
        else null

    fun saveStack(stack: StackSession?) {
        if (stack == null) stackFile.delete() else write(stackFile, stack)
    }

    // ---------------------------------------------------------------- history

    fun loadHistory(): List<HistoryEntry> =
        if (historyFile.exists()) {
            runCatching { json.decodeFromString<List<HistoryEntry>>(historyFile.readText()) }.getOrElse { emptyList() }
        } else emptyList()

    fun appendHistory(entry: HistoryEntry) {
        val updated = (listOf(entry) + loadHistory()).take(200)
        write(historyFile, updated)
    }

    fun clearHistory() {
        historyFile.delete()
    }

    // ---------------------------------------------------------------- plumbing

    private inline fun <reified T> read(file: File, fallback: T): T =
        if (!file.exists()) fallback
        else runCatching { json.decodeFromString<T>(file.readText()) }.getOrElse { fallback }

    /** Writes via a temporary file so a crash mid-write cannot leave a truncated stack behind. */
    private inline fun <reified T> write(file: File, value: T) {
        val temp = File(file.parentFile, file.name + ".tmp")
        temp.writeText(json.encodeToString(value))
        if (!temp.renameTo(file)) {
            file.writeText(temp.readText())
            temp.delete()
        }
    }
}
