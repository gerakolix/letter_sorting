package de.briefsortierung.app

import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.briefsortierung.app.ui.screens.DoneScreen
import de.briefsortierung.app.ui.screens.HistoryScreen
import de.briefsortierung.app.ui.screens.LabelScreen
import de.briefsortierung.app.ui.screens.ScanScreen
import de.briefsortierung.app.ui.screens.SearchScreen
import de.briefsortierung.app.ui.screens.SettingsScreen
import de.briefsortierung.app.ui.screens.StackScreen
import de.briefsortierung.app.ui.screens.StartScreen
import de.briefsortierung.app.ui.theme.Tokens
import de.briefsortierung.app.vm.AppViewModel
import de.briefsortierung.app.vm.Screen

/**
 * The whole navigation graph, as a `when` over one enum.
 *
 * A navigation library would add a dependency and a second source of truth for where the user
 * is. With seven screens and a linear flow, the state the view model already holds is enough,
 * and it keeps "which screen" in the same place as "which letter is being labelled".
 */
@Composable
fun AppRoot() {
    val viewModel: AppViewModel = viewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHost = remember { SnackbarHostState() }

    val filePicker = rememberLauncherForActivityResult(
        // Deliberately unfiltered: cloud providers routinely hand back spreadsheets labelled
        // application/octet-stream, and a strict MIME filter greys out the very file the user
        // is trying to pick. The format is detected from the content instead.
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(viewModel::importList) }

    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        snackbarHost.showSnackbar(message)
        viewModel.dismissMessage()
    }

    BackHandler(enabled = state.screen != Screen.START) { viewModel.back() }

    // Screens paint their own headers, so the strip behind the status bar has to follow
    // whichever one is showing — teal on the start and labelling screens, black over the
    // camera, and the light surface everywhere else.
    val statusBarColor = when (state.screen) {
        Screen.START, Screen.LABEL -> Tokens.Primary
        Screen.SCAN -> Tokens.CameraBackground
        else -> Tokens.Surface
    }
    val lightStatusBarIcons = statusBarColor != Tokens.Surface

    val context = LocalContext.current
    LaunchedEffect(lightStatusBarIcons) {
        val activity = context as? ComponentActivity ?: return@LaunchedEffect
        activity.enableEdgeToEdge(
            statusBarStyle = if (lightStatusBarIcons) {
                SystemBarStyle.dark(AndroidColor.TRANSPARENT)
            } else {
                SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
            }
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHost) },
        containerColor = Tokens.Surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Tokens.Surface)
                // Going edge to edge switches off the manifest's adjustResize, so the keyboard
                // no longer shrinks the window — it arrives as an inset the app has to consume.
                // Without this the search screen's buttons sit behind the keyboard, and the
                // search screen is the one place the keyboard is always up. union() takes the
                // larger of the two per side, so the navigation bar is not counted twice.
                .windowInsetsPadding(
                    WindowInsets.systemBars.only(WindowInsetsSides.Bottom).union(WindowInsets.ime)
                )
        ) {
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsTopHeight(WindowInsets.statusBars)
                    .background(statusBarColor)
            )
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (state.screen) {
                    Screen.START -> StartScreen(
                        meta = state.listMeta,
                        residentCount = state.residentCount,
                        preview = state.preview,
                        busy = state.busy,
                        onPickFile = { filePicker.launch(arrayOf("*/*")) },
                        onScan = viewModel::startScanning,
                        onSettings = { viewModel.go(Screen.SETTINGS) },
                        onHistory = { viewModel.go(Screen.HISTORY) }
                    )

                    Screen.SCAN -> ScanScreen(
                        letterCount = state.stack?.letters?.size ?: 0,
                        sheet = state.sheet,
                        onFrame = viewModel::onFrame,
                        onSelect = viewModel::selectCandidate,
                        onAccept = viewModel::acceptSelected,
                        onSearch = { viewModel.openSearch() },
                        onUnknown = viewModel::markUnknown,
                        onForceNow = viewModel::forceMatchNow,
                        onCancel = viewModel::dismissSheet,
                        onOpenStack = { viewModel.go(Screen.STACK) },
                        onBack = viewModel::back
                    )

                    Screen.STACK -> {
                        val stack = state.stack
                        if (stack == null) {
                            // Defensive only: navigation is a side effect, so it must not run
                            // during composition.
                            LaunchedEffect(Unit) { viewModel.go(Screen.START) }
                        } else {
                            StackScreen(
                                stack = stack,
                                reviewMode = state.reviewMode,
                                onBack = viewModel::back,
                                onCorrect = { viewModel.openSearch(it.id) },
                                onDelete = { viewModel.deleteLetter(it.id) },
                                onContinueScanning = { viewModel.go(Screen.SCAN) },
                                onStartLabelling = viewModel::startLabelling
                            )
                        }
                    }

                    Screen.SEARCH -> SearchScreen(
                        query = state.searchQuery,
                        results = state.searchResults,
                        totalPeople = state.residentCount,
                        correctingExisting = state.searchTargetLetterId != null,
                        onQueryChange = viewModel::onSearchQuery,
                        onPick = viewModel::pickSearchResult,
                        onFreeText = viewModel::acceptFreeText,
                        onBack = viewModel::back
                    )

                    Screen.LABEL -> LabelScreen(
                        queue = state.labelQueue,
                        currentIndex = state.labelIndex,
                        listMode = state.labelListMode,
                        onToggleMode = viewModel::toggleLabelListMode,
                        onWritten = viewModel::markLabelled,
                        onSetLabelled = viewModel::setLabelled,
                        onBack = viewModel::back
                    )

                    Screen.DONE -> {
                        val finished = state.finished
                        if (finished == null) {
                            LaunchedEffect(Unit) { viewModel.go(Screen.START) }
                        } else {
                            DoneScreen(
                                stack = finished,
                                onNewStack = viewModel::startNewStack,
                                onReview = viewModel::reviewFinishedStack
                            )
                        }
                    }

                    Screen.SETTINGS -> SettingsScreen(
                        settings = state.settings,
                        meta = state.listMeta,
                        personCount = state.residentCount,
                        onChange = viewModel::updateSettings,
                        onReplaceList = { filePicker.launch(arrayOf("*/*")) },
                        onBack = viewModel::back
                    )

                    Screen.HISTORY -> HistoryScreen(
                        entries = state.history,
                        onClear = viewModel::clearHistory,
                        onBack = viewModel::back
                    )
                }
            }
        }
    }
}
