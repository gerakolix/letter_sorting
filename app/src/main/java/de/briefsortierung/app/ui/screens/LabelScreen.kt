package de.briefsortierung.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.briefsortierung.app.data.LetterRecord
import de.briefsortierung.app.ui.components.Chip
import de.briefsortierung.app.ui.components.PillButton
import de.briefsortierung.app.ui.components.RoomNumber
import de.briefsortierung.app.ui.theme.Tokens

/**
 * B4 — writing the room numbers onto the envelopes.
 *
 * The queue runs in reverse scan order. That is the single most important thing on this screen:
 * the last letter scanned is sitting on top of the physical pile, so it has to be labelled
 * first. Get the direction wrong and every envelope in the stack gets the wrong room.
 *
 * The room number is the largest thing on screen because the user is looking at it from
 * wherever the phone happens to be lying while both hands hold a pen and an envelope. The name
 * underneath is the check that the right envelope is in hand — which is why it is 30sp and not
 * a caption.
 */
@Composable
fun LabelScreen(
    queue: List<LetterRecord>,
    currentIndex: Int,
    listMode: Boolean,
    onToggleMode: () -> Unit,
    onWritten: () -> Unit,
    onSetLabelled: (String, Boolean) -> Unit,
    onBack: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().background(Tokens.Primary)) {

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp)),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(40.dp).clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) {
                Text("‹", fontSize = 30.sp, color = Tokens.OnPrimary)
            }
            Text(
                text = "Beschriften",
                modifier = Modifier.weight(1f).padding(start = 8.dp),
                fontSize = 20.sp,
                color = Tokens.OnPrimary
            )
            Chip(
                text = if (listMode) "Fokus" else "Liste",
                background = Tokens.OnPrimary.copy(alpha = 0.18f),
                contentColor = Tokens.OnPrimary,
                onClick = onToggleMode
            )
        }

        if (listMode) {
            ListMode(queue = queue, currentIndex = currentIndex, onSetLabelled = onSetLabelled)
        } else {
            FocusMode(queue = queue, currentIndex = currentIndex, onWritten = onWritten)
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.FocusMode(
    queue: List<LetterRecord>,
    currentIndex: Int,
    onWritten: () -> Unit
) {
    val current = queue.getOrNull(currentIndex)
    val upcoming = queue.drop(currentIndex + 1).take(3)

    Column(
        modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = if (current == null) {
                "Fertig"
            } else {
                "Brief ${queue.size - currentIndex} von ${queue.size}" +
                    if (currentIndex == 0) " · oberster" else ""
            },
            fontSize = 15.sp,
            color = Tokens.OnPrimary.copy(alpha = 0.75f)
        )
        Spacer(Modifier.height(18.dp))
        RoomNumber(
            room = current?.room,
            size = if ((current?.room?.length ?: 0) > 6) 72 else 104,
            color = Tokens.OnPrimary,
            letterSpacing = -3.0
        )
        Spacer(Modifier.height(18.dp))
        Text(
            text = current?.personName ?: "Unbekannt",
            fontSize = 30.sp,
            lineHeight = 36.sp,
            textAlign = TextAlign.Center,
            color = Tokens.OnPrimary.copy(alpha = 0.92f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (current != null && !current.isResolved) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Kein Raum — Brief beiseite legen.",
                fontSize = 15.sp,
                color = Tokens.OnPrimary.copy(alpha = 0.75f),
                textAlign = TextAlign.Center
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Tokens.Surface, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        PillButton(
            text = if (current?.isResolved == false) "Beiseite gelegt" else "Geschrieben ✓",
            onClick = onWritten,
            height = 64,
            fontSize = 19,
            enabled = current != null
        )

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            upcoming.forEachIndexed { position, letter ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(1f - position * 0.3f)
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    RoomNumber(
                        room = letter.room,
                        size = 18,
                        color = Tokens.OnSurfaceVariant,
                        modifier = Modifier.width(76.dp)
                    )
                    Text(
                        text = letter.personName ?: "Unbekannt",
                        modifier = Modifier.weight(1f),
                        fontSize = 17.sp,
                        lineHeight = 22.sp,
                        color = Tokens.OnSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * The same queue as a checklist. Both modes write to the same per-letter flag, so switching
 * between them mid-pile never loses the place.
 */
@Composable
private fun androidx.compose.foundation.layout.ColumnScope.ListMode(
    queue: List<LetterRecord>,
    currentIndex: Int,
    onSetLabelled: (String, Boolean) -> Unit
) {
    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .background(Tokens.Surface, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
    ) {
        Text(
            text = "Von oben nach unten abarbeiten — der zuletzt gescannte Brief liegt oben.",
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
            fontSize = 12.sp,
            color = Tokens.OnSurfaceVariant
        )
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            itemsIndexed(queue, key = { _, letter -> letter.id }) { position, letter ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (position == currentIndex) Tokens.SecondaryContainer else Tokens.SurfaceVariant
                        )
                        .clickable { onSetLabelled(letter.id, !letter.labeled) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .border(2.dp, Tokens.Outline, RoundedCornerShape(6.dp))
                            .background(
                                if (letter.labeled) Tokens.Primary else Tokens.Surface,
                                RoundedCornerShape(6.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (letter.labeled) Text("✓", color = Tokens.OnPrimary, fontSize = 13.sp)
                    }
                    RoomNumber(
                        room = letter.room,
                        size = 20,
                        color = Tokens.OnSurface,
                        modifier = Modifier.width(80.dp)
                    )
                    Text(
                        text = letter.personName ?: "Unbekannt",
                        modifier = Modifier.weight(1f),
                        fontSize = 15.sp,
                        color = Tokens.OnSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        Text(
            text = "${queue.count { it.labeled }} von ${queue.size} beschriftet",
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            textAlign = TextAlign.Center,
            fontSize = 13.sp,
            color = Tokens.OnSurfaceVariant
        )
    }
}
