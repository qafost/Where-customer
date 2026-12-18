package com.razmera.locator.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.razmera.locator.R

/** Spacing on an 8dp grid, tuned for a roomy iOS-like layout. */
object Space {
    val xs = 4.dp
    val s = 8.dp
    val m = 16.dp
    val gutter = 20.dp
    val l = 24.dp
    val xl = 32.dp
}

object Size {
    val row = 78.dp
    val touch = 48.dp
    val avatar = 44.dp
    val icon = 26.dp
    val cardRadius = 22.dp
}

data class Palette(
    val bg: Color,
    val card: Color,
    val ink: Color,
    val ink2: Color,
    val line: Color,
    val tint: Color,
    val tintSoft: Color,
    val searchBg: Color,
    val barBg: Color
)

val LightPalette = Palette(
    bg = Color(0xFFF2F2F7),
    card = Color(0xFFFFFFFF),
    ink = Color(0xFF111114),
    ink2 = Color(0xFF8A8A8E),
    line = Color(0xFFE6E6EB),
    tint = Color(0xFFC2185B),
    tintSoft = Color(0xFFFDF0F5),
    searchBg = Color(0xFFE9E9EE),
    barBg = Color(0xFFF7F7FA)
)

val DarkPalette = Palette(
    bg = Color(0xFF0E0E11),
    card = Color(0xFF1A1A1E),
    ink = Color(0xFFF4F4F6),
    ink2 = Color(0xFF9A9AA1),
    line = Color(0xFF2C2C33),
    tint = Color(0xFFF06292),
    tintSoft = Color(0xFF2A1620),
    searchBg = Color(0xFF26262C),
    barBg = Color(0xFF141418)
)

val LocalPalette = staticCompositionLocalOf { LightPalette }

private val AppTypography = Typography(
    headlineMedium = TextStyle(fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    titleLarge = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
    titleSmall = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 10.5.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium)
)

/** Light is the default; dark is opt-in from the header toggle. */
@Composable
fun LocatorTheme(dark: Boolean, content: @Composable () -> Unit) {
    val palette = if (dark) DarkPalette else LightPalette
    val scheme = if (dark) {
        darkColorScheme(
            primary = palette.ink, onPrimary = palette.bg,
            background = palette.bg, onBackground = palette.ink,
            surface = palette.card, onSurface = palette.ink,
            surfaceVariant = palette.searchBg, onSurfaceVariant = palette.ink2,
            outline = palette.ink2, outlineVariant = palette.line
        )
    } else {
        lightColorScheme(
            primary = palette.ink, onPrimary = Color.White,
            background = palette.bg, onBackground = palette.ink,
            surface = palette.card, onSurface = palette.ink,
            surfaceVariant = palette.searchBg, onSurfaceVariant = palette.ink2,
            outline = palette.ink2, outlineVariant = palette.line
        )
    }
    CompositionLocalProvider(
        LocalPalette provides palette,
        LocalLayoutDirection provides LayoutDirection.Rtl
    ) {
        MaterialTheme(colorScheme = scheme, typography = AppTypography) { content() }
    }
}

// ---------------------------------------------------------------- building blocks

@Composable
fun LargeHeader(
    title: String,
    subtitle: String?,
    trailing: @Composable (() -> Unit)? = null,
    actions: (@Composable () -> Unit)? = null,
    leading: @Composable (() -> Unit)? = null
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = Space.gutter, end = Space.gutter, top = Space.m, bottom = Space.s)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // In RTL the first child sits at the right edge, so a back button passed here
            // lands where an Arabic reader expects it.
            if (leading != null) {
                leading()
                Spacer(Modifier.width(Space.s))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = LocalPalette.current.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = LocalPalette.current.ink2,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (trailing != null) {
                Spacer(Modifier.width(Space.s))
                trailing()
            }
        }
        if (actions != null) {
            Spacer(Modifier.height(Space.m))
            actions()
        }
    }
}

@Composable
fun CardBox(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val palette = LocalPalette.current
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = Space.m)
            .clip(RoundedCornerShape(Size.cardRadius))
            .background(palette.card)
            .padding(vertical = 0.dp),
        content = content
    )
}

@Composable
fun ThinDivider(startInset: androidx.compose.ui.unit.Dp = Space.gutter) {
    HorizontalDivider(
        modifier = Modifier.padding(start = startInset),
        thickness = 1.dp,
        color = LocalPalette.current.line
    )
}

@Composable
fun Avatar(text: String, square: Boolean = false, tinted: Boolean = false) {
    val palette = LocalPalette.current
    Box(
        Modifier
            .size(Size.avatar)
            .background(
                if (tinted) palette.tintSoft else palette.searchBg,
                if (square) RoundedCornerShape(14.dp) else CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            style = MaterialTheme.typography.titleMedium,
            color = if (tinted) palette.tint else palette.ink2,
            maxLines = 1
        )
    }
}

