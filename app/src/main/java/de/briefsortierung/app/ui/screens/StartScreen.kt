package de.briefsortierung.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.briefsortierung.app.data.ListMeta
import de.briefsortierung.app.match.Resident
import de.briefsortierung.app.ui.components.PillButton
import de.briefsortierung.app.ui.components.TextLinkButton
import de.briefsortierung.app.ui.theme.Tokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val dateFormat = SimpleDateFormat("dd.MM.yyyy", Locale.GERMANY)

/**
 * B1 — the home screen.
 *
 * The resident list is presented as a *state* the app is in, not as a setup step to complete:
 * on a normal morning the intern opens the app and taps straight through to scanning, and the
 * file card is there to reassure them the right list is loaded, not to ask them anything.
 */
@Composable
fun StartScreen(
    meta: ListMeta?,
    residentCount: Int,
    preview: List<Resident>,
    busy: Boolean,
    onPickFile: () -> Unit,
    onScan: () -> Unit,
    onSettings: () -> Unit,
    onHistory: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().background(Tokens.Surface)) {

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Tokens.Primary)
                .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("Briefsortierung", color = Tokens.OnPrimary, fontSize = 28.sp, lineHeight = 34.sp)
            Text(
                text = if (residentCount > 0) "Offline · $residentCount Personen geladen" else "Offline · keine Liste geladen",
                color = Tokens.OnPrimary.copy(alpha = 0.85f),
                fontSize = 14.sp
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (meta == null || residentCount == 0) {
                UploadCard(busy = busy, onPickFile = onPickFile)
            } else {
                LoadedFileCard(meta = meta, onReplace = onPickFile)
                PreviewCard(preview)
                if (meta.issues.isNotEmpty()) IssuesCard(meta.issues)
            }
        }

        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PillButton(
                text = "Stapel scannen",
                onClick = onScan,
                height = 64,
                fontSize = 19,
                enabled = residentCount > 0 && !busy
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextLinkButton("Einstellungen", onSettings, modifier = Modifier.weight(1f))
                TextLinkButton(
                    "Verlauf",
                    onHistory,
                    modifier = Modifier.weight(1f),
                    color = Tokens.OnSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun LoadedFileCard(meta: ListMeta, onReplace: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Tokens.SurfaceVariant)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Tokens.PrimaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (meta.fileName.lowercase().endsWith(".csv")) "CSV" else "XLS",
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                color = Tokens.OnSurface
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(meta.fileName, fontSize = 16.sp, color = Tokens.OnSurface)
            Text(
                text = "${dateFormat.format(Date(meta.importedAt))} · ${meta.personCount} Personen, " +
                    "${meta.issues.size} ${if (meta.issues.size == 1) "Hinweis" else "Hinweise"}",
                fontSize = 12.sp,
                color = if (meta.issues.isEmpty()) Tokens.OnSurfaceVariant else Tokens.Error
            )
        }
        Text(
            text = "Neu",
            modifier = Modifier.clickable(onClick = onReplace).padding(8.dp),
            color = Tokens.Primary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

/** First-run state: the same card slot, but asking for a file instead of describing one. */
@Composable
private fun UploadCard(busy: Boolean, onPickFile: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, Tokens.OutlineSoft, RoundedCornerShape(16.dp))
            .clickable(enabled = !busy, onClick = onPickFile)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = if (busy) "Datei wird gelesen …" else "Noch keine Bewohnerliste",
            fontSize = 16.sp,
            color = Tokens.OnSurface
        )
        Text(
            text = "Excel-Datei (.xlsx) oder CSV mit den Spalten Raum, Nachname, Vorname. " +
                "Die Datei bleibt auf diesem Gerät.",
            fontSize = 13.sp,
            color = Tokens.OnSurfaceVariant
        )
        Spacer(Modifier.height(4.dp))
        PillButton(
            text = "Datei auswählen",
            onClick = onPickFile,
            height = 48,
            fontSize = 15,
            enabled = !busy
        )
    }
}

@Composable
private fun PreviewCard(preview: List<Resident>) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, Tokens.OutlineSoft, RoundedCornerShape(16.dp))
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Vorschau", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Tokens.OnSurface)

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PreviewRow("Raum", "Person", "Status", header = true)
            preview.forEach { resident ->
                PreviewRow(
                    resident.room,
                    resident.listName,
                    if (resident.movedOut) "ausgez." else "aktiv",
                    statusIsError = resident.movedOut
                )
            }
        }

        Text(
            text = "Spalte Schreibweisen optional: Varianten mit Semikolon trennen (Mueller; Muller).",
            fontSize = 12.sp,
            color = Tokens.OnSurfaceVariant
        )
    }
}

@Composable
private fun PreviewRow(
    room: String,
    person: String,
    status: String,
    header: Boolean = false,
    statusIsError: Boolean = false
) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            room,
            modifier = Modifier.width(58.dp),
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            fontWeight = if (header) FontWeight.Medium else FontWeight.Normal,
            color = if (header) Tokens.OnSurface else Tokens.OnSurfaceVariant
        )
        Text(
            person,
            modifier = Modifier.weight(1f),
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            fontWeight = if (header) FontWeight.Medium else FontWeight.Normal,
            color = if (header) Tokens.OnSurface else Tokens.OnSurfaceVariant
        )
        Text(
            status,
            modifier = Modifier.width(74.dp),
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            fontWeight = if (header) FontWeight.Medium else FontWeight.Normal,
            color = when {
                header -> Tokens.OnSurface
                statusIsError -> Tokens.Error
                else -> Tokens.OnSurfaceVariant
            }
        )
    }
}

/**
 * Anything the parser could not use is shown here rather than swallowed. A list with three
 * unreadable rows is still usable, but the person maintaining it should know which rows.
 */
@Composable
private fun IssuesCard(issues: List<String>) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Tokens.ErrorContainer)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = if (issues.size == 1) "1 Hinweis zur Datei" else "${issues.size} Hinweise zur Datei",
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = Tokens.OnErrorContainer
        )
        issues.take(6).forEach {
            Text(it, fontSize = 12.sp, lineHeight = 17.sp, color = Tokens.ErrorSoft)
        }
        if (issues.size > 6) {
            Text("… und ${issues.size - 6} weitere.", fontSize = 12.sp, color = Tokens.ErrorSoft)
        }
    }
}
