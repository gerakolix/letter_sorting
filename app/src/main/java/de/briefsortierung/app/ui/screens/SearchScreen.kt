package de.briefsortierung.app.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.briefsortierung.app.match.Resident
import de.briefsortierung.app.match.SearchHit
import de.briefsortierung.app.ui.components.OutlinedPillButton
import de.briefsortierung.app.ui.components.RoomNumber
import de.briefsortierung.app.ui.components.TextLinkButton
import de.briefsortierung.app.ui.components.highlighted
import de.briefsortierung.app.ui.theme.Tokens

/**
 * A4 — manual lookup.
 *
 * The hint under the field is doing real work: the fastest way through a few hundred residents
 * is the first letters of the surname, a space, then the first letters of the given name.
 * `mül ma` is usually enough to leave one row on screen. The field opens with the keyboard up
 * because this screen is only ever reached when the user already knows they need to type.
 */
@Composable
fun SearchScreen(
    query: String,
    results: List<SearchHit>,
    totalPeople: Int,
    correctingExisting: Boolean,
    onQueryChange: (String) -> Unit,
    onPick: (Resident) -> Unit,
    onFreeText: (String) -> Unit,
    onBack: () -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }

    Column(modifier = Modifier.fillMaxSize().background(Tokens.Surface)) {

        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.height(48.dp).padding(horizontal = 12.dp).clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) {
                Text("‹", fontSize = 30.sp, color = Tokens.OnSurface)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(Tokens.SurfaceVariant)
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                    singleLine = true,
                    textStyle = LocalTextStyle.current.copy(fontSize = 17.sp, color = Tokens.OnSurface),
                    cursorBrush = SolidColor(Tokens.Primary),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        imeAction = ImeAction.Search
                    ),
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (query.isEmpty()) {
                                Text(
                                    "z. B. mül ma",
                                    fontSize = 17.sp,
                                    color = Tokens.OnSurfaceVariant.copy(alpha = 0.6f)
                                )
                            }
                            inner()
                        }
                    }
                )
            }
        }

        Text(
            text = if (query.isBlank()) {
                "Nachname, Leerzeichen, Vorname — z. B. „mül ma“ für Müller, Max. Ziffern suchen Räume."
            } else {
                "${results.size} von $totalPeople Personen"
            },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            fontSize = 13.sp,
            color = Tokens.OnSurfaceVariant
        )

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp)
        ) {
            items(results, key = { it.resident.id }) { hit ->
                ResultRow(hit = hit, onClick = { onPick(hit.resident) })
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (query.isNotBlank()) {
                OutlinedPillButton(
                    text = "„$query“ als freien Namen übernehmen",
                    onClick = { onFreeText(query.trim()) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            TextLinkButton(
                text = if (correctingExisting) "Abbrechen" else "Als unbekannt markieren",
                onClick = { if (correctingExisting) onBack() else onFreeText("") },
                color = Tokens.OnSurfaceVariant,
                height = 44
            )
        }
    }
}

@Composable
private fun ResultRow(hit: SearchHit, onClick: () -> Unit) {
    val resident = hit.resident
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .alpha(if (resident.movedOut) 0.6f else 1f)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row {
                Text(
                    text = highlighted(resident.lastName, hit.lastNameHighlight),
                    fontSize = 18.sp,
                    lineHeight = 22.sp,
                    color = Tokens.OnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (resident.firstName.isNotBlank()) {
                    Text(", ", fontSize = 18.sp, color = Tokens.OnSurface)
                    Text(
                        text = highlighted(resident.firstName, hit.firstNameHighlight),
                        fontSize = 18.sp,
                        lineHeight = 22.sp,
                        color = Tokens.OnSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (resident.variants.isNotEmpty()) {
                Text(
                    text = "auch: ${resident.variants.joinToString(", ")}",
                    fontSize = 12.sp,
                    color = Tokens.OnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (resident.movedOut) {
                Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(11.dp))
                        .background(Tokens.ErrorContainer)
                        .padding(horizontal = 10.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = resident.note ?: "ausgezogen",
                        fontSize = 11.sp,
                        color = Tokens.OnErrorContainer
                    )
                }
            }
        }
        RoomNumber(room = resident.room, size = 20)
    }
}
