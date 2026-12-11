package dev.victorc.sunup.core.designsystem.components.pip

import assertk.assertThat
import assertk.assertions.isCloseTo
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isLessThan
import dev.victorc.sunup.core.designsystem.components.PipMood
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.test.Test

class PipMachineTest {

    /** Runs the machine for [seconds] in 60 fps steps, as a screen would. */
    private fun PipMachine.run(seconds: Double) {
        repeat((seconds * 60).roundToInt()) { advance(1 / 60.0) }
    }

    private fun PipMachine.shows(prop: PipProp): Float = value(prop)

    @Test
    fun startsInItsMoodWithoutWakingUp() {
        val pip = PipMachine(PipMood.SLEEPY)

        assertThat(pip.shows(PipProp.EYES_SLEEPY)).isEqualTo(1f)
        assertThat(pip.shows(PipProp.EYES_OPEN)).isEqualTo(0f)
        assertThat(pip.shows(PipProp.ZZZ)).isEqualTo(1f)
    }

    @Test
    fun leavingSleepyPlaysTheWakeUpThenTheNewMood() {
        val pip = PipMachine(PipMood.SLEEPY)
        pip.run(1.0)

        pip.mood = PipMood.AWAKE
        pip.run(0.15)
        assertThat(pip.shows(PipProp.EYES_SLEEPY)).isCloseTo(1f, 0.001f) // still yawning, frames 0-15

        pip.run(0.35)
        assertThat(pip.shows(PipProp.EYES_OPEN)).isCloseTo(1f, 0.001f) // eyes popped open
        assertThat(pip.shows(PipProp.MOUTH_OPEN)).isCloseTo(1f, 0.001f)

        pip.run(1.5)
        assertThat(pip.shows(PipProp.MOUTH_SMILE)).isCloseTo(1f, 0.001f) // the awake loop
        assertThat(pip.shows(PipProp.MOUTH_OPEN)).isCloseTo(0f, 0.001f)
        assertThat(pip.shows(PipProp.ZZZ)).isCloseTo(0f, 0.001f)
    }

    @Test
    fun aReactionPlaysThenSettlesBackIntoTheMood() {
        val pip = PipMachine(PipMood.AWAKE)

        pip.react(PipReaction.CORRECT)
        pip.run(0.1)
        assertThat(pip.shows(PipProp.MOUTH_OPEN)).isEqualTo(1f)
        assertThat(pip.shows(PipProp.MOUTH_SMILE)).isEqualTo(0f)

        pip.run(1.5)
        assertThat(pip.reacting).isFalse()
        assertThat(pip.shows(PipProp.MOUTH_OPEN)).isCloseTo(0f, 0.001f)
        assertThat(pip.shows(PipProp.MOUTH_SMILE)).isCloseTo(1f, 0.001f)
    }

    @Test
    fun theCelebrationSpinEndsOnAFullTurnAndNeverUnwinds() {
        val pip = PipMachine(PipMood.AWAKE)

        pip.react(PipReaction.CELEBRATE)
        pip.run(3.0)

        assertThat(pip.shows(PipProp.TWIRL)).isCloseTo((2 * PI).toFloat(), 0.001f)
    }

    @Test
    fun aWrongAnswerPutsAHandOnTheCheek() {
        val pip = PipMachine(PipMood.AWAKE)

        pip.react(PipReaction.WRONG)
        pip.run(0.3)

        assertThat(pip.shows(PipProp.HAND_FRONT_LEFT)).isEqualTo(1f)
        assertThat(pip.shows(PipProp.ARM_LEFT)).isEqualTo(0f)
        assertThat(pip.shows(PipProp.EYES_WINCE)).isEqualTo(1f)
        assertThat(pip.shows(PipProp.SWEAT)).isEqualTo(1f)
    }

    @Test
    fun happyRaisesTheArms() {
        val pip = PipMachine(PipMood.HAPPY)

        assertThat(pip.shows(PipProp.ARM_UP_LEFT)).isEqualTo(1f)
        assertThat(pip.shows(PipProp.ARM_LEFT)).isEqualTo(0f)
    }

    @Test
    fun withReducedMotionPipHoldsStill() {
        val pip = PipMachine(PipMood.AWAKE)

        pip.react(PipReaction.CELEBRATE)
        pip.run(0.5)

        assertThat(pip.value(PipProp.PIP_Y)).isLessThan(0f) // in the air
        assertThat(pip.value(PipProp.PIP_Y, still = true)).isEqualTo(0f)
        assertThat(pip.value(PipProp.CONFETTI, still = true)).isEqualTo(0f)
        assertThat(pip.value(PipProp.EYES_OPEN, still = true)).isEqualTo(1f) // the face still changes
    }
}
