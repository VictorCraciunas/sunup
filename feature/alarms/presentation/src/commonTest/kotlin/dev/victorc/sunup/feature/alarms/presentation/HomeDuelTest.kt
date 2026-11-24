package dev.victorc.sunup.feature.alarms.presentation

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import dev.victorc.sunup.core.domain.account.AvatarColor
import dev.victorc.sunup.core.domain.duel.Duel
import dev.victorc.sunup.core.domain.duel.DuelPlay
import dev.victorc.sunup.core.domain.duel.DuelStatus
import dev.victorc.sunup.core.domain.friends.Person
import kotlin.test.Test
import kotlinx.datetime.LocalDate

/** Home's duel card: what it says, and which duel it opens. */
class HomeDuelTest {

    private val today = LocalDate(2026, 11, 25)
    private val andrei = Person("u2", "Andrei", "andrei", AvatarColor.SKY)
    private val win = DuelPlay(3, 40_000, null, listOf(true, true, true))
    private val loss = DuelPlay(1, 40_000, null, listOf(true, false, false))

    private fun duel(id: String, day: LocalDate, status: DuelStatus, iChallenged: Boolean, mine: DuelPlay? = null, theirs: DuelPlay? = null) =
        Duel(id, andrei, iChallenged, day, "Spanish", emptyList(), status, mine, theirs, false, false, false)

    @Test
    fun anIncomingChallengeShowsOnHome() {
        val card = homeDuel(listOf(duel("c1", LocalDate(2026, 11, 26), DuelStatus.WAITING, iChallenged = false)), today)
        assertThat(card).isEqualTo(HomeDuelUi("c1", "Andrei challenges you tomorrow", incoming = true))
    }

    @Test
    fun aFinishedDuelShowsItsResult() {
        val card = homeDuel(listOf(duel("r1", today, DuelStatus.ACCEPTED, iChallenged = true, mine = win, theirs = loss)), today)
        assertThat(card).isEqualTo(HomeDuelUi("r1", "Duel result · You won vs Andrei", incoming = false))
    }

    @Test
    fun nothingToShow() {
        assertThat(homeDuel(listOf(duel("m1", LocalDate(2026, 11, 26), DuelStatus.WAITING, iChallenged = true)), today)).isNull()
    }
}
