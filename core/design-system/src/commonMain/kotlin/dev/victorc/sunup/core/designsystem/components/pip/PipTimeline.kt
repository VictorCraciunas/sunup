package dev.victorc.sunup.core.designsystem.components.pip

import androidx.compose.animation.core.CubicBezierEasing
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/** Rive timelines run at 60 frames a second. */
internal const val PIP_FPS = 60f

/**
 * How a value travels from one key to the next. As in Rive, the ease sits on the key the
 * value leaves, and the last key's ease is never read.
 */
internal sealed interface Ease {
    /** Maps the time between two keys (0 to 1) to how far the value has gone (may overshoot). */
    fun transform(fraction: Float): Float

    /** Snaps: the value stays put until the next key. */
    data object Hold : Ease {
        override fun transform(fraction: Float): Float = 0f
    }

    data object Linear : Ease {
        override fun transform(fraction: Float): Float = fraction
    }

    /** A CSS-style cubic-bezier, the same four numbers as Rive's CubicEaseInterpolator. */
    data class Cubic(val x1: Float, val y1: Float, val x2: Float, val y2: Float) : Ease {
        private val easing = CubicBezierEasing(x1, y1, x2, y2)
        override fun transform(fraction: Float): Float = easing.transform(fraction)
    }

    /** Rive's elastic ease-out: overshoots and settles, like a spring. */
    data class ElasticOut(val amplitude: Float, val period: Float) : Ease {
        private val shift = if (amplitude < 1f) period / 4f else (period / (2 * PI) * asin(1.0 / amplitude)).toFloat()

        override fun transform(fraction: Float): Float {
            if (fraction <= 0f) return 0f
            if (fraction >= 1f) return 1f
            val a = max(1f, amplitude)
            return (a * 2.0.pow(-10.0 * fraction) * sin((fraction - shift) * 2 * PI / period)).toFloat() + 1f
        }
    }

    companion object {
        val EASE_IN_OUT = Cubic(0.42f, 0f, 0.58f, 1f)
        val EASE_OUT = Cubic(0f, 0f, 0.58f, 1f)
        val EASE_IN = Cubic(0.42f, 0f, 1f, 1f)

        /** Fast out, long soft landing (the sparkle and confetti bursts). */
        val EASE_OUT_SOFT = Cubic(0f, 0f, 0.2f, 1f)

        /** The celebration spin: slow start, quick middle, soft stop. */
        val TWIRL_EASE = Cubic(0.5f, 0f, 0.3f, 1f)
    }
}

/** One key: at [frame] the property is [value]; [ease] shapes the way to the next key. */
internal data class Key(val frame: Int, val value: Float, val ease: Ease)

/** The keys of one property in one timeline, in frame order. */
internal class Track(val prop: PipProp, vararg keys: Key) {
    val keys: List<Key> = keys.toList()

    /** The value at [frame] (fractional): the first key before it, the last after it. */
    fun valueAt(frame: Float): Float {
        val first = keys.first()
        if (frame <= first.frame) return first.value
        for (i in 0 until keys.size - 1) {
            val a = keys[i]
            val b = keys[i + 1]
            if (frame < b.frame) {
                val fraction = (frame - a.frame) / (b.frame - a.frame)
                return a.value + (b.value - a.value) * a.ease.transform(fraction)
            }
        }
        return keys.last().value
    }
}

/** One Rive timeline: [frames] long at 60 a second, looping or played once and held. */
internal class PipClip(
    val name: String,
    val frames: Int,
    val loops: Boolean,
    val tracks: List<Track>,
) {
    val props: Set<PipProp> = tracks.mapTo(mutableSetOf()) { it.prop }

    /** True once a one-shot timeline has played through. */
    fun finished(seconds: Double): Boolean = !loops && seconds * PIP_FPS >= frames

    /** Writes every property this timeline keys, at [seconds] in, into [values]. */
    fun apply(seconds: Double, values: FloatArray) {
        val raw = (seconds * PIP_FPS).toFloat()
        val frame = if (loops) raw % frames else raw.coerceAtMost(frames.toFloat())
        for (track in tracks) values[track.prop.ordinal] = track.valueAt(frame)
    }
}
