package de.briefsortierung.app.vm

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.briefsortierung.app.data.AppSettings
import de.briefsortierung.app.data.AppStorage
import de.briefsortierung.app.data.LetterRecord
import de.briefsortierung.app.data.LetterStatus
import de.briefsortierung.app.data.ListMeta
import de.briefsortierung.app.data.ResidentParser
import de.briefsortierung.app.data.SpreadsheetReader
import de.briefsortierung.app.data.StackSession
import de.briefsortierung.app.match.MatchCandidate
import de.briefsortierung.app.match.MatchResult
import de.briefsortierung.app.match.MatchStabilizer
import de.briefsortierung.app.match.Matcher
import de.briefsortierung.app.match.OcrLine
import de.briefsortierung.app.match.QuickSearch
import de.briefsortierung.app.match.Resident
import de.briefsortierung.app.match.ResidentIndex
import de.briefsortierung.app.match.ScanEvent
import de.briefsortierung.app.match.SearchHit
import de.briefsortierung.app.scan.Feedback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Screen { START, SCAN, STACK, SEARCH, LABEL, DONE, SETTINGS }

/** The bottom sheet on the scan screen: up to three candidates with one of them selected. */
data class CandidateSheet(
    val candidates: List<MatchCandidate>,
    val selectedIndex: Int,
    val rawText: String,
    val readLine: String?,
    val fingerprint: String,
    /** The confidence bar in force at the time; rows below it are shown dimmed. */
    val threshold: Int = 0,
    /** True once the user has picked something other than the top match. */
    val userChanged: Boolean = false
) {
    val selected: MatchCandidate? get() = candidates.getOrNull(selectedIndex)
    val isEmpty: Boolean get() = candidates.isEmpty()
}

data class UiState(
    val screen: Screen = Screen.START,
    val settings: AppSettings = AppSettings(),
    val listMeta: ListMeta? = null,
    val residentCount: Int = 0,
    val preview: List<Resident> = emptyList(),
    val stack: StackSession? = null,
    val reviewMode: Boolean = false,
    val sheet: CandidateSheet? = null,
    val searchQuery: String = "",
    val searchResults: List<SearchHit> = emptyList(),
    /** Set when the search screen was opened to fix an existing letter rather than a new one. */
    val searchTargetLetterId: String? = null,
    val labelIndex: Int = 0,
    val labelListMode: Boolean = false,
    val finished: StackSession? = null,
    val busy: Boolean = false,
    val message: String? = null
) {
    val hasList: Boolean get() = residentCount > 0
    val labelQueue: List<LetterRecord> get() = stack?.labellingOrder.orEmpty()
    val currentLabel: LetterRecord? get() = labelQueue.getOrNull(labelIndex)
}

/**
 * Holds the whole app state. Small enough to be one class, and keeping it that way means the
 * scan loop, the stack and the labelling pointer cannot drift out of sync with each other.
 */
