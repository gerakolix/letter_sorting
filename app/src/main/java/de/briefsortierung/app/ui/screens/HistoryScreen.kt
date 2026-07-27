package de.briefsortierung.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.briefsortierung.app.data.HistoryEntry
import de.briefsortierung.app.ui.components.OutlinedPillButton
import de.briefsortierung.app.ui.components.ScreenHeader
import de.briefsortierung.app.ui.theme.Tokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val historyFormat = SimpleDateFormat("dd.MM.yyyy · HH:mm", Locale.GERMANY)

/**
 * Finished stacks, newest first. Kept on the device only — useful for "was Tuesday's post
 * actually delivered?" and for spotting a day where an unusual number of letters went
 * unmatched, which usually means the resident list has fallen behind.
 */
@Composable
fun HistoryScreen(
    entries: List<HistoryEntry>,
    onClear: () -> Unit,
    onBack: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().background(Tokens.Surface)) {
        ScreenHeader(
            title = "Verlauf",
            subtitle = if (entries.isEmpty()) null else "${entries.size} abgeschlossene Stapel",
            onBack = onBack
        )

        if (entries.isEmpty()) {
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "Noch keine abgeschlossenen Stapel.",
                    fontSize = 15.sp,
                    color = Tokens.OnSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(entries, key = { it.id }) { entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Tokens.SurfaceVariant)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = historyFormat.format(Date(entry.finishedAt)),
                                fontSize = 15.sp,
                                color = Tokens.OnSurface
                            )
                            Text(
                                text = "${entry.letterCount} Briefe · ${entry.resolvedCount} zugeordnet" +
                                    if (entry.openCount > 0) " · ${entry.openCount} offen" else "",
                                fontSize = 12.sp,
                                color = if (entry.openCount > 0) Tokens.Error else Tokens.OnSurfaceVariant
                            )
                        }
                        Text(
                            text = "${entry.rooms.size}",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Medium,
                            fontSize = 20.sp,
                            color = Tokens.OnSurface
                        )
                        Text(
                            text = " Räume",
                            fontSize = 12.sp,
                            color = Tokens.OnSurfaceVariant
                        )
                    }
                }
            }

            OutlinedPillButton(
                text = "Verlauf löschen",
                onClick = onClear,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                contentColor = Tokens.Error
            )
        }

        Text(
            text = "Der Verlauf bleibt auf diesem Gerät und wird nicht gesichert.",
            modifier = Modifier.padding(20.dp),
            fontSize = 12.sp,
            color = Tokens.OnSurfaceVariant
        )
    }
}
