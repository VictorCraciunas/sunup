package dev.victorc.sunup.feature.alarms.presentation

import dev.victorc.sunup.core.domain.duel.Duel
import dev.victorc.sunup.core.domain.duel.DuelOutcome
import dev.victorc.sunup.core.domain.duel.DuelScore
import dev.victorc.sunup.core.domain.duel.DuelStatus
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

/** Home's duel card: a challenge waiting for an answer, or a result that came in. [incoming]: opens the challenge. */
data class HomeDuelUi(val duelId: String, val title: String, val incoming: Boolean)

/** A challenge to answer first; else a duel decided today or yesterday; else nothing. */
internal fun homeDuel(duels: List<Duel>, today: LocalDate): HomeDuelUi? {
    duels.firstOrNull { !it.iChallenged && it.status == DuelStatus.WAITING && it.day >= today }?.let {
        val day = if (it.day == today) "today" else "tomorrow"
        return HomeDuelUi(it.id, "${it.opponent.name} challenges you $day", incoming = true)
    }
    val yesterday = today.minus(DatePeriod(days = 1))
    for (duel in duels.filter { it.day == today || it.day == yesterday }) {
        val name = duel.opponent.name
        val text = when (DuelScore.outcome(duel, today)) {
            DuelOutcome.WON -> "You won vs $name"
            DuelOutcome.LOST -> "$name won"
            DuelOutcome.DRAW -> "A draw with $name"
            else -> null
        } ?: continue
        return HomeDuelUi(duel.id, "Duel result · $text", incoming = false)
    }
    return null
}
