package dev.victorc.sunup.feature.wakeup.domain

import dev.victorc.sunup.core.domain.duel.DuelPlay
import kotlin.time.Instant

/**
 * A duel being played this morning: which of its cards were right on the first try, and the
 * time from the first card shown ([startedAt]) to the last answer. Emergency stop finishes it
 * early: the cards not answered count as wrong, and there's no wake-up time.
 */
class DuelPlayTracker(cardCount: Int, private val startedAt: Instant) {
    private val right = BooleanArray(cardCount)

    fun answered(index: Int, rightFirstTry: Boolean) {
        if (index in right.indices) right[index] = rightFirstTry
    }

    fun finish(at: Instant, upAt: Instant?): DuelPlay = DuelPlay(
        right = right.count { it },
        millis = (at - startedAt).inWholeMilliseconds.coerceAtLeast(0),
        upAt = upAt,
        perCard = right.toList(),
    )
}
