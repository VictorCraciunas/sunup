package dev.victorc.sunup.core.designsystem.components.pip

import dev.victorc.sunup.core.designsystem.components.PipMood

/** A one-off reaction Pip plays over his mood, then settles back. */
enum class PipReaction {
    /** A jump with a tilt, arms thrown up, sparkles. */
    CORRECT,

    /** A hand to the cheek, a head shake, a sweat drop. Kind, never sad. */
    WRONG,

    /** A big jump with a full spin, arms up, confetti. */
    CELEBRATE,

    /** A jelly wobble, a giggle and a hug. Tapping Pip plays it. */
    POKE,
}

/**
 * Pip's state machine, the same as the Rive file's: three layers that run at once.
 *
 * - **Mood**: a loop per mood. Leaving sleepy always plays the wake-up first; after it,
 *   Pip lands in whatever mood is set. Moving between loops blends, as in Rive.
 * - **Reactions**: a one-shot over the mood. While it plays it wins; when it ends it blends
 *   back into the mood over 200 ms. A new reaction starts over at once.
 * - **Rays**: the edge turns slowly, always.
 *
 * Plain Kotlin, driven by [advance], so it can be tested without a screen.
 */
internal class PipMachine(initialMood: PipMood) {

    /** The mood the app asks for. Changes take effect on the next [advance]. */
    var mood: PipMood = initialMood

    private enum class MoodState(val clip: PipClip) {
        SLEEPY(PipClips.sleepy),
        WAKE_UP(PipClips.wakeUp),
        AWAKE(PipClips.awakeIdle),
        HAPPY(PipClips.happy),
    }

    /** A timeline being played, and how far in it is. */
    private class Playing(val clip: PipClip, var seconds: Double)

    private var moodState = stateFor(initialMood)
    private var moodSeconds = 0.0
    private var moodFrom: Playing? = null
    private var moodMix = 0.0
    private var moodMixLength = 0.0

    private var reaction: PipReaction? = null
    private var reactionSeconds = 0.0
    private var reactionOut: Playing? = null
    private var reactionOutMix = 0.0

    private var raysSeconds = 0.0

    private val values = FloatArray(PipProp.entries.size) { PipProp.entries[it].rest }
    private val scratchA = FloatArray(values.size)
    private val scratchB = FloatArray(values.size)

    init {
        compose()
    }

    /** True while a reaction is still playing (not counting the blend back). */
    val reacting: Boolean get() = reaction != null

    /** Plays [reaction] now, over whatever mood or reaction is showing. */
    fun react(reaction: PipReaction) {
        this.reaction = reaction
        reactionSeconds = 0.0
        reactionOut = null
    }

    /** Moves time on by [seconds] and works out every value. */
    fun advance(seconds: Double) {
        val dt = seconds.coerceAtLeast(0.0)
        moodSeconds += dt
        moodFrom?.let { from ->
            from.seconds += dt
            moodMix += dt
            if (moodMix >= moodMixLength) moodFrom = null
        }
        stepMood()

        reaction?.let { r ->
            reactionSeconds += dt
            val clip = clipFor(r)
            if (clip.finished(reactionSeconds)) {
                reactionOut = Playing(clip, reactionSeconds)
                reactionOutMix = 0.0
                reaction = null
            }
        } ?: reactionOut?.let {
            reactionOutMix += dt
            if (reactionOutMix >= REACTION_BLEND_OUT) reactionOut = null
        }

        raysSeconds += dt
        compose()
    }

    /** The current value of [prop]; with [still], the reduced-motion value. */
    fun value(prop: PipProp, still: Boolean = false): Float = if (still) prop.still ?: values[prop.ordinal] else values[prop.ordinal]

    private fun stepMood() {
        val next: Pair<MoodState, Double>? = when (moodState) {
            MoodState.SLEEPY -> if (mood != PipMood.SLEEPY) MoodState.WAKE_UP to 0.10 else null
            MoodState.WAKE_UP -> if (MoodState.WAKE_UP.clip.finished(moodSeconds)) {
                when (mood) {
                    PipMood.SLEEPY -> MoodState.SLEEPY to 0.40
                    PipMood.AWAKE -> MoodState.AWAKE to 0.15
                    PipMood.HAPPY -> MoodState.HAPPY to 0.15
                }
            } else {
                null
            }
            MoodState.AWAKE -> when (mood) {
                PipMood.SLEEPY -> MoodState.SLEEPY to 0.50
                PipMood.HAPPY -> MoodState.HAPPY to 0.20
                PipMood.AWAKE -> null
            }
            MoodState.HAPPY -> when (mood) {
                PipMood.SLEEPY -> MoodState.SLEEPY to 0.50
                PipMood.AWAKE -> MoodState.AWAKE to 0.20
                PipMood.HAPPY -> null
            }
        }
        if (next != null) {
            moodFrom = Playing(moodState.clip, moodSeconds)
            moodMix = 0.0
            moodMixLength = next.second
            moodState = next.first
            moodSeconds = 0.0
        }
    }

    /**
     * Builds this frame's values on top of the last frame's, as Rive does: a property no
     * timeline keys right now keeps its last value (so the celebration spin never unwinds).
     */
    private fun compose() {
        val from = moodFrom
        if (from != null && moodMixLength > 0.0) {
            values.copyInto(scratchA)
            values.copyInto(scratchB)
            from.clip.apply(from.seconds, scratchA)
            moodState.clip.apply(moodSeconds, scratchB)
            val m = (moodMix / moodMixLength).toFloat().coerceIn(0f, 1f)
            for (i in values.indices) values[i] = scratchA[i] + (scratchB[i] - scratchA[i]) * m
        } else {
            moodState.clip.apply(moodSeconds, values)
        }

        val r = reaction
        val out = reactionOut
        if (r != null) {
            clipFor(r).apply(reactionSeconds, values)
        } else if (out != null) {
            values.copyInto(scratchA)
            out.clip.apply(out.seconds, scratchA)
            val m = (reactionOutMix / REACTION_BLEND_OUT).toFloat().coerceIn(0f, 1f)
            for (prop in out.clip.props) {
                val i = prop.ordinal
                values[i] = scratchA[i] + (values[i] - scratchA[i]) * m
            }
        }

        PipClips.raysTurn.apply(raysSeconds, values)
    }

    private companion object {
        /** Seconds a reaction takes to blend back into the mood. */
        const val REACTION_BLEND_OUT = 0.2

        fun stateFor(mood: PipMood): MoodState = when (mood) {
            PipMood.SLEEPY -> MoodState.SLEEPY
            PipMood.AWAKE -> MoodState.AWAKE
            PipMood.HAPPY -> MoodState.HAPPY
        }

        fun clipFor(reaction: PipReaction): PipClip = when (reaction) {
            PipReaction.CORRECT -> PipClips.correct
            PipReaction.WRONG -> PipClips.wrong
            PipReaction.CELEBRATE -> PipClips.celebrate
            PipReaction.POKE -> PipClips.poke
        }
    }
}