@Composable
fun IconTile(iconRes: Int, contentDescription: String?, tint: Color? = null) {
    Icon(
        painter = painterResource(iconRes),
        contentDescription = contentDescription,
        tint = tint ?: LocalPalette.current.ink2,
        modifier = Modifier.size(Size.icon)
    )
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun RowItem(
    leading: @Composable () -> Unit,
    title: String,
    subtitle: String?,
    subtitleColor: Color? = null,
    trailing: @Composable (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null
) {
    val palette = LocalPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = Size.row)
            .then(
                when {
                    onClick != null && onLongClick != null -> Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
                    onClick != null -> Modifier.clickable(onClick = onClick)
                    else -> Modifier
                }
            )
            .padding(horizontal = Space.gutter, vertical = Space.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        leading()
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = palette.ink,
                // A long name wraps instead of vanishing behind «…».
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle != null) {
                Spacer(Modifier.height(3.dp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = subtitleColor ?: palette.ink2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (trailing != null) trailing() else Icon(
            painterResource(R.drawable.ic_chevron),
            contentDescription = null,
            tint = palette.ink2.copy(alpha = 0.5f),
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
fun Pill(text: String, tinted: Boolean = false) {
    val palette = LocalPalette.current
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (tinted) palette.tintSoft else palette.searchBg)
            .padding(horizontal = 11.dp, vertical = 5.dp)
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = if (tinted) palette.tint else palette.ink2,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
fun SettingCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    val palette = LocalPalette.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Space.m)
            .padding(bottom = Space.s)
            .clip(RoundedCornerShape(18.dp))
            .background(palette.card)
            .padding(Space.m),
        verticalArrangement = Arrangement.spacedBy(Space.s)
    ) {
        Text(title, style = MaterialTheme.typography.labelMedium, color = palette.ink2)
        content()
    }
}

@Composable
fun PillButton(text: String, tinted: Boolean = false, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (tinted) palette.tintSoft else palette.card)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp)
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            color = if (tinted) palette.tint else palette.ink2,
            maxLines = 1
        )
    }
}

@Composable
fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = LocalPalette.current.ink2,
        modifier = Modifier.padding(start = Space.gutter + 4.dp, end = Space.gutter, top = Space.l, bottom = Space.s)
    )
}

@Composable
fun SearchField(
    query: String,
    onQuery: (String) -> Unit,
    placeholder: String = "اسم الزبونة",
    onVoice: ((String) -> Unit)? = null,
    focusRequester: androidx.compose.ui.focus.FocusRequester? = null
) {
    val palette = LocalPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Space.m)
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(palette.searchBg)
            .padding(start = 14.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            painterResource(R.drawable.ic_search),
            contentDescription = null,
            tint = palette.ink2,
            modifier = Modifier.size(20.dp)
        )
        androidx.compose.foundation.text.BasicTextField(
            value = query,
            onValueChange = onQuery,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.ink),
            cursorBrush = SolidColor(palette.ink),
            modifier = Modifier
                .weight(1f)
                .then(
                    if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier
                ),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = palette.ink2)
                    }
                    inner()
                }
            }
        )
        if (onVoice != null) MicButton(onText = onVoice, filled = true)
        if (query.isNotEmpty()) {
            Box(
                Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(palette.ink)
                    .clickable { onQuery("") },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painterResource(R.drawable.ic_close),
                    contentDescription = "امسح البحث",
                    tint = palette.bg,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
fun PrimaryButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Box(
        Modifier
            .height(52.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (enabled) palette.ink else palette.ink.copy(alpha = 0.35f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = Space.l),
        contentAlignment = Alignment.Center
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = palette.bg)
    }
}

@Composable
fun GhostButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    val palette = LocalPalette.current
    // Outlined, so it reads as a button even when it sits on a card, and its disabled state is
    // visibly quieter instead of looking like a label.
    Box(
        Modifier
            .height(52.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(palette.card)
            .border(
                1.dp,
                if (enabled) palette.ink.copy(alpha = 0.22f) else palette.ink.copy(alpha = 0.10f),
                RoundedCornerShape(16.dp)
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = Space.l),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            color = if (enabled) palette.ink else palette.ink2.copy(alpha = 0.7f)
        )
    }
}

@Composable
fun EmptyNote(title: String, body: String?) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.xl),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = LocalPalette.current.ink,
            textAlign = TextAlign.Center
        )
        if (body != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                body,
                style = MaterialTheme.typography.bodySmall,
                color = LocalPalette.current.ink2,
                textAlign = TextAlign.Center
            )
        }
    }
}

// ---------------------------------------------------------------- colour language

/** One colour per rack so a rack is recognisable at a glance. */
val RackColors = listOf(
    Color(0xFF2563EB), Color(0xFF7C3AED), Color(0xFFDB2777), Color(0xFFEA580C),
    Color(0xFF16A34A), Color(0xFF0891B2), Color(0xFF9333EA), Color(0xFFDC2626),
    Color(0xFF65A30D), Color(0xFF0D9488), Color(0xFFC026D3), Color(0xFFD97706),
    Color(0xFF475569)
)

fun rackColor(number: Int): Color = RackColors[((number - 1) % RackColors.size + RackColors.size) % RackColors.size]

val BrandPink = Color(0xFFE11D63)
val DoneGreen = Color(0xFF15A34A)
val NotDoneRed = Color(0xFFDC2626)

@Composable
fun StatusBadge(done: Boolean, onClick: (() -> Unit)? = null) {
    val palette = LocalPalette.current
    val bg = if (done) palette.ink else palette.card
    val fg = if (done) palette.bg else palette.ink
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .then(if (!done) Modifier.border(1.dp, palette.ink.copy(alpha = 0.28f), RoundedCornerShape(50)) else Modifier)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            painterResource(if (done) R.drawable.ic_check else R.drawable.ic_close),
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(13.dp)
        )
        Text(
            if (done) "استلم" else "ما استلم",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = fg
        )
    }
}
