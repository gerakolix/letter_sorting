package de.briefsortierung.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import de.briefsortierung.app.match.MatchCandidate
import de.briefsortierung.app.match.OcrLine
import de.briefsortierung.app.scan.OcrAnalyzer
import de.briefsortierung.app.ui.components.OutlinedPillButton
import de.briefsortierung.app.ui.components.PillButton
import de.briefsortierung.app.ui.components.RoomNumber
import de.briefsortierung.app.ui.theme.Tokens
import de.briefsortierung.app.vm.CandidateSheet
import java.util.concurrent.Executors

/**
 * B2 — scanning and matching on one screen.
 *
 * The camera never stops. A letter is presented, the phone buzzes, one tap commits it, and the
 * next letter can go straight in front of the lens. There is no shutter button and no
 * confirmation screen, because at a hundred letters a morning every extra tap is a minute.
 */
@Composable
fun ScanScreen(
    letterCount: Int,
    sheet: CandidateSheet?,
    onFrame: (List<OcrLine>) -> Unit,
    onSelect: (Int) -> Unit,
    onAccept: () -> Unit,
    onSearch: () -> Unit,
    onUnknown: () -> Unit,
    onForceNow: () -> Unit,
    onCancel: () -> Unit,
    onOpenStack: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasPermission = granted }

    LaunchedEffect(Unit) {
        if (!hasPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    Column(modifier = Modifier.fillMaxSize().background(Tokens.CameraBackground)) {

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (hasPermission) {
                CameraFeed(onLines = onFrame, modifier = Modifier.fillMaxSize())
            } else {
                PermissionPrompt { permissionLauncher.launch(Manifest.permission.CAMERA) }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .height(32.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.Black.copy(alpha = 0.5f))
                        .clickable(onClick = onOpenStack),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Stapel: $letterCount ${if (letterCount == 1) "Brief" else "Briefe"}",
                        modifier = Modifier.padding(horizontal = 14.dp),
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.Black.copy(alpha = 0.5f))
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center
                ) {
                    Text("✕", color = Color.White, fontSize = 15.sp)
                }
            }

            if (hasPermission && sheet == null) {
                AddressGuide(modifier = Modifier.align(Alignment.Center))
            }
        }

        if (sheet == null) {
            IdleBar(
                onOpenStack = onOpenStack,
                onSearch = onSearch,
                onForceNow = onForceNow,
                letterCount = letterCount
            )
        } else {
            CandidateSheetPanel(
                sheet = sheet,
                onSelect = onSelect,
                onAccept = onAccept,
                onSearch = onSearch,
                onUnknown = onUnknown,
                onCancel = onCancel
            )
        }
    }
}

/**
 * The guide rectangle. It is a hint about where the address reads best, not a crop — the
 * recogniser sees the whole frame, so a letter held slightly off never simply fails to scan.
 */
@Composable
private fun AddressGuide(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp)
            .height(150.dp)
            .border(2.dp, Tokens.ScanFrame, RoundedCornerShape(12.dp))
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text("Adresse hierhin halten", color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp)
        Spacer(Modifier.height(6.dp))
        Text(
            "Herrn",
            color = Color.White.copy(alpha = 0.4f),
            fontFamily = FontFamily.Monospace,
            fontSize = 13.sp
        )
        Text(
            "Max Mueller",
            color = Tokens.ScanFrame,
            fontFamily = FontFamily.Monospace,
            fontSize = 17.sp
        )
    }
}

@Composable
private fun PermissionPrompt(onRequest: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text("Kamera nicht freigegeben", color = Color.White, fontSize = 20.sp)
        Spacer(Modifier.height(8.dp))
        Text(
            "Zum Scannen der Briefe braucht die App Zugriff auf die Kamera. " +
                "Es werden keine Bilder gespeichert oder gesendet.",
            color = Color.White.copy(alpha = 0.7f),
            fontSize = 15.sp
        )
        Spacer(Modifier.height(20.dp))
        PillButton("Kamera freigeben", onRequest, height = 48, fontSize = 15)
    }
}