class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val storage = AppStorage(application)
    private val feedback = Feedback(application)
    private val stabilizer = MatchStabilizer()

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var index: ResidentIndex? = null
    private var matcher: Matcher? = null
    private var searchReturnScreen: Screen = Screen.SCAN

    /**
     * The most recent frame that actually read a name, kept so "Jetzt erkennen" can commit the
     * current best guess without waiting for the stabiliser to see it a second time.
     */
    private var lastResult: MatchResult? = null

    companion object {
        /**
         * A frame with no envelope structure (no postcode, street or honorific) must clear a
         * much higher bar before it is allowed to buzz — otherwise a keyboard, a chat window or
         * a book page with a name-like word on it triggers a phantom match. "Jetzt erkennen"
         * overrides this.
         */
        private const val UNSTRUCTURED_MIN_CONFIDENCE = 85

        /**
         * The floor for *offering* a candidate at all. A name that only shares a few letters with
         * the read scores low, and putting it on the sheet — even dimmed, even behind a swipe —
         * only invites a wrong pick. Below this it is dropped entirely.
         */
        private const val MIN_PROPOSED_CONFIDENCE = 45

        /**
         * And relative to the leader: once the best match is strong, an alternative far below it
         * is noise, not a genuine second guess. Drop anything more than this many points behind.
         */
        private const val MAX_PROPOSED_GAP = 35
    }

    /**
     * Keeps only the candidates worth showing: the leader plus any genuinely close runners-up.
     * The leader always survives (it cleared the match threshold to get here); the point is to
     * strip the "very unmatching" names that share a stray syllable.
     */
    private fun proposable(candidates: List<MatchCandidate>, threshold: Int): List<MatchCandidate> {
        if (candidates.isEmpty()) return candidates
        val top = candidates.first().confidence
        val floor = maxOf(minOf(MIN_PROPOSED_CONFIDENCE, threshold), top - MAX_PROPOSED_GAP)
        return candidates.filter { it.confidence >= floor }
    }

    init {
        // No recipient data is ever written to disk (only the resident list and settings are),
        // so a stack lives in memory for the session and starts empty. Delete anything an older
        // build might have left behind.
        storage.purgeLetterData()
        viewModelScope.launch {
            val settings = storage.loadSettings()
            val meta = storage.loadListMeta()

            _state.value = _state.value.copy(
                settings = settings,
                listMeta = meta
            )
            if (meta != null) loadResidentsFromDisk(meta)
        }
    }

    override fun onCleared() {
        feedback.release()
        super.onCleared()
    }

    // ---------------------------------------------------------------- resident list

    fun importList(uri: Uri) {
        viewModelScope.launch {
            _state.value = _state.value.copy(busy = true, message = null)
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val name = storage.importResidentFile(uri)
                    val rows = SpreadsheetReader.read(storage.residentSourceFile, name)
                    val parsed = ResidentParser.parse(rows)
                    Triple(name, parsed, ResidentIndex(parsed.residents))
                }
            }

            result.onSuccess { (name, parsed, newIndex) ->
                val meta = ListMeta(
                    fileName = name,
                    importedAt = System.currentTimeMillis(),
                    personCount = parsed.residents.size,
                    issues = parsed.issues
                )
                storage.saveListMeta(meta)
                index = newIndex
                matcher = Matcher(newIndex)
                _state.value = _state.value.copy(
                    busy = false,
                    listMeta = meta,
                    residentCount = parsed.residents.size,
                    preview = parsed.residents.take(4),
                    message = if (parsed.residents.isEmpty()) {
                        parsed.issues.firstOrNull() ?: "Die Datei enthielt keine Bewohner."
                    } else null
                )
            }.onFailure { error ->
                _state.value = _state.value.copy(
                    busy = false,
                    message = error.message ?: "Die Datei konnte nicht gelesen werden."
                )
            }
        }
    }

    private suspend fun loadResidentsFromDisk(meta: ListMeta) {
        val parsed = withContext(Dispatchers.IO) {
            runCatching {
                val rows = SpreadsheetReader.read(storage.residentSourceFile, meta.fileName)
                val result = ResidentParser.parse(rows)
                result to ResidentIndex(result.residents)
            }.getOrNull()
        } ?: return

        index = parsed.second
        matcher = Matcher(parsed.second)
        _state.value = _state.value.copy(
            residentCount = parsed.first.residents.size,
            preview = parsed.first.residents.take(4)
        )
    }

    // ---------------------------------------------------------------- navigation

    fun go(screen: Screen) {
        if (screen == Screen.SCAN) {
            stabilizer.reset()
            lastResult = null
        }
        _state.value = _state.value.copy(screen = screen, sheet = null)
    }

    fun startScanning() {
        val current = _state.value
        val stack = current.stack ?: newStack()
        stabilizer.reset()
        lastResult = null
        _state.value = current.copy(
            screen = Screen.SCAN,
            stack = stack,
            reviewMode = false,
            sheet = null,
            finished = null
        )
    }

    fun back() {
        val current = _state.value
        val target = when (current.screen) {
            Screen.SCAN -> if (current.stack?.letters.isNullOrEmpty()) Screen.START else Screen.STACK
            Screen.STACK -> if (current.reviewMode) Screen.DONE else Screen.SCAN
            Screen.SEARCH -> searchReturnScreen
            Screen.LABEL -> Screen.STACK
            Screen.SETTINGS -> if (current.stack == null) Screen.START else Screen.SCAN
            Screen.DONE, Screen.START -> Screen.START
        }
        if (target == Screen.SCAN) {
            stabilizer.reset()
            lastResult = null
        }
        _state.value = current.copy(screen = target, sheet = null, reviewMode = false)
    }

    fun dismissMessage() {
        _state.value = _state.value.copy(message = null)
    }

    // ---------------------------------------------------------------- scanning

    /**
     * Called from the camera analyser for every recognised frame. Runs off the main thread.
     *
     * Frames are ignored entirely while a candidate sheet is on screen: the user is deciding,
     * and shuffling the list under their thumb would be worse than missing a frame. The camera
     * itself keeps running so the next envelope can be presented immediately after the tap.
     */
    fun onFrame(lines: List<OcrLine>) {
        val current = _state.value
        if (current.screen != Screen.SCAN || current.sheet != null || current.busy) return
        val activeMatcher = matcher ?: return

        val result = activeMatcher.match(lines, current.settings.includeMovedOut)
        // Remember the latest real read so the user can force a decision on it.
        if (result.fingerprint.isNotBlank()) lastResult = result

        // Phantom-match guard: a frame that does not look like an envelope (no postcode, street
        // or honorific) and only scores middlingly is almost certainly not a letter at all.
        // Ignore it so nothing buzzes; the "Jetzt erkennen" button is there for the odd envelope
        // the parser cannot see structure in.
        val bestConfidence = result.best?.confidence ?: 0
        if (!result.hasStructure && bestConfidence < UNSTRUCTURED_MIN_CONFIDENCE) return

        val event = stabilizer.offer(result, current.settings.matchThreshold, System.currentTimeMillis())
            ?: return

        when (event) {
            is ScanEvent.Matched -> {
                val top = event.result.best
                if (top != null && top.confidence >= current.settings.matchThreshold) {
                    // The whole list is handed over. The rows below the threshold are not shown
                    // at a glance, but the user can swipe the sheet up to reach them.
                    showSheet(event.result.candidates, event.result, current)
                    feedback.matchFound(current.settings.vibrateOnMatch, current.settings.soundOnMatch)
                } else {
                    showSheet(emptyList(), event.result, current)
                    feedback.noMatch(current.settings.vibrateOnMatch, current.settings.soundOnMatch)
                }
            }

            is ScanEvent.NoMatch -> {
                showSheet(emptyList(), event.result, current)
                feedback.noMatch(current.settings.vibrateOnMatch, current.settings.soundOnMatch)
            }
        }
    }

    /**
     * "Jetzt erkennen" — commit the best guess from the latest frame immediately, without
     * waiting for the stabiliser to confirm it across frames. Used when recognition is dragging
     * because confidence is hovering just under the bar, or when a valid envelope has no
     * structure the parser can anchor on.
     */
    fun forceMatchNow() {
        val current = _state.value
        if (current.screen != Screen.SCAN || current.sheet != null) return
        val result = lastResult
        if (result == null || result.candidates.isEmpty()) {
            // Nothing readable has come through yet — show the miss panel so the user can reach
            // for manual search rather than keep waiting on a blank frame.
            val empty = result ?: MatchResult(emptyList(), null, "", "")
            showSheet(emptyList(), empty, current)
            feedback.noMatch(current.settings.vibrateOnMatch, current.settings.soundOnMatch)
            return
        }
        val top = result.best
        if (top != null && top.confidence >= current.settings.matchThreshold) {
            showSheet(result.candidates, result, current)
            feedback.matchFound(current.settings.vibrateOnMatch, current.settings.soundOnMatch)
        } else {
            // Below the bar, but the user asked for the best guess anyway, so still offer the
            // rows rather than a bare miss — they can accept one or fall through to search.
            showSheet(result.candidates, result, current)
            feedback.noMatch(current.settings.vibrateOnMatch, current.settings.soundOnMatch)
        }
    }

    private fun showSheet(
        candidates: List<MatchCandidate>,
        result: MatchResult,
        current: UiState
    ) {
        _state.value = current.copy(
            sheet = CandidateSheet(
                candidates = proposable(candidates, current.settings.matchThreshold),
                selectedIndex = 0,
                rawText = result.rawText,
                readLine = result.usedLine,
                fingerprint = result.fingerprint,
                threshold = current.settings.matchThreshold
            )
        )
    }

    fun selectCandidate(position: Int) {
        val current = _state.value
        val sheet = current.sheet ?: return
        if (position !in sheet.candidates.indices) return
        _state.value = current.copy(
            sheet = sheet.copy(selectedIndex = position, userChanged = position != 0)
        )
    }

    /** Commits the selected candidate and returns the camera to scanning. */
    fun acceptSelected() {
        val current = _state.value
        val sheet = current.sheet ?: return
        val candidate = sheet.selected ?: return

        addLetter(
            LetterRecord(
                id = newLetterId(),
                scannedAt = System.currentTimeMillis(),
                ocrText = sheet.readLine ?: sheet.rawText,
                residentIds = candidate.residentIds,
                personName = candidate.displayName,
                room = candidate.room,
                confidence = candidate.confidence,
                status = if (sheet.userChanged) LetterStatus.MANUAL else LetterStatus.MATCHED,
                manuallyCorrected = sheet.userChanged
            ),
            sheet.fingerprint
        )
    }

    /** "Unbekannt": park the letter without a room and carry on. */
    fun markUnknown() {
        val current = _state.value
        val sheet = current.sheet
        addLetter(
            LetterRecord(
                id = newLetterId(),
                scannedAt = System.currentTimeMillis(),
                ocrText = sheet?.readLine ?: sheet?.rawText.orEmpty(),
                status = LetterStatus.UNKNOWN
            ),
            sheet?.fingerprint.orEmpty()
        )
    }

    fun dismissSheet() {
        val current = _state.value
        val sheet = current.sheet ?: return
        stabilizer.handled(sheet.fingerprint, System.currentTimeMillis())
        lastResult = null
        _state.value = current.copy(sheet = null)
    }

    private fun addLetter(letter: LetterRecord, fingerprint: String) {
        val current = _state.value
        val stack = (current.stack ?: newStack()).let { it.copy(letters = it.letters + letter) }
        stabilizer.handled(fingerprint, System.currentTimeMillis())
        lastResult = null
        feedback.confirmed(current.settings.vibrateOnMatch)
        _state.value = current.copy(stack = stack, sheet = null)
    }

    // ---------------------------------------------------------------- stack editing

    fun deleteLetter(id: String) {
        val current = _state.value
        val stack = current.stack ?: return
        val updated = stack.copy(letters = stack.letters.filterNot { it.id == id })
        _state.value = current.copy(stack = updated, labelIndex = firstUnlabeled(updated))
    }

    fun openSearch(letterId: String? = null) {
        val current = _state.value
        searchReturnScreen = current.screen
        _state.value = current.copy(
            screen = Screen.SEARCH,
            searchTargetLetterId = letterId,
            searchQuery = "",
            searchResults = emptyList()
        )
    }

    fun onSearchQuery(query: String) {
        val current = _state.value
        val activeIndex = index
        val results = if (activeIndex == null || query.isBlank()) {
            emptyList()
        } else {
            QuickSearch.search(query, activeIndex, current.settings.includeMovedOut)
        }
        _state.value = current.copy(searchQuery = query, searchResults = results)
    }

    fun pickSearchResult(resident: Resident) {
        val current = _state.value
        val targetId = current.searchTargetLetterId

        if (targetId != null) {
            updateLetter(targetId) {
                it.copy(
                    residentIds = listOf(resident.id),
                    personName = resident.displayName,
                    room = resident.room,
                    status = LetterStatus.MANUAL,
                    manuallyCorrected = true
                )
            }
            _state.value = _state.value.copy(screen = searchReturnScreen, searchTargetLetterId = null)
            return
        }

        val sheet = current.sheet
        addLetter(
            LetterRecord(
                id = newLetterId(),
                scannedAt = System.currentTimeMillis(),
                ocrText = sheet?.readLine ?: sheet?.rawText.orEmpty(),
                residentIds = listOf(resident.id),
                personName = resident.displayName,
                room = resident.room,
                confidence = 100,
                status = LetterStatus.MANUAL,
                manuallyCorrected = true
            ),
            sheet?.fingerprint.orEmpty()
        )
        // Stay in text search: typing the next name is the whole point of this mode (bad light,
        // a run of tricky envelopes). The back arrow is the way back to the camera.
        stabilizer.reset()
        stayInSearchAfterAdd("${resident.displayName} → ${resident.room}")
    }

    /**
     * After committing a letter from the search screen, clear the field and confirm quietly, so
     * the intern can go straight into the next name without the camera reopening between each.
     */
    private fun stayInSearchAfterAdd(added: String) {
        val letters = _state.value.stack?.letters?.size ?: 0
        _state.value = _state.value.copy(
            screen = Screen.SEARCH,
            searchTargetLetterId = null,
            searchQuery = "",
            searchResults = emptyList(),
            message = "$added · Stapel: $letters"
        )
    }

    /**
     * Records a name that is not in the list at all, so an unresolved letter is at least
     * identifiable afterwards. A blank name simply marks the letter unknown.
     */
    fun acceptFreeText(rawName: String) {
        val current = _state.value
        val name = rawName.trim().takeIf { it.isNotBlank() }
        val targetId = current.searchTargetLetterId
        if (targetId != null) {
            updateLetter(targetId) {
                it.copy(
                    personName = name,
                    residentIds = emptyList(),
                    status = LetterStatus.UNKNOWN,
                    room = null,
                    manuallyCorrected = true
                )
            }
            _state.value = _state.value.copy(screen = searchReturnScreen, searchTargetLetterId = null)
            return
        }
        val sheet = current.sheet
        addLetter(
            LetterRecord(
                id = newLetterId(),
                scannedAt = System.currentTimeMillis(),
                ocrText = sheet?.readLine ?: sheet?.rawText.orEmpty(),
                personName = name,
                status = LetterStatus.UNKNOWN,
                manuallyCorrected = true
            ),
            sheet?.fingerprint.orEmpty()
        )
        stabilizer.reset()
        stayInSearchAfterAdd(name?.let { "„$it" + "“ (unbekannt)" } ?: "Unbekannt")
    }

    fun markLetterUnknown(letterId: String) {
        updateLetter(letterId) {
            it.copy(residentIds = emptyList(), room = null, status = LetterStatus.UNKNOWN)
        }
    }

    private fun updateLetter(id: String, transform: (LetterRecord) -> LetterRecord) {
        val current = _state.value
        val stack = current.stack ?: return
        val updated = stack.copy(
            letters = stack.letters.map { if (it.id == id) transform(it) else it }
        )
        _state.value = current.copy(stack = updated, labelIndex = firstUnlabeled(updated))
    }

    // ---------------------------------------------------------------- labelling

    fun startLabelling() {
        val current = _state.value
        val stack = current.stack ?: return
        _state.value = current.copy(
            screen = Screen.LABEL,
            labelIndex = firstUnlabeled(stack)
        )
    }

    fun toggleLabelListMode() {
        _state.value = _state.value.copy(labelListMode = !_state.value.labelListMode)
    }

    /** Marks the letter currently shown as written and moves to the next one in the pile. */
    fun markLabelled() {
        val current = _state.value
        val letter = current.currentLabel ?: return
        setLabelled(letter.id, true)
    }

    fun setLabelled(letterId: String, labelled: Boolean) {
        val current = _state.value
        val stack = current.stack ?: return
        val updated = stack.copy(
            letters = stack.letters.map { if (it.id == letterId) it.copy(labeled = labelled) else it }
        )
        val nextIndex = firstUnlabeled(updated)

        if (updated.letters.all { it.labeled }) {
            finishStack(updated)
        } else {
            _state.value = current.copy(stack = updated, labelIndex = nextIndex)
        }
    }

    private fun finishStack(stack: StackSession) {
        // The finished stack is held in memory only for the summary screen; nothing about it is
        // written to disk, so it is gone the moment the user starts a new one or closes the app.
        val finished = stack.copy(finishedAt = System.currentTimeMillis())
        _state.value = _state.value.copy(
            screen = Screen.DONE,
            stack = null,
            finished = finished,
            labelIndex = 0
        )
    }

    fun startNewStack() {
        val stack = newStack()
        stabilizer.reset()
        lastResult = null
        _state.value = _state.value.copy(
            screen = Screen.SCAN,
            stack = stack,
            finished = null,
            sheet = null,
            labelIndex = 0,
            reviewMode = false
        )
    }

    fun reviewFinishedStack() {
        val finished = _state.value.finished ?: return
        _state.value = _state.value.copy(screen = Screen.STACK, stack = finished, reviewMode = true)
    }

    // ---------------------------------------------------------------- settings

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val updated = transform(_state.value.settings)
        storage.saveSettings(updated)
        _state.value = _state.value.copy(settings = updated)
    }

    // ---------------------------------------------------------------- helpers

    private fun newStack() = StackSession(
        id = "s${System.currentTimeMillis()}",
        startedAt = System.currentTimeMillis()
    )

    private var letterCounter = 0
    private fun newLetterId(): String = "l${System.currentTimeMillis()}_${letterCounter++}"

    /**
     * Where the labelling pointer belongs: the first letter in the reversed queue that has not
     * been written yet. Deriving it from the letters rather than storing a separate index keeps
     * it correct however the stack is edited.
     */
    private fun firstUnlabeled(stack: StackSession?): Int {
        val queue = stack?.labellingOrder ?: return 0
        val index = queue.indexOfFirst { !it.labeled }
        return if (index < 0) 0 else index
    }
}
