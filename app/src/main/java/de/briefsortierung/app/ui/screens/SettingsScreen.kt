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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import android.os.Build
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.briefsortierung.app.data.AppSettings
import de.briefsortierung.app.data.ListMeta
import de.briefsortierung.app.ui.components.OutlinedPillButton
import de.briefsortierung.app.ui.components.ScreenHeader
import de.briefsortierung.app.ui.components.SectionLabel
import de.briefsortierung.app.ui.theme.Tokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private val settingsDate = SimpleDateFormat("dd.MM.yyyy", Locale.GERMANY)

/** A7 — settings, shared by both flows. */
@Composable
fun SettingsScreen(
    settings: AppSettings,
    meta: ListMeta?,
    personCount: Int,
    onChange: ((AppSettings) -> AppSettings) -> Unit,
    onReplaceList: () -> Unit,
    onBack: () -> Unit
) {
    // The installed version, read straight from the package so it always matches the APK the
    // social worker is actually running. Shown at the bottom of settings so it can be read out
    // when reporting a problem.
    val context = LocalContext.current
    val versionLabel = remember {
        runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION") info.versionCode.toLong()
            }
            "Version ${info.versionName} ($code)"
        }.getOrDefault("")
    }

    Column(modifier = Modifier.fillMaxSize().background(Tokens.Surface)) {
        ScreenHeader(title = "Einstellungen", onBack = onBack)

        Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {

            SectionLabel("Rückmeldung")
            ToggleRow(
                title = "Vibration bei Treffer",
                subtitle = "Kurzer Impuls, sobald ein Name erkannt wurde",
                checked = settings.vibrateOnMatch,
                onChange = { value -> onChange { it.copy(vibrateOnMatch = value) } }
            )
            ToggleRow(
                title = "Signalton bei Treffer",
                subtitle = null,
                checked = settings.soundOnMatch,
                onChange = { value -> onChange { it.copy(soundOnMatch = value) } }
            )

            Divider()
            SectionLabel("Erkennung")

            Column(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Mindest-Übereinstimmung",
                        modifier = Modifier.weight(1f),
                        fontSize = 16.sp,
                        color = Tokens.OnSurface
                    )
                    Text(
                        text = "${settings.matchThreshold} %",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Medium,
                        fontSize = 16.sp,
                        color = Tokens.Primary
                    )
                }
                Slider(
                    value = settings.matchThreshold.toFloat(),
                    onValueChange = { value ->
                        onChange { it.copy(matchThreshold = value.roundToInt().coerceIn(30, 95)) }
                    },
                    valueRange = 30f..95f,
                    colors = SliderDefaults.colors(
                        thumbColor = Tokens.Primary,
                        activeTrackColor = Tokens.Primary,
                        inactiveTrackColor = Tokens.TrackInactive
                    )
                )
                Text(
                    "Darunter wird direkt die manuelle Suche angeboten. Höher = weniger, aber " +
                        "sicherere Treffer.",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = Tokens.OnSurfaceVariant
                )
            }

            InfoRow(
                title = "Raumformat",
                subtitle = settings.roomFormatHint,
                detail = "Die Raumnummern werden genau so übernommen, wie sie in der Datei stehen."
            )

            ToggleRow(
                title = "Ausgezogene mitsuchen",
                subtitle = "Fehlgeleitete Post wird sonst nicht gefunden",
                checked = settings.includeMovedOut,
                onChange = { value -> onChange { it.copy(includeMovedOut = value) } }
            )

            Divider()
            SectionLabel("Bewohnerliste")

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = meta?.fileName ?: "Keine Datei geladen",
                        fontSize = 16.sp,
                        color = Tokens.OnSurface
                    )
                    Text(
                        text = if (meta == null) {
                            "Excel (.xlsx) oder CSV"
                        } else {
                            "$personCount Personen · geladen ${settingsDate.format(Date(meta.importedAt))}"
                        },
                        fontSize = 13.sp,
                        color = Tokens.OnSurfaceVariant
                    )
                }
                OutlinedPillButton(
                    text = if (meta == null) "Laden" else "Ersetzen",
                    onClick = onReplaceList,
                    height = 40
                )
            }

            Spacer(Modifier.height(12.dp))
        }

        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                text = "Alle Namen und Raumnummern bleiben auf diesem Gerät. Die App hat keine " +
                    "Internet-Berechtigung und kann nichts senden.",
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = Tokens.OnSurfaceVariant
            )
            if (versionLabel.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = versionLabel,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    color = Tokens.OnSurfaceVariant
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Freie Software unter der GPLv3.",
                fontSize = 12.sp,
                color = Tokens.OnSurfaceVariant
            )
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, color = Tokens.OnSurface)
            if (subtitle != null) {
                Text(subtitle, fontSize = 13.sp, color = Tokens.OnSurfaceVariant)
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Tokens.OnPrimary,
                checkedTrackColor = Tokens.Primary,
                uncheckedThumbColor = Tokens.Outline,
                uncheckedTrackColor = Tokens.SurfaceVariantStrong,
                uncheckedBorderColor = Tokens.Outline
            )
        )
    }
}

@Composable
private fun InfoRow(title: String, subtitle: String, detail: String) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp)) {
        Text(title, fontSize = 16.sp, color = Tokens.OnSurface)
        Text(subtitle, fontSize = 13.sp, color = Tokens.OnSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        Text(detail, fontSize = 12.sp, lineHeight = 17.sp, color = Tokens.OnSurfaceVariant)
    }
}

@Composable
private fun Divider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .height(1.dp)
            .background(Tokens.Divider)
    )
}