@Composable
private fun IdleBar(
    letterCount: Int,
    onOpenStack: () -> Unit,
    onSearch: () -> Unit,
    onForceNow: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Tokens.Surface, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
            .padding(horizontal = 12.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Forces a decision on the current frame instead of waiting for the recogniser to grow
        // more certain — useful when confidence is hovering just under the bar.
        PillButton(
            text = "Jetzt erkennen",
            onClick = onForceNow,
            height = 52,
            background = Tokens.SurfaceVariantStrong,
            contentColor = Tokens.OnSurface,
            fontSize = 16
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedPillButton(
                text = "Stapel ($letterCount)",
                onClick = onOpenStack,
                modifier = Modifier.weight(1f)
            )
            OutlinedPillButton(
                text = "Manuell suchen",
                onClick = onSearch,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/**
 * The candidate sheet. The best match is preselected and the accept button carries its room
 * number, so the common case is a single tap without reading anything but the name. Tapping an
 * alternative moves the selection and relabels the button.
 */
@Composable
private fun CandidateSheetPanel(
    sheet: CandidateSheet,
    onSelect: (Int) -> Unit,
    onAccept: () -> Unit,
    onSearch: () -> Unit,
    onUnknown: () -> Unit,
    onCancel: () -> Unit
) {
    // Collapsed, the sheet shows only the confident rows (never more than three) so the common
    // case reads at a glance. Swiping up — or tapping the handle — reveals the rest, including
    // the guesses that fell below the confidence bar. State is keyed to the envelope so the next
    // letter starts collapsed again.
    var expanded by remember(sheet.fingerprint) { mutableStateOf(false) }
    val dragState = rememberDraggableState { delta ->
        if (delta < -6f) expanded = true else if (delta > 6f) expanded = false
    }

    val confidentCount = sheet.candidates.count { it.confidence >= sheet.threshold }
    val collapsedCount = confidentCount.coerceIn(1, 3)
    val hiddenCount = sheet.candidates.size - collapsedCount
    val shown = if (expanded) sheet.candidates else sheet.candidates.take(collapsedCount)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Tokens.Surface, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
            .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 20.dp)
    ) {
        // The grab handle doubles as the drag target and a close button on the right.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .draggable(dragState, Orientation.Vertical)
                .clickable(enabled = !sheet.isEmpty && hiddenCount > 0) { expanded = !expanded }
                .padding(vertical = 6.dp)
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(width = 32.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Tokens.TrackInactive)
            )
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .size(30.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(Tokens.SurfaceVariant)
                    .clickable(onClick = onCancel),
                contentAlignment = Alignment.Center
            ) {
                Text("✕", color = Tokens.OnSurfaceVariant, fontSize = 14.sp)
            }
        }
        Spacer(Modifier.height(6.dp))

        if (sheet.isEmpty) {
            NoMatchPanel(sheet)
        } else {
            Column(
                modifier = Modifier
                    .heightIn(max = 340.dp)
                    .then(if (expanded) Modifier.verticalScroll(rememberScrollState()) else Modifier),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                shown.forEachIndexed { position, candidate ->
                    CandidateRow(
                        candidate = candidate,
                        selected = position == sheet.selectedIndex,
                        primary = position == 0,
                        dimmed = candidate.confidence < sheet.threshold,
                        onClick = { onSelect(position) }
                    )
                }
            }
            if (!expanded && hiddenCount > 0) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "↑ $hiddenCount weitere ${if (hiddenCount == 1) "Vorschlag" else "Vorschläge"}",
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .clickable { expanded = true },
                    color = Tokens.OnSurfaceVariant,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            Spacer(Modifier.height(14.dp))
            PillButton(
                text = "Übernehmen · ${sheet.selected?.room.orEmpty()}",
                onClick = onAccept,
                height = 56
            )
        }

        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedPillButton("Suchen", onSearch, modifier = Modifier.weight(1f))
            OutlinedPillButton(
                "Unbekannt",
                onUnknown,
                modifier = Modifier.weight(1f),
                contentColor = Tokens.OnSurfaceVariant
            )
        }
    }
}

