package com.razmera.locator.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * A generated avatar for a customer with no photo.
 *
 * It is derived from the row id, so the same customer always gets the same picture, and it is
 * computed at draw time — nothing is stored. The palette stays in the app's own black, white
 * and grey range with one very soft tint, so it reads as part of the product and not as a toy.
 */
@Composable
fun PersonAvatar(id: String, name: String, size: Dp = 44.dp, dark: Boolean = false) {
    val palette = LocalPalette.current
    val seed = remember(id) { abs(id.hashCode().toLong() * 2654435761L) }
    val tint = remember(seed) { SoftTints[(seed % SoftTints.size).toInt()] }
    val rotation = remember(seed) { ((seed / 7) % 360).toFloat() }
    val shapes = remember(seed) { 2 + ((seed / 11) % 2).toInt() }
    val tone = if (dark) 0.22f else 0.10f

    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(
                Brush.linearGradient(
                    listOf(
                        tint.copy(alpha = tone + 0.06f),
                        palette.searchBg
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            rotate(rotation) {
                drawCircle(
                    color = tint.copy(alpha = 0.30f),
                    radius = w * 0.30f,
                    center = Offset(w * 0.68f, h * 0.34f)
                )
                if (shapes >= 2) {
                    drawRect(
                        color = tint.copy(alpha = 0.16f),
                        topLeft = Offset(w * 0.10f, h * 0.58f),
                        size = Size(w * 0.42f, h * 0.22f)
                    )
                }
                if (shapes >= 3) {
                    val path = Path().apply {
                        moveTo(w * 0.52f, h * 0.72f)
                        lineTo(w * 0.78f, h * 0.72f)
                        lineTo(w * 0.65f, h * 0.92f)
                        close()
                    }
                    drawPath(path, tint.copy(alpha = 0.22f))
                }
            }
        }
        if (name.isNotBlank()) {
            Text(
                name.trim().take(1),
                style = MaterialTheme.typography.titleMedium,
                color = palette.ink.copy(alpha = 0.72f)
            )
        }
    }
}

/** Soft, low-saturation tints that sit quietly inside a black-and-white app. */
private val SoftTints = listOf(
    Color(0xFF8A8A8E),
    Color(0xFF6F7A85),
    Color(0xFF8C7B6B),
    Color(0xFF6E7F73),
    Color(0xFF7A7280),
    Color(0xFF5F6B7A)
)
