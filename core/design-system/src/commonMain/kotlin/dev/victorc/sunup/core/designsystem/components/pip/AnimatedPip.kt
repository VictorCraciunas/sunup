package dev.victorc.sunup.core.designsystem.components.pip

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.victorc.sunup.core.designsystem.components.PipMood
import dev.victorc.sunup.core.designsystem.motion.reduceMotion
import dev.victorc.sunup.core.designsystem.theme.SunupColors
import dev.victorc.sunup.core.designsystem.theme.SunupTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Holds Pip's animation, so a screen can make him react. Make one with [rememberPipState]. */
@Stable
class PipState internal constructor(initialMood: PipMood) {
    internal val machine = PipMachine(initialMood)

    /** Plays [reaction] over Pip's mood: a cheer, a wince, a celebration or a giggle. */
    fun react(reaction: PipReaction) = machine.react(reaction)
}

/** Remembers a [PipState]. Pip starts in [initialMood] without playing the wake-up. */
@Composable
fun rememberPipState(initialMood: PipMood = PipMood.AWAKE): PipState = remember { PipState(initialMood) }

/**
 * Pip, the new design (the character sheet), animated as in the Rive file
 * (design/rive/pip): a resting loop per [mood], the wake-up when [mood] leaves sleepy, and
 * the reactions a screen fires with [PipState.react]. Tapping him plays [PipReaction.POKE].
 *
 * [size] is the width of Pip's box: his scalloped edge fills most of it, raised arms reach its
 * sides. Jumps, sparkles, confetti and the sleepy Zs draw outside it, so leave some room.
 * With reduced motion he holds still in each pose; his face and arms still change.
 */
@Composable
fun AnimatedPip(
    mood: PipMood,
    modifier: Modifier = Modifier,
    size: Dp = 120.dp,
    state: PipState = rememberPipState(mood),
    pokeOnTap: Boolean = true,
    contentDescription: String? = null,
) {
    val still = reduceMotion()
    val colors = SunupTheme.colors
    SideEffect { state.machine.mood = mood }

    var frameNanos by remember { mutableLongStateOf(0L) }
    LaunchedEffect(state) {
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                state.machine.advance((now - last) / 1_000_000_000.0)
                last = now
                frameNanos = now
            }
        }
    }

    val tap = if (pokeOnTap) {
        Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClickLabel = "Poke Pip",
        ) { state.react(PipReaction.POKE) }
    } else {
        Modifier
    }
    val described = if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier

    Canvas(modifier = modifier.size(size).then(tap).then(described)) {
        frameNanos // read every frame, so the drawing follows the machine
        drawPip(state.machine, still, colors)
    }
}

/** Pip's box is this many Rive artboard units wide, centred on his face. */
private const val BOX_UNITS = 300f

/** Where the face's centre is on the Rive artboard. */
private const val FACE_X = 180f
private const val FACE_Y = 236f

private fun DrawScope.drawPip(m: PipMachine, still: Boolean, c: SunupColors) {
    fun v(p: PipProp): Float = m.value(p, still)
    val k = size.width / BOX_UNITS
    withTransform({
        translate(size.width / 2f, size.height / 2f)
        scale(k, k, pivot = Offset.Zero)
        translate(-FACE_X, -FACE_Y)
    }) {
        // Back to front, as the Rive file stacks them.
        node(x = 180f, y = 323f) { // Ground: where Pip stands
            node(y = v(PipProp.PIP_Y), sx = v(PipProp.PIP_SCALE_X), sy = v(PipProp.PIP_SCALE_Y)) {
                node(y = -87f, turn = v(PipProp.BODY_TURN)) {
                    node(turn = v(PipProp.TWIRL)) {
                        node(sx = 1.5f, sy = 1.5f) { drawArt(::v, c) }
                    }
                }
            }
        }
        drawConfetti(::v, c)
        drawSparkles(::v, c)
        drawZzz(::v, c)
    }
}