@Composable
private fun NoMatchPanel(sheet: CandidateSheet) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Tokens.ErrorContainer)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text("Kein sicherer Treffer", fontSize = 18.sp, color = Tokens.OnErrorContainer)
        Text(
            text = sheet.readLine?.let { "„$it“" } ?: "Kein Name erkannt",
            fontFamily = FontFamily.Monospace,
            fontSize = 13.sp,
            color = Tokens.ErrorSoft,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            "Über „Suchen“ die ersten Buchstaben eingeben — Nachname, Leerzeichen, Vorname.",
            fontSize = 12.sp,
            color = Tokens.ErrorSoft
        )
    }
}

@Composable
private fun CandidateRow(
    candidate: MatchCandidate,
    selected: Boolean,
    primary: Boolean,
    dimmed: Boolean,
    onClick: () -> Unit
) {
    val background = if (primary) Tokens.Primary else Tokens.SurfaceVariant
    val content = if (primary) Tokens.OnPrimary else Tokens.OnSurface
    val secondary = if (primary) Tokens.OnPrimary.copy(alpha = 0.9f) else Tokens.OnSurfaceVariant

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .alpha(if (dimmed) 0.55f else 1f)
            .background(background)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = if (primary) 14.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        RadioDot(selected = selected, color = if (primary) Tokens.OnPrimary else Tokens.Outline)

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = candidate.displayName,
                color = content,
                fontSize = if (primary) 22.sp else 18.sp,
                lineHeight = if (primary) 26.sp else 22.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "${candidate.confidence} %",
                    color = secondary,
                    fontSize = if (primary) 16.sp else 15.sp,
                    fontWeight = FontWeight.Medium
                )
                if (candidate.movedOut) {
                    Text(
                        text = "ausgezogen",
                        color = if (primary) Tokens.OnPrimary.copy(alpha = 0.9f) else Tokens.Error,
                        fontSize = if (primary) 16.sp else 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        RoomNumber(
            room = candidate.room,
            size = if (primary) 28 else 22,
            color = content
        )
    }
}

@Composable
private fun RadioDot(selected: Boolean, color: Color) {
    Box(
        modifier = Modifier
            .size(22.dp)
            .border(2.dp, color, RoundedCornerShape(11.dp)),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(color)
            )
        }
    }
}

/**
 * Binds CameraX to the composition. Analysis runs on its own single-thread executor so text
 * recognition never competes with the preview for the main thread.
 */
@Composable
private fun CameraFeed(onLines: (List<OcrLine>) -> Unit, modifier: Modifier = Modifier) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnLines by rememberUpdatedState(onLines)
    val executor = remember { Executors.newSingleThreadExecutor() }
    val analyzer = remember { OcrAnalyzer { lines -> currentOnLines(lines) } }
    val boundProvider = remember { arrayOfNulls<ProcessCameraProvider>(1) }
    val disposed = remember { booleanArrayOf(false) }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            val previewView = PreviewView(context).apply {
                scaleType = PreviewView.ScaleType.FILL_CENTER
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            }
            val providerFuture = ProcessCameraProvider.getInstance(context)
            providerFuture.addListener({
                runCatching {
                    val provider = providerFuture.get()
                    boundProvider[0] = provider
                    // The provider future can resolve after the user has already left this
                    // screen. Binding then would leave the camera running for the rest of the
                    // session, because nothing else is going to unbind it.
                    if (disposed[0]) return@runCatching
                    val preview = Preview.Builder().build().apply {
                        setSurfaceProvider(previewView.surfaceProvider)
                    }
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .apply { setAnalyzer(executor, analyzer) }

                    provider.unbindAll()
                    provider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis
                    )
                }
            }, ContextCompat.getMainExecutor(context))
            previewView
        }
    )

    DisposableEffect(Unit) {
        onDispose {
            // Leaving the scan screen must actually release the camera. The activity lifecycle
            // alone would keep it bound, which drains the battery through a whole mail round.
            disposed[0] = true
            runCatching { boundProvider[0]?.unbindAll() }
            analyzer.close()
            executor.shutdown()
        }
    }
}
