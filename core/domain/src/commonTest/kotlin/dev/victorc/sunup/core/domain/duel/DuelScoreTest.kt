package dev.victorc.sunup.core.domain.duel

import assertk.assertThat
import assertk.assertions.isEqualTo
import dev.victorc.sunup.core.domain.account.AvatarColor
import dev.victorc.sunup.core.domain.friends.Person
import kotlin.test.Test
import kotlinx.datetime.LocalDate

class DuelScoreTest {

    private val today = LocalDate(2026, 11, 26)
    private val yesterday = LocalDate(2026, 11, 25)
    private val andrei = Person("u2", "Andrei", "andrei", AvatarColor.SKY)
    private val ioana = Person("u3", "Ioana", "ioana", AvatarColor.LEAF)

    private fun play(right: Int, seconds: Int) = DuelPlay(right, seconds * 1000L, upAt = null, perCard = List(3) { it < right })

    private fun duel(
        mine: DuelPlay?,
        theirs: DuelPlay?,
        day: LocalDate = today,
        status: DuelStatus = DuelStatus.ACCEPTED,
        opponent: Person = andrei,
        friendHasCards: Boolean = true,
    ) = Duel(
        id = "d-${day}-${mine?.right}-${theirs?.right}-${opponent.userId}",
        opponent = opponent,
        iChallenged = true,
        day = day,
        deckName = "Spanish",
        cards = emptyList(),
        status = status,
        mine = mine,
        theirs = theirs,
        ggFromThem = false,
        ggSent = false,
        alwaysAccept = false,
        friendHasCards = friendHasCards,
    )

    @Test
    fun moreRightWins() {
        assertThat(DuelScore.outcome(duel(play(3, 41), play(2, 58)), today)).isEqualTo(DuelOutcome.WON)
        assertThat(DuelScore.outcome(duel(play(2, 58), play(3, 41)), today)).isEqualTo(DuelOutcome.LOST)
    }

    @Test
    fun timeBreaksATie() {
        assertThat(DuelScore.outcome(duel(play(2, 40), play(2, 50)), today)).isEqualTo(DuelOutcome.WON)
        assertThat(DuelScore.outcome(duel(play(2, 50), play(2, 40)), today)).isEqualTo(DuelOutcome.LOST)
    }

    @Test
    fun sameBothWaysIsADraw() {
        assertThat(DuelScore.outcome(duel(play(2, 45), play(2, 45)), today)).isEqualTo(DuelOutcome.DRAW)
    }

    @Test
    fun theirsOnlyAfterTheDay() {
        // Accepted, only I played: they still have the rest of the day.
        assertThat(DuelScore.outcome(duel(play(3, 41), null, day = today), today)).isEqualTo(DuelOutcome.WAITING)
        // The day is over: "Andrei didn't play".
        assertThat(DuelScore.outcome(duel(play(3, 41), null, day = yesterday), today)).isEqualTo(DuelOutcome.WON)
        assertThat(DuelScore.outcome(duel(null, play(1, 30), day = yesterday), today)).isEqualTo(DuelOutcome.LOST)
    }

    @Test
    fun notAcceptedNeverCounts() {
        assertThat(DuelScore.outcome(duel(play(3, 41), null, day = yesterday, status = DuelStatus.WAITING), today))
            .isEqualTo(DuelOutcome.NOT_ACCEPTED)
        // On the day itself they can still accept and play.
        assertThat(DuelScore.outcome(duel(play(3, 41), null, day = today, status = DuelStatus.WAITING), today))
            .isEqualTo(DuelOutcome.WAITING)
        assertThat(DuelScore.outcome(duel(null, null, day = today, status = DuelStatus.WAITING), today))
            .isEqualTo(DuelOutcome.WAITING)
        assertThat(DuelScore.outcome(duel(null, null, day = yesterday, status = DuelStatus.DECLINED), today))
            .isEqualTo(DuelOutcome.NOT_ACCEPTED)
    }

    @Test
    fun cardsThatNeverReachedTheFriendDontCount() {
        // Accepted by itself, but the friend never opened Sunup, so their morning had the usual cards.
        val duel = duel(play(3, 41), null, day = yesterday, friendHasCards = false)
        assertThat(DuelScore.outcome(duel, today)).isEqualTo(DuelOutcome.NOT_ACCEPTED)
        assertThat(DuelScore.outcome(duel.copy(day = today), today)).isEqualTo(DuelOutcome.WAITING)
    }

    @Test
    fun nobodyPlayed() {
        // The server shows their play to someone who didn't play only two days on (time zones):
        // the day after, it may still be hidden, so it isn't "nobody played" yet.
        assertThat(DuelScore.outcome(duel(null, null, day = yesterday), today)).isEqualTo(DuelOutcome.WAITING)
        assertThat(DuelScore.outcome(duel(null, null, day = LocalDate(2026, 11, 24)), today)).isEqualTo(DuelOutcome.NOBODY_PLAYED)
        assertThat(DuelScore.outcome(duel(null, null, day = today), today)).isEqualTo(DuelOutcome.WAITING)
    }

    @Test
    fun leadCountsWinsThisMonth() {
        val duels = listOf(
            duel(play(3, 40), play(2, 40), day = LocalDate(2026, 11, 3)), // won
            duel(play(3, 40), play(1, 40), day = LocalDate(2026, 11, 10)), // won
            duel(play(1, 40), play(2, 40), day = LocalDate(2026, 11, 12)), // lost
            duel(play(2, 40), play(2, 40), day = LocalDate(2026, 11, 14)), // draw
            duel(play(3, 40), play(0, 40), day = LocalDate(2026, 10, 30)), // October: not this month
            duel(play(3, 40), play(0, 40), day = LocalDate(2026, 11, 15), opponent = ioana), // someone else
        )
        assertThat(DuelScore.lead(duels, opponentId = "u2", today = today)).isEqualTo(2 to 1)
    }
}
