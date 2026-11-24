package dev.victorc.sunup.core.domain.duel

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

/**
 * Who won (spec "Duel rules"): more cards right on the first try, then less time; the same
 * both ways is a draw. Accepted and only one played: that one wins once the day is over.
 * Never accepted, or the cards never reached the friend's phone: nothing counts.
 */
object DuelScore {

    fun outcome(duel: Duel, today: LocalDate): DuelOutcome {
        val over = duel.day < today
        if (duel.status != DuelStatus.ACCEPTED || !duel.friendHasCards) {
            // On the day itself the friend can still accept and play.
            return if (over) DuelOutcome.NOT_ACCEPTED else DuelOutcome.WAITING
        }
        val mine = duel.mine
        val theirs = duel.theirs
        // Someone who didn't play sees the other's play only two days on (the server allows
        // for time zones), so "nobody played" waits until then.
        val surelyOver = duel.day < today.minus(DatePeriod(days = 1))
        return when {
            mine != null && theirs != null -> compare(mine, theirs)
            !over -> DuelOutcome.WAITING
            mine != null -> DuelOutcome.WON
            theirs != null -> DuelOutcome.LOST
            surelyOver -> DuelOutcome.NOBODY_PLAYED
            else -> DuelOutcome.WAITING
        }
    }

    /** Wins only (mine to theirs) against [opponentId], in [today]'s calendar month. */
    fun lead(duels: List<Duel>, opponentId: String, today: LocalDate): Pair<Int, Int> {
        val thisMonth = duels.filter {
            it.opponent.userId == opponentId && it.day.year == today.year && it.day.month == today.month
        }
        val outcomes = thisMonth.map { outcome(it, today) }
        return outcomes.count { it == DuelOutcome.WON } to outcomes.count { it == DuelOutcome.LOST }
    }

    private fun compare(mine: DuelPlay, theirs: DuelPlay): DuelOutcome = when {
        mine.right != theirs.right -> if (mine.right > theirs.right) DuelOutcome.WON else DuelOutcome.LOST
        mine.millis != theirs.millis -> if (mine.millis < theirs.millis) DuelOutcome.WON else DuelOutcome.LOST
        else -> DuelOutcome.DRAW
    }
}
