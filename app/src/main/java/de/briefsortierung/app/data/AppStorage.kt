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
 * The little that is persisted, kept as JSON files in the app's private directory: the app
 * settings and some metadata about the loaded list. Deliberately *not* here is anything about
 * the mail itself — recipient names, matched rooms, delivery history — which stays in memory for
 * the session only, so no personal data about the mail ever touches the disk.
 *
 * The resident list is the one substantial thing kept, stored as the original spreadsheet the
 * user picked and re-parsed at launch rather than converted into a second copy that could drift.
 * Plain files (no database, no annotation processor) are ample for a few hundred residents.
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
    val residentSourceFile: File get() = File(dir, "residents.source")

    // Legacy files from builds that used to persist the pile and its history. Recipient names
    // and rooms are personal data, so nothing writes these any more; we only delete them.
    private val legacyStackFile get() = File(dir, "current_stack.json")
    private val legacyHistoryFile get() = File(dir, "history.json")

    /** Removes any recipient data an older build may have left on disk. Called once at launch. */
    fun purgeLetterData() {
        legacyStackFile.delete()
        legacyHistoryFile.delete()
    }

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
