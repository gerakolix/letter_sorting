package de.briefsortierung.app.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.briefsortierung.app.data.StackSession
import de.briefsortierung.app.ui.components.PillButton
import de.briefsortierung.app.ui.components.TextLinkButton
import de.briefsortierung.app.ui.theme.Tokens

/**
 * B5 — the stack is done.
 *
 * The summary is specific about the letters that could not be assigned, because those are the
 * ones that need a human decision afterwards and they are easy to forget once the pile is gone.
 */
@Composable
fun DoneScreen(
    stack: StackSession,
    onNewStack: () -> Unit,
    onReview: () -> Unit
) {
    val total = stack.letters.size
    val resolved = stack.resolvedCount
    val open = stack.openCount
    val elapsed = ((stack.finishedAt ?: stack.startedAt) - stack.startedAt).coerceAtLeast(0)
    val minutes = elapsed / 60_000
    val seconds = (elapsed / 1000) % 60

    Column(modifier = Modifier.fillMaxSize().background(Tokens.Surface)) {
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .clip(RoundedCornerShape(44.dp))
                    .background(Tokens.PrimaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Text("✓", fontSize = 40.sp, color = Color(0xFF00201C))
            }
            Spacer(Modifier.height(20.dp))
            Text("Stapel fertig", fontSize = 28.sp, lineHeight = 34.sp, color = Tokens.OnSurface)
            Spacer(Modifier.height(20.dp))
            Text(
                text = summary(total, open),
                fontSize = 16.sp,
                lineHeight = 22.sp,
                textAlign = TextAlign.Center,
                color = Tokens.OnSurfaceVariant
            )
            Spacer(Modifier.height(28.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                Stat(resolved.toString(), "zugeordnet", Tokens.Primary)
                Stat(open.toString(), "offen", if (open > 0) Tokens.Error else Tokens.OnSurfaceVariant)
                Stat("$minutes:${seconds.toString().padStart(2, '0')}", "Minuten", Tokens.OnSurface)
            }
        }

        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PillButton("Neuen Stapel starten", onNewStack, height = 56)
            TextLinkButton("Stapel noch einmal ansehen", onReview)
        }
    }
}

private fun summary(total: Int, open: Int): String {
    val letters = if (total == 1) "1 Brief" else "$total Briefe"
    return when (open) {
        0 -> "$letters beschriftet. Alle konnten einem Raum zugeordnet werden."
        1 -> "$letters bearbeitet, davon 1 ohne Treffer. Dieser Brief wurde beiseite gelegt " +
            "und braucht eine manuelle Zuordnung."
        else -> "$letters bearbeitet, davon $open ohne Treffer. Diese Briefe wurden beiseite " +
            "gelegt und brauchen eine manuelle Zuordnung."
    }
}

@Composable
private fun Stat(value: String, label: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Medium,
            fontSize = 32.sp,
            color = color
        )
        Spacer(Modifier.height(2.dp))
        Text(label, fontSize = 12.sp, color = Tokens.OnSurfaceVariant)
    }
}
