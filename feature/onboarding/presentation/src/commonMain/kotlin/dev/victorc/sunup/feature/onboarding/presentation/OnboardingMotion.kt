package dev.victorc.sunup.feature.onboarding.presentation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import dev.victorc.sunup.core.designsystem.motion.reduceMotion
import dev.victorc.sunup.core.designsystem.theme.SunupTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Time between letters of [TypingBubble]. */
private const val TYPE_MILLIS_PER_LETTER = 55L

/** How long the promise button has to be held. */
private const val HOLD_MILLIS = 1600

/**
 * A speech bubble whose text types itself in, after [delayMillis] (the welcome's "Good
 * morning!"). The bubble keeps its full size from the start so nothing jumps. With reduced
 * motion the text is all there at once.
 */
@Composable
internal fun TypingBubble(text: String, modifier: Modifier = Modifier, delayMillis: Long = 0) {
    val still = reduceMotion()
    var shown by remember(text) { mutableIntStateOf(if (still) text.length else 0) }
    LaunchedEffect(text, still) {
        if (still) return@LaunchedEffect
        delay(delayMillis)
        for (i in 1..text.length) {
            shown = i
            delay(TYPE_MILLIS_PER_LETTER)
        }
    }
    val colors = SunupTheme.colors
    Box(
        modifier = modifier
            .background(colors.surface, SunupTheme.shapes.card)
            .border(SunupTheme.sizes.border, colors.border, SunupTheme.shapes.card)
            .padding(horizontal = SunupTheme.spacing.lg, vertical = SunupTheme.spacing.md)
            .semantics { contentDescription = text },
        contentAlignment = Alignment.Center,
    ) {
        // The full text, invisible, sets the size; the typed part sits on top.
        Text(text, style = SunupTheme.typography.title, color = Color.Transparent, textAlign = TextAlign.Center)
        Text(text.take(shown), style = SunupTheme.typography.title, color = colors.ink, textAlign = TextAlign.Center)
    }
}

/**
 * A picture with sky: the sky's colour (it fades when it changes), stars, drifting clouds, and
 * a hill in front, so Pip ([content], placed by the caller at the bottom) can rise from behind it.
 */
@Composable
internal fun SkyScene(
    sky: Color,
    modifier: Modifier = Modifier,
    starsAlpha: Float = 0f,
    clouds: Boolean = true,
    height: Dp = SunupTheme.sizes.skyScene,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = SunupTheme.colors
    val still = reduceMotion()
    val skyShown by animateColorAsState(sky, if (still) snap() else tween(900), label = "sky")
    val stars by animateFloatAsState(starsAlpha, if (still) snap() else tween(900), label = "stars")
    val clouding = rememberInfiniteTransition(label = "clouds")
    val drifting by clouding.animateFloat(0f, 1f, infiniteRepeatable(tween(9000), RepeatMode.Reverse), label = "drift")
    val drift = if (still) 0f else drifting
    val driftPx = SunupTheme.sizes.cloudDrift
    val edge = SunupTheme.sizes.border

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(SunupTheme.shapes.card)
            .background(skyShown),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            if (stars > 0f) drawStars(colors.onNight.copy(alpha = stars))
            if (clouds) {
                val dx = drift * driftPx.toPx()
                drawCloud(Offset(size.width * 0.12f + dx, size.height * 0.2f), size.width * 0.18f, colors.surface)
                drawCloud(Offset(size.width * 0.72f - dx, size.height * 0.36f), size.width * 0.14f, colors.surface)
            }
        }
        content()
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(height * 0.24f)
                .align(Alignment.BottomCenter),
        ) {
            val w = size.width
            val h = size.height
            val hill = Path().apply {
                moveTo(0f, h * 0.55f)
                cubicTo(w * 0.26f, h * 0.05f, w * 0.74f, h * 0.05f, w, h * 0.55f)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(hill, colors.dawnHill)
            drawPath(hill, colors.dawnEdge, style = Stroke(edge.toPx() * 1.5f))
        }
    }
}

private fun DrawScope.drawStars(color: Color) {
    val spots = listOf(0.1f to 0.18f, 0.28f to 0.36f, 0.52f to 0.12f, 0.74f to 0.24f, 0.86f to 0.48f, 0.4f to 0.5f)
    spots.forEachIndexed { i, (x, y) ->
        drawSparkle(Offset(size.width * x, size.height * y), radius = size.minDimension * (if (i % 2 == 0) 0.022f else 0.015f), color = color)
    }
}

