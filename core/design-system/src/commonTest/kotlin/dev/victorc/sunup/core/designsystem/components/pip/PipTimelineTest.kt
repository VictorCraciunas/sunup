package dev.victorc.sunup.core.designsystem.components.pip

import assertk.assertThat
import assertk.assertions.isCloseTo
import assertk.assertions.isEqualTo
import assertk.assertions.isGreaterThan
import dev.victorc.sunup.core.designsystem.components.pip.Ease.Hold
import dev.victorc.sunup.core.designsystem.components.pip.Ease.Linear
import kotlin.test.Test

class PipTimelineTest {

    @Test
    fun holdKeepsTheValueUntilTheNextKey() {
        val track = Track(PipProp.PIP_Y, Key(0, 0f, Hold), Key(10, 5f, Hold))

        assertThat(track.valueAt(9.9f)).isEqualTo(0f)
        assertThat(track.valueAt(10f)).isEqualTo(5f)
    }

    @Test
    fun linearIsHalfwayAtTheMiddle() {
        val track = Track(PipProp.PIP_Y, Key(0, 0f, Linear), Key(10, 10f, Hold))

        assertThat(track.valueAt(5f)).isCloseTo(5f, 0.001f)
    }

    @Test
    fun beforeTheFirstKeyAndAfterTheLastTheValueHolds() {
        val track = Track(PipProp.PIP_Y, Key(10, 1f, Linear), Key(20, 3f, Hold))

        assertThat(track.valueAt(0f)).isEqualTo(1f)
        assertThat(track.valueAt(99f)).isEqualTo(3f)
    }

    @Test
    fun easeInOutIsSymmetric() {
        assertThat(Ease.EASE_IN_OUT.transform(0.5f)).isCloseTo(0.5f, 0.001f)
        assertThat(Ease.EASE_IN_OUT.transform(0.25f)).isCloseTo(1f - Ease.EASE_IN_OUT.transform(0.75f), 0.001f)
    }

    @Test
    fun elasticOvershootsAndSettlesOnTheTarget() {
        val elastic = Ease.ElasticOut(amplitude = 1f, period = 0.5f)
        val overshoot = (1..99).maxOf { elastic.transform(it / 100f) }

        assertThat(overshoot).isGreaterThan(1f)
        assertThat(elastic.transform(0f)).isEqualTo(0f)
        assertThat(elastic.transform(1f)).isEqualTo(1f)
    }

    @Test
    fun aLoopingTimelineStartsAgain() {
        val clip = PipClips.awakeIdle
        val first = FloatArray(PipProp.entries.size)
        val again = FloatArray(PipProp.entries.size)

        clip.apply(seconds = 10 / 60.0, values = first)
        clip.apply(seconds = (clip.frames + 10) / 60.0, values = again)

        assertThat(again[PipProp.PIP_SCALE_Y.ordinal]).isCloseTo(first[PipProp.PIP_SCALE_Y.ordinal], 0.0001f)
    }

    @Test
    fun aOneShotTimelineHoldsItsLastFrame() {
        val clip = PipClips.celebrate
        val end = FloatArray(PipProp.entries.size)
        val later = FloatArray(PipProp.entries.size)

        clip.apply(seconds = clip.frames / 60.0, values = end)
        clip.apply(seconds = 10.0, values = later)

        assertThat(later[PipProp.TWIRL.ordinal]).isEqualTo(end[PipProp.TWIRL.ordinal])
    }
}
