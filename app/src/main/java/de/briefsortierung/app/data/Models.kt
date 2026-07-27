package de.briefsortierung.app.data

import kotlinx.serialization.Serializable

@Serializable
enum class LetterStatus {
    /** Assigned from a camera match the user accepted. */
    MATCHED,

    /** Assigned by the user through manual search, or typed as free text. */
    MANUAL,

    /** No room could be determined. Stays in the stack and ends up at the bottom. */
    UNKNOWN
}

/** One physical envelope in the current stack. */
@Serializable
data class LetterRecord(
    val id: String,
    val scannedAt: Long,
    /** What the camera actually read, kept so an unresolved letter can still be identified. */
    val ocrText: String = "",
    val residentIds: List<String> = emptyList(),
    val personName: String? = null,
    val room: String? = null,
    val confidence: Int = 0,
    val status: LetterStatus = LetterStatus.UNKNOWN,
    /** True when the user picked something other than the top match, or searched manually. */
    val manuallyCorrected: Boolean = false,
    val labeled: Boolean = false
) {
    val isResolved: Boolean get() = status != LetterStatus.UNKNOWN && !room.isNullOrBlank()
}

/** One run through a pile of mail: scanning, then labelling. */
@Serializable
data class StackSession(
    val id: String,
    val startedAt: Long,
    val finishedAt: Long? = null,
    val letters: List<LetterRecord> = emptyList()
) {
    val resolvedCount: Int get() = letters.count { it.isResolved }
    val openCount: Int get() = letters.count { !it.isResolved }

    /**
     * Labelling order. The last letter scanned sits physically on top of the pile, so the
     * queue is reversed — get this backwards and every room number is written on the wrong
     * envelope.
     */
    val labellingOrder: List<LetterRecord> get() = letters.reversed()
}

@Serializable
data class AppSettings(
    val vibrateOnMatch: Boolean = true,
    val soundOnMatch: Boolean = false,
    /** Below this percentage the app offers manual search instead of a candidate list. */
    val matchThreshold: Int = 60,
    val roomFormatHint: String = "Etage.Zimmer — z. B. 1.071",
    val includeMovedOut: Boolean = true
)

/** What is known about the resident list currently loaded. */
@Serializable
data class ListMeta(
    val fileName: String,
    val importedAt: Long,
    val personCount: Int,
    val issues: List<String> = emptyList()
)

@Serializable
data class HistoryEntry(
    val id: String,
    val startedAt: Long,
    val finishedAt: Long,
    val letterCount: Int,
    val resolvedCount: Int,
    val openCount: Int,
    val rooms: List<String> = emptyList()
)
