package de.briefsortierung.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.briefsortierung.app.data.LetterRecord
import de.briefsortierung.app.data.StackSession
import de.briefsortierung.app.ui.components.OutlinedPillButton
import de.briefsortierung.app.ui.components.PillButton
import de.briefsortierung.app.ui.components.RoomNumber
import de.briefsortierung.app.ui.components.ScreenHeader
import de.briefsortierung.app.ui.theme.Tokens

/**
 * B3 — everything scanned so far, newest first.
 *
 * This is where mistakes get collected rather than blocking the scan loop. Anything the camera
 * could not resolve is parked here in red, and the user deals with all of them at once when the
 * pile is done — which is much faster than stopping to think in the middle of a rhythm.
 */
@Composable
fun StackScreen(
    stack: StackSession,
    reviewMode: Boolean,
    onBack: () -> Unit,
    onCorrect: (LetterRecord) -> Unit,
    onDelete: (LetterRecord) -> Unit,
    onContinueScanning: () -> Unit,
    onStartLabelling: () -> Unit
) {
    val letters = stack.letters.reversed()
    val open = stack.openCount

    Column(modifier = Modifier.fillMaxSize().background(Tokens.Surface)) {
        ScreenHeader(
            title = if (reviewMode) "Stapel (abgeschlossen)" else "Stapel",
            subtitle = "${stack.letters.size} ${if (stack.letters.size == 1) "Brief" else "Briefe"} · " +
                "$open ohne Treffer",
            onBack = onBack
        )

        Text(
            text = if (reviewMode) {
                "Neueste zuerst."
            } else {
                "Neueste zuerst — Antippen zum Korrigieren."
            },
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
            fontSize = 12.sp,
            color = Tokens.OnSurfaceVariant
        )

        if (letters.isEmpty()) {
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Noch keine Briefe gescannt.", color = Tokens.OnSurfaceVariant, fontSize = 15.sp)
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(letters, key = { it.id }) { letter ->
                    LetterRow(
                        letter = letter,
                        readOnly = reviewMode,
                        onCorrect = { onCorrect(letter) },
                        onDelete = { onDelete(letter) }
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (reviewMode) {
                PillButton("Zurück", onBack, height = 56)
            } else {
                OutlinedPillButton(
                    text = "Weiter scannen",
                    onClick = onContinueScanning,
                    height = 56,
                    modifier = Modifier.width(150.dp)
                )
                PillButton(
                    text = if (open > 0) "Beschriften ($open offen)" else "Beschriften",
                    onClick = onStartLabelling,
                    height = 56,
                    enabled = stack.letters.isNotEmpty(),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun LetterRow(
    letter: LetterRecord,
    readOnly: Boolean,
    onCorrect: () -> Unit,
    onDelete: () -> Unit
) {
    val unresolved = !letter.isResolved
    val background = if (unresolved) Tokens.ErrorContainer else Tokens.SurfaceVariant

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(background)
            .then(if (readOnly) Modifier else Modifier.clickable(onClick = onCorrect))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        RoomNumber(
            room = letter.room,
            size = 22,
            color = if (unresolved) Tokens.OnErrorContainer else Tokens.OnSurface,
            modifier = Modifier.width(92.dp)
        )

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = letter.personName ?: if (unresolved) "Kein Treffer" else "—",
                fontSize = 15.sp,
                color = if (unresolved) Tokens.OnErrorContainer else Tokens.OnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (unresolved && letter.ocrText.isNotBlank()) {
                Text(
                    text = "„${letter.ocrText.lineSequence().firstOrNull().orEmpty()}“",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    color = Tokens.ErrorSoft,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else if (letter.manuallyCorrected) {
                Text("manuell gewählt", fontSize = 11.sp, color = Tokens.Primary)
            }
        }

        if (unresolved && !readOnly) {
            Text(
                text = "Suchen",
                modifier = Modifier.clickable(onClick = onCorrect).padding(4.dp),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = Tokens.Error
            )
        } else {
            Text(
                text = "${letter.confidence} %",
                fontSize = 12.sp,
                color = Tokens.OnSurfaceVariant
            )
        }

        if (!readOnly) {
            Text(
                text = "✕",
                modifier = Modifier.clickable(onClick = onDelete).padding(start = 6.dp, top = 4.dp, bottom = 4.dp),
                fontSize = 15.sp,
                color = Tokens.OnSurfaceVariant
            )
        }
    }
}
