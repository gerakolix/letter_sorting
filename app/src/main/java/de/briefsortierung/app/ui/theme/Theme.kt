package de.briefsortierung.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * The design tokens from the handoff, kept as literal hex values rather than derived from a
 * dynamic colour scheme.
 *
 * Dynamic colour is switched off on purpose: this is a work tool used by several people on
 * whatever phone is at hand, and the teal/room-number pairing is part of how the screens are
 * read at arm's length. It should look the same on every device, and it should not change
 * because someone's wallpaper did.
 */
object Tokens {
    val Primary = Color(0xFF006A60)
    val PrimaryContainer = Color(0xFF9FF2E4)
    val SecondaryContainer = Color(0xFFCDE8E1)
    val Surface = Color(0xFFF4FBF8)
    val SurfaceVariant = Color(0xFFE9EFEC)
    val SurfaceVariantStrong = Color(0xFFDAE5E1)
    val OnSurface = Color(0xFF171D1B)
    val OnSurfaceVariant = Color(0xFF3F4946)
    val Outline = Color(0xFF6F7976)
    val OutlineSoft = Color(0xFFC5CFCB)
    val Divider = Color(0xFFDDE5E2)
    val ErrorContainer = Color(0xFFFFDAD6)
    val OnErrorContainer = Color(0xFF410002)
    val Error = Color(0xFFBA1A1A)
    val ErrorSoft = Color(0xFF7A2B26)
    val CameraBackground = Color(0xFF1D1B20)
    val OnPrimary = Color(0xFFFFFFFF)
    val ScanFrame = Color(0xE683D5C6)
    val TrackInactive = Color(0xFFCDD8D4)
}

private val ColorScheme = lightColorScheme(
    primary = Tokens.Primary,
    onPrimary = Tokens.OnPrimary,
    primaryContainer = Tokens.PrimaryContainer,
    onPrimaryContainer = Tokens.OnSurface,
    secondaryContainer = Tokens.SecondaryContainer,
    onSecondaryContainer = Tokens.OnSurface,
    background = Tokens.Surface,
    onBackground = Tokens.OnSurface,
    surface = Tokens.Surface,
    onSurface = Tokens.OnSurface,
    surfaceVariant = Tokens.SurfaceVariant,
    onSurfaceVariant = Tokens.OnSurfaceVariant,
    outline = Tokens.Outline,
    outlineVariant = Tokens.OutlineSoft,
    error = Tokens.Error,
    onError = Tokens.OnPrimary,
    errorContainer = Tokens.ErrorContainer,
    onErrorContainer = Tokens.OnErrorContainer
)

/**
 * Room numbers are always monospace. That is not decoration: digits in a proportional font
 * shift position between "1.071" and "2.118", and the whole labelling screen depends on the
 * user reading a number at a glance and copying it onto an envelope without transposing it.
 */
val RoomNumberStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontWeight = FontWeight.Medium
)

private val AppTypography = Typography(
    displayLarge = TextStyle(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Normal),
    headlineMedium = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Normal),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Normal),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Normal),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal)
)

/** The palette is fixed; there is deliberately no dark variant and no dynamic colour. */
@Composable
fun BriefsortierungTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ColorScheme,
        typography = AppTypography,
        content = content
    )
}
