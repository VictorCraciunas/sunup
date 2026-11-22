package dev.victorc.sunup.core.designsystem.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import dev.victorc.sunup.core.designsystem.theme.SunupTheme

/**
 * A person's avatar: a coloured circle with the first letter of their name (mockups M1, M3, M4).
 * Without a letter (no account yet) it shows a plain person outline.
 *
 * @param letter the name's first letter, or null for the outline
 */
@Composable
fun SunupAvatar(
    letter: String?,
    face: Color,
    ink: Color,
    size: Dp,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = SunupTheme.typography.title,
) {
    val stroke = SunupTheme.sizes.border
    Box(
        modifier = modifier
            .size(size)
            .background(face, SunupTheme.shapes.pill),
        contentAlignment = Alignment.Center,
    ) {
        if (letter != null) {
            Text(letter, style = textStyle, color = ink)
        } else {
            Canvas(Modifier.fillMaxSize().padding(size / 4)) {
                val w = this.size.width
                val line = Stroke(width = stroke.toPx() * 1.2f, cap = StrokeCap.Round)
                // Head, then shoulders.
                drawCircle(ink, radius = w * 0.2f, center = Offset(w / 2, w * 0.3f), style = line)
                drawArc(
                    color = ink,
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(w * 0.1f, w * 0.62f),
                    size = Size(w * 0.8f, w * 0.7f),
                    style = line,
                )
            }
        }
    }
}
