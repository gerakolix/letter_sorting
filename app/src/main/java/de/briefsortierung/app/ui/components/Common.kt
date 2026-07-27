package de.briefsortierung.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.briefsortierung.app.ui.theme.Tokens

/**
 * The pill button from the mockups. Height drives the corner radius, which is why it is a
 * parameter rather than three separate composables: 64dp for the one primary action on a
 * screen, 56dp for confirmations, 48dp for the secondary pair.
 */
@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Int = 56,
    enabled: Boolean = true,
    background: Color = Tokens.Primary,
    contentColor: Color = Tokens.OnPrimary,
    fontSize: Int = 17
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height.dp)
            .background(
                color = if (enabled) background else background.copy(alpha = 0.35f),
                shape = RoundedCornerShape(percent = 50)
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (enabled) contentColor else contentColor.copy(alpha = 0.7f),
            fontSize = fontSize.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
fun OutlinedPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Int = 48,
    enabled: Boolean = true,
    contentColor: Color = Tokens.Primary
) {
    Box(
        modifier = modifier
            .height(height.dp)
            .border(1.dp, Tokens.Outline, RoundedCornerShape(percent = 50))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 20.dp),
            color = if (enabled) contentColor else contentColor.copy(alpha = 0.4f),
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
fun TextLinkButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = Tokens.Primary,
    height: Int = 48
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height.dp)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(text = text, color = color, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}

/** Room numbers are always monospace — see the note in Theme.kt. */
@Composable
fun RoomNumber(
    room: String?,
    size: Int,
    color: Color = Tokens.OnSurface,
    modifier: Modifier = Modifier,
    letterSpacing: Double = 0.0
) {
    Text(
        text = room?.takeIf { it.isNotBlank() } ?: "— — —",
        modifier = modifier,
        color = color,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = size.sp,
        letterSpacing = letterSpacing.sp
    )
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        modifier = modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        color = Tokens.Primary,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.4.sp
    )
}

@Composable
fun Chip(
    text: String,
    background: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    Box(
        modifier = modifier
            .height(32.dp)
            .background(background, RoundedCornerShape(percent = 50))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 14.dp),
            color = contentColor,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

/** Highlights the part of a name the search query matched, as in the A4 mockup. */
fun highlighted(text: String, range: IntRange?): AnnotatedString = buildAnnotatedString {
    if (range == null || range.first < 0 || range.last >= text.length) {
        append(text)
        return@buildAnnotatedString
    }
    append(text.substring(0, range.first))
    withStyle(SpanStyle(background = Tokens.PrimaryContainer)) {
        append(text.substring(range.first, range.last + 1))
    }
    append(text.substring(range.last + 1))
}

@Composable
fun ScreenHeader(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    background: Color = Color.Transparent,
    contentColor: Color = Tokens.OnSurface,
    trailing: @Composable (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(background)
            .padding(PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            Box(
                modifier = Modifier
                    .height(40.dp)
                    .clickable(onClick = onBack)
                    .padding(end = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("‹", fontSize = 30.sp, color = contentColor)
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 22.sp, color = contentColor)
            if (subtitle != null) {
                Text(subtitle, fontSize = 13.sp, color = contentColor.copy(alpha = 0.75f))
            }
        }
        trailing?.invoke()
    }
}