private fun DrawScope.drawSparkle(center: Offset, radius: Float, color: Color) {
    val path = Path()
    for (i in 0 until 8) {
        val angle = -PI / 2 + i * PI / 4
        val r = if (i % 2 == 0) radius else radius * 0.35f
        val x = center.x + (r * cos(angle)).toFloat()
        val y = center.y + (r * sin(angle)).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path, color)
}

/** A soft cloud: three bumps on a flat base, [width] wide, its base's left end at [at]. */
private fun DrawScope.drawCloud(at: Offset, width: Float, color: Color) {
    val h = width * 0.42f
    drawCircle(color, radius = h * 0.42f, center = Offset(at.x + width * 0.25f, at.y - h * 0.38f))
    drawCircle(color, radius = h * 0.58f, center = Offset(at.x + width * 0.52f, at.y - h * 0.52f))
    drawCircle(color, radius = h * 0.4f, center = Offset(at.x + width * 0.78f, at.y - h * 0.36f))
    drawRoundRect(color, topLeft = Offset(at.x, at.y - h * 0.42f), size = Size(width, h * 0.42f), cornerRadius = CornerRadius(h * 0.21f))
}

/**
 * The round "press and hold" button (onboarding's promise, mockup Q4): a ring fills while it's
 * held; let go early and it drains back. When full, [onDone] runs once, with a buzz.
 * [onProgress] reports 0 to 1 while holding, so Pip can stretch with it. Screen readers get a
 * plain "Promise" action instead of the hold.
 */
@Composable
internal fun HoldButton(
    label: String,
    doneLabel: String,
    done: Boolean,
    onProgress: (Float) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = SunupTheme.colors
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(if (done) 1f else 0f) }
    var holding by remember { mutableStateOf(false) }
    val finished by rememberUpdatedState(onDone)
    val reporting by rememberUpdatedState(onProgress)
    LaunchedEffect(progress) { snapshotFlow { progress.value }.collect { reporting(it) } }

    val size = SunupTheme.sizes.holdButton
    val depth = SunupTheme.sizes.pressDepth
    val sink by animateFloatAsState(if (holding || done) 1f else 0f, tween(90), label = "sink")

    Box(
        modifier = modifier
            .size(size + depth)
            .semantics {
                role = Role.Button
                contentDescription = if (done) doneLabel else "Press and hold to promise"
                onClick(label = "Promise") {
                    if (!done) {
                        scope.launch { progress.snapTo(1f) }
                        finished()
                    }
                    true
                }
            }
            .pointerInput(done) {
                if (done) return@pointerInput
                detectTapGestures(
                    onPress = {
                        holding = true
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        val filling = scope.launch {
                            val left = ((1f - progress.value) * HOLD_MILLIS).toInt().coerceAtLeast(1)
                            progress.animateTo(1f, tween(left, easing = LinearEasing))
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            finished()
                        }
                        tryAwaitRelease()
                        holding = false
                        if (progress.value < 1f) {
                            filling.cancel()
                            scope.launch { progress.animateTo(0f, tween(300)) }
                        }
                    },
                )
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        // The 3D edge, then the face sinking into it while pressed.
        Box(
            Modifier
                .size(size)
                .offset(y = depth)
                .background(if (done) colors.sunShadow else colors.indigoShadow, SunupTheme.shapes.pill),
        )
        Box(
            modifier = Modifier
                .size(size)
                .graphicsLayer { translationY = sink * depth.toPx() }
                .background(if (done) colors.sun else colors.indigo, SunupTheme.shapes.pill),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = ringWidth()
                val inset = stroke / 2f
                drawArc(
                    color = colors.indigoSoft,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = Size(this.size.width - stroke, this.size.height - stroke),
                    style = Stroke(stroke),
                )
                rotate(-90f) {
                    drawArc(
                        color = colors.sun,
                        startAngle = 0f,
                        sweepAngle = 360f * progress.value,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = Size(this.size.width - stroke, this.size.height - stroke),
                        style = Stroke(stroke, cap = StrokeCap.Round),
                    )
                }
            }
            Text(
                text = (if (done) doneLabel else label).uppercase(),
                style = SunupTheme.typography.button,
                color = if (done) colors.onSun else colors.onIndigo,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(SunupTheme.spacing.lg),
            )
        }
    }
}

/** The hold ring's width, in proportion to the button. */
private fun DrawScope.ringWidth(): Float = size.minDimension * 0.06f