/** Everything inside the Rive file's "Art" node, in the sheet's pixels around the face's centre. */
private fun DrawScope.drawArt(v: (PipProp) -> Float, c: SunupColors) {
    val features = Stroke(width = 2.3f, cap = StrokeCap.Round, join = StrokeJoin.Round)

    node(sx = v(PipProp.RAYS_SCALE_X), sy = v(PipProp.RAYS_SCALE_Y)) {
        node(turn = v(PipProp.RAYS_TURN)) {
            drawPath(PipOutlines.rays.path, c.pipRays)
            drawPath(PipOutlines.rays.path, c.pipOutline, style = Stroke(width = 2.5f, join = StrokeJoin.Round))
        }
    }

    node(sx = -1f) { node(x = -56.5f, y = 14f, turn = v(PipProp.ARM_RIGHT_TURN)) { drawArm(PipOutlines.armHanging, v(PipProp.ARM_RIGHT), c) } }
    node(sx = -1f) { node(x = -56.5f, y = 9f, turn = v(PipProp.ARM_UP_RIGHT_TURN)) { drawArm(PipOutlines.armRaised, v(PipProp.ARM_UP_RIGHT), c) } }
    node(x = -56.5f, y = 9f, turn = v(PipProp.ARM_UP_LEFT_TURN)) { drawArm(PipOutlines.armRaised, v(PipProp.ARM_UP_LEFT), c) }
    node(x = -56.5f, y = 14f, turn = v(PipProp.ARM_LEFT_TURN)) { drawArm(PipOutlines.armHanging, v(PipProp.ARM_LEFT), c) }

    // The face: the shaded circle, the light face clipped to it (its lower edge leaves the shaded crescent), the outline.
    drawCircle(c.pipFaceShade, radius = 58f, center = Offset.Zero)
    clipPath(PipShapes.face) { drawCircle(c.pipFace, radius = 60f, center = Offset(0f, -11f)) }
    drawCircle(c.pipOutline, radius = 58f, center = Offset.Zero, style = Stroke(width = 2.5f))
    drawCircle(c.pipShine, radius = 2.5f, center = Offset(-37f, -30.5f))
    node(x = -21f, y = -42f, turn = -0.45f) { drawOval(c.pipShine, topLeft = Offset(-12f, -4.5f), size = Size(24f, 9f)) }
    drawOval(c.pipCheek, topLeft = Offset(36f - 9f, 14f - 5.75f), size = Size(18f, 11.5f))
    drawOval(c.pipCheek, topLeft = Offset(-36f - 9f, 14f - 5.75f), size = Size(18f, 11.5f))

    drawPath(PipOutlines.mouthBrave.path, c.pipFeature, alpha = a(v(PipProp.MOUTH_BRAVE)), style = Stroke(2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))

    val wince = a(v(PipProp.EYES_WINCE))
    if (wince > 0f) {
        val brow = Stroke(2f, cap = StrokeCap.Round)
        val squeeze = Stroke(2.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawPath(PipOutlines.browLeft.path, c.pipFeature, alpha = wince, style = brow)
        drawPath(PipOutlines.browRight.path, c.pipFeature, alpha = wince, style = brow)
        drawPath(PipOutlines.winceEyeLeft.path, c.pipFeature, alpha = wince, style = squeeze)
        drawPath(PipOutlines.winceEyeRight.path, c.pipFeature, alpha = wince, style = squeeze)
    }

    val open = a(v(PipProp.MOUTH_OPEN))
    if (open > 0f) {
        node(y = v(PipProp.MOUTH_OPEN_Y), sx = v(PipProp.MOUTH_OPEN_SCALE_X), sy = v(PipProp.MOUTH_OPEN_SCALE_Y)) {
            drawPath(PipOutlines.mouthOpen.path, c.pipFeature, alpha = open)
            drawOval(c.pipTongue, topLeft = Offset(-7.2f, 11.5f - 3.5f), size = Size(14.4f, 7f), alpha = open)
        }
    }

    val happy = a(v(PipProp.EYES_HAPPY))
    if (happy > 0f) {
        val s = Stroke(2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawPath(PipOutlines.happyEyeLeft.path, c.pipFeature, alpha = happy, style = s)
        drawPath(PipOutlines.happyEyeRight.path, c.pipFeature, alpha = happy, style = s)
    }

    val yawn = a(v(PipProp.YAWN))
    if (yawn > 0f) {
        node(y = 18f, sx = v(PipProp.YAWN_SCALE_X), sy = v(PipProp.YAWN_SCALE_Y)) {
            drawOval(c.pipFeature, topLeft = Offset(-6.5f, -8f), size = Size(13f, 16f), alpha = yawn)
            drawOval(c.pipTongue, topLeft = Offset(-4f, 4.4f - 2f), size = Size(8f, 4f), alpha = yawn)
        }
    }

    val sleepy = a(v(PipProp.EYES_SLEEPY))
    if (sleepy > 0f) {
        val s = Stroke(2.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawPath(PipOutlines.sleepyEyeLeft.path, c.pipFeature, alpha = sleepy, style = s)
        drawPath(PipOutlines.sleepyEyeRight.path, c.pipFeature, alpha = sleepy, style = s)
    }

    drawPath(PipOutlines.smile.path, c.pipFeature, alpha = a(v(PipProp.MOUTH_SMILE)), style = features)

    val eyes = a(v(PipProp.EYES_OPEN))
    if (eyes > 0f) {
        node(x = v(PipProp.EYES_OPEN_X), y = -6f, sx = v(PipProp.EYES_OPEN_SCALE_X), sy = v(PipProp.EYES_OPEN_SCALE_Y)) {
            drawEye(x = -27f, irisX = 2.9f, shineX = -0.1f, alpha = eyes, c = c)
            drawEye(x = 27f, irisX = -2.9f, shineX = -5.9f, alpha = eyes, c = c)
        }
    }

    node(sx = -1f) {
        node(x = -56f, y = 44f, turn = v(PipProp.HAND_FRONT_RIGHT_TURN), sx = -1f) {
            drawArm(PipOutlines.handFront, v(PipProp.HAND_FRONT_RIGHT), c)
        }
    }
    node(
        x = v(PipProp.HAND_FRONT_LEFT_X),
        y = v(PipProp.HAND_FRONT_LEFT_Y),
        turn = v(PipProp.HAND_FRONT_LEFT_TURN),
        sx = v(PipProp.HAND_FRONT_LEFT_SCALE_X),
    ) {
        drawArm(PipOutlines.handFront, v(PipProp.HAND_FRONT_LEFT), c)
    }

    val sweat = a(v(PipProp.SWEAT))
    if (sweat > 0f) {
        node(x = 40f, y = v(PipProp.SWEAT_Y)) {
            drawPath(PipOutlines.sweat.path, c.pipSweat, alpha = sweat)
            drawPath(PipOutlines.sweat.path, c.ink, alpha = sweat, style = Stroke(1f, join = StrokeJoin.Round))
        }
    }
}

private fun DrawScope.drawArm(outline: Outline, opacity: Float, c: SunupColors) {
    val alpha = a(opacity)
    if (alpha <= 0f) return
    drawPath(outline.path, c.pipFace, alpha = alpha)
    drawPath(outline.path, c.pipOutline, alpha = alpha, style = Stroke(width = 2.2f, join = StrokeJoin.Round))
}

private fun DrawScope.drawEye(x: Float, irisX: Float, shineX: Float, alpha: Float, c: SunupColors) {
    node(x = x) {
        drawOval(c.surface, topLeft = Offset(-12.75f, -14f), size = Size(25.5f, 28f), alpha = alpha)
        drawOval(c.pipEyeRim, topLeft = Offset(-12.75f, -14f), size = Size(25.5f, 28f), alpha = alpha, style = Stroke(2f))
        drawOval(c.pipIris, topLeft = Offset(irisX - 9.25f, 1.1f - 9.8f), size = Size(18.5f, 19.6f), alpha = alpha)
        drawCircle(c.surface, radius = 3.1f, center = Offset(shineX, -3.5f), alpha = alpha)
    }
}

/** Confetti for the celebration, in artboard units around the face's centre. */
private fun DrawScope.drawConfetti(v: (PipProp) -> Float, c: SunupColors) {
    val alpha = a(v(PipProp.CONFETTI))
    if (alpha <= 0f) return
    node(
        x = 180f,
        y = v(PipProp.CONFETTI_Y),
        turn = v(PipProp.CONFETTI_TURN),
        sx = v(PipProp.CONFETTI_SCALE_X),
        sy = v(PipProp.CONFETTI_SCALE_Y),
    ) {
        for (piece in PipShapes.confetti) {
            val color = when (piece.tint) {
                Tint.CORAL -> c.pipConfetti
                Tint.INDIGO -> c.pipSparkle
                Tint.SUN -> c.sun
            }
            node(x = piece.x, y = piece.y, turn = piece.turn) {
                if (piece.round) {
                    drawCircle(color, radius = piece.w / 2f, center = Offset.Zero, alpha = alpha)
                } else {
                    drawRoundRect(color, topLeft = Offset(-piece.w / 2f, -piece.h / 2f), size = Size(piece.w, piece.h), cornerRadius = CornerRadius(2f), alpha = alpha)
                }
            }
        }
    }
}

/** Four-point sparkles, for a right answer and the wake-up. */
private fun DrawScope.drawSparkles(v: (PipProp) -> Float, c: SunupColors) {
    val alpha = a(v(PipProp.SPARKLES))
    if (alpha <= 0f) return
    node(x = 180f, y = 236f, turn = v(PipProp.SPARKLES_TURN), sx = v(PipProp.SPARKLES_SCALE_X), sy = v(PipProp.SPARKLES_SCALE_Y)) {
        for (s in PipShapes.sparkles) {
            node(x = s.x, y = s.y) {
                if (s.outline > 0f) {
                    drawPath(s.path, c.pipSparkle, alpha = alpha, style = Stroke(s.outline, join = StrokeJoin.Round))
                } else {
                    drawPath(s.path, c.pipSparkle, alpha = alpha)
                }
            }
        }
    }
}

/** The sleepy Zs, floating up from Pip's top right. */
private fun DrawScope.drawZzz(v: (PipProp) -> Float, c: SunupColors) {
    val group = a(v(PipProp.ZZZ))
    if (group <= 0f) return
    val s = Stroke(5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    node(x = 250f, y = 128f) {
        node(x = 0f, y = v(PipProp.Z1_Y), sx = 0.8f, sy = 0.8f) { drawPath(PipOutlines.z.path, c.pipSparkle, alpha = group * a(v(PipProp.Z1)), style = s) }
        node(x = 16f, y = v(PipProp.Z2_Y)) { drawPath(PipOutlines.z.path, c.pipSparkle, alpha = group * a(v(PipProp.Z2)), style = s) }
        node(x = 34f, y = v(PipProp.Z3_Y), sx = 1.2f, sy = 1.2f) { drawPath(PipOutlines.z.path, c.pipSparkle, alpha = group * a(v(PipProp.Z3)), style = s) }
    }
}

/**
 * One Rive node: moves to ([x], [y]), turns by [turn] radians, then scales, and draws [block]
 * in its own coordinates (Rive's order: translate, rotate, scale).
 */
private inline fun DrawScope.node(
    x: Float = 0f,
    y: Float = 0f,
    turn: Float = 0f,
    sx: Float = 1f,
    sy: Float = 1f,
    crossinline block: DrawScope.() -> Unit,
) {
    withTransform({
        translate(x, y)
        if (turn != 0f) rotate(turn * DEGREES_PER_RADIAN, pivot = Offset.Zero)
        if (sx != 1f || sy != 1f) scale(sx, sy, pivot = Offset.Zero)
    }) { block() }
}

private const val DEGREES_PER_RADIAN = (180.0 / PI).toFloat()

/** An opacity, kept between 0 and 1 (blends can't push it out, but be safe). */
private fun a(opacity: Float): Float = opacity.coerceIn(0f, 1f)

private enum class Tint { CORAL, INDIGO, SUN }

private class ConfettiPiece(val x: Float, val y: Float, val turn: Float, val w: Float, val h: Float, val tint: Tint, val round: Boolean = false)

private class Sparkle(val x: Float, val y: Float, val path: Path, val outline: Float = 0f)

/** Shapes that are not points paths in the Rive file: the face circle, sparkles, confetti. */
private object PipShapes {
    val face: Path = Path().apply { addOval(Rect(-58f, -58f, 58f, 58f)) }

    val sparkles = listOf(
        Sparkle(0f, -150f, star(26f)),
        Sparkle(112f, -104f, star(30f), outline = 3f),
        Sparkle(128f, 12f, star(20f)),
        Sparkle(-112f, -96f, star(18f), outline = 2.5f),
        Sparkle(-128f, 10f, star(22f)),
        Sparkle(-120f, 92f, star(26f), outline = 3f),
    )

    val confetti = listOf(
        ConfettiPiece(-128f, -118f, 0.5f, 7f, 14f, Tint.CORAL),
        ConfettiPiece(-60f, -158f, -0.4f, 7f, 14f, Tint.INDIGO),
        ConfettiPiece(40f, -166f, 0.9f, 7f, 14f, Tint.CORAL),
        ConfettiPiece(118f, -130f, -0.7f, 8f, 15f, Tint.SUN),
        ConfettiPiece(146f, -50f, 0.3f, 7f, 14f, Tint.INDIGO),
        ConfettiPiece(-150f, -40f, -0.9f, 8f, 15f, Tint.SUN),
        ConfettiPiece(-140f, 50f, 0.6f, 7f, 14f, Tint.SUN),
        ConfettiPiece(138f, 70f, -0.5f, 7f, 14f, Tint.CORAL),
        ConfettiPiece(96f, -172f, 0f, 7f, 7f, Tint.INDIGO, round = true),
        ConfettiPiece(-104f, -150f, 0f, 7f, 7f, Tint.SUN, round = true),
    )

    /** A four-point star [width] across, inner points at 35%, like the Rive file's sparkles. */
    private fun star(width: Float): Path {
        val outer = width / 2f
        val inner = outer * 0.35f
        val path = Path()
        for (i in 0 until 8) {
            val angle = -PI / 2 + i * PI / 4
            val r = if (i % 2 == 0) outer else inner
            val x = (r * cos(angle)).toFloat()
            val y = (r * sin(angle)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return path
    }
}
