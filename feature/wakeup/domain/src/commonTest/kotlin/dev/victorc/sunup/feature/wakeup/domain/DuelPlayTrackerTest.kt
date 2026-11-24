package dev.victorc.sunup.feature.wakeup.domain

import assertk.assertThat
import assertk.assertions.isEqualTo
import dev.victorc.sunup.core.domain.duel.DuelPlay
import kotlin.test.Test
import kotlin.time.Instant

class DuelPlayTrackerTest {

    private val start = Instant.parse("2026-11-26T07:00:00Z")

    @Test
    fun rightAndTime() {
        val tracker = DuelPlayTracker(cardCount = 3, startedAt = start)
        tracker.answered(0, rightFirstTry = true)
        tracker.answered(1, rightFirstTry = false)
        tracker.answered(2, rightFirstTry = true)
        val upAt = Instant.parse("2026-11-26T07:00:41Z")
        assertThat(tracker.finish(at = upAt, upAt = upAt))
            .isEqualTo(DuelPlay(right = 2, millis = 41_000, upAt = upAt, perCard = listOf(true, false, true)))
    }

    @Test
    fun stoppedHalfwayCountsWhatWasAnswered() {
        val tracker = DuelPlayTracker(cardCount = 3, startedAt = start)
        tracker.answered(0, rightFirstTry = true)
        assertThat(tracker.finish(at = Instant.parse("2026-11-26T07:00:20Z"), upAt = null))
            .isEqualTo(DuelPlay(right = 1, millis = 20_000, upAt = null, perCard = listOf(true, false, false)))
    }
}
