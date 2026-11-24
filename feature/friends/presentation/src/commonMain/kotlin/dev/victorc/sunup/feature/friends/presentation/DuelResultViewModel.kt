package dev.victorc.sunup.feature.friends.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.duel.Duel
import dev.victorc.sunup.core.domain.duel.DuelOutcome
import dev.victorc.sunup.core.domain.duel.DuelPlay
import dev.victorc.sunup.core.domain.duel.DuelRepository
import dev.victorc.sunup.core.domain.duel.DuelScore
import dev.victorc.sunup.core.domain.friends.Person
import kotlin.time.Clock
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime

enum class DuelResultPhase { LOADING, SHOWN, GONE, PROBLEM }

/** One side: "3/3" and "41 s · up at 07:00" (or "stopped", "not played yet"). */
data class DuelSideUi(val name: String, val person: Person?, val score: String, val detail: String)

/** A card: its question, its answer (once it can't spoil anything), and who got it right first time. */
data class DuelCardRowUi(val question: String, val answer: String?, val mine: Boolean?, val theirs: Boolean?)

data class DuelResultState(
    val phase: DuelResultPhase = DuelResultPhase.LOADING,
    /** "Thursday · Spanish · same 3 cards". */
    val header: String = "",
    /** "You won", "Andrei won", "A draw", "Waiting for Andrei"… */
    val headline: String = "",
    val me: DuelSideUi = DuelSideUi("You", null, "–", ""),
    val them: DuelSideUi = DuelSideUi("", null, "–", ""),
    /** "You lead 4–3 this month"; null at 0–0. */
    val lead: String? = null,
    val cards: List<DuelCardRowUi> = emptyList(),
    /** Decided (won, lost, drawn): GG and Rematch make sense. */
    val decided: Boolean = false,
    val ggSent: Boolean = false,
    /** "Andrei sent GG". */
    val ggFromThem: String? = null,
    val message: String? = null,
)

sealed interface DuelResultAction {
    data object OnRematch : DuelResultAction
    data object OnSendGg : DuelResultAction
    data object OnRetry : DuelResultAction
    data object OnBack : DuelResultAction
}

sealed interface DuelResultEvent {
    data class OpenChallenge(val friendId: String, val name: String, val deckName: String) : DuelResultEvent
    data object Close : DuelResultEvent
}

/** The morning duel's result (mockup 19), seen when the app opens. No Share result yet. */
class DuelResultViewModel(
    private val duelId: String,
    private val duels: DuelRepository,
    private val clock: Clock,
    private val timeZone: () -> TimeZone,
) : ViewModel() {

    private val _state = MutableStateFlow(DuelResultState())
    val state: StateFlow<DuelResultState> = _state.asStateFlow()

    private val _events = Channel<DuelResultEvent>(Channel.BUFFERED)
    val events: Flow<DuelResultEvent> = _events.receiveAsFlow()

    private var duel: Duel? = null

    init {
        load()
    }

    fun onAction(action: DuelResultAction) {
        when (action) {
            DuelResultAction.OnRematch -> duel?.let {
                _events.trySend(DuelResultEvent.OpenChallenge(it.opponent.userId, it.opponent.name, it.deckName))
            }
            DuelResultAction.OnSendGg -> sendGg()
            DuelResultAction.OnRetry -> load()
            DuelResultAction.OnBack -> _events.trySend(DuelResultEvent.Close)
        }
    }

    private fun load() {
        viewModelScope.launch {
            _state.update { it.copy(phase = DuelResultPhase.LOADING, message = null) }
            val today = clock.now().toLocalDateTime(timeZone()).date
            // From the start of the month (for "You lead 4–3 this month"), and a little before.
            val from = minOf(LocalDate(today.year, today.month, 1), today.minus(DatePeriod(days = 7)))
            when (val result = duels.duels(from)) {
                is Result.Error -> _state.update { it.copy(phase = DuelResultPhase.PROBLEM, message = result.error.message()) }
                is Result.Success -> {
                    val found = result.data.firstOrNull { it.id == duelId }
                    if (found == null) {
                        _state.update { it.copy(phase = DuelResultPhase.GONE) }
                        return@launch
                    }
                    duel = found
                    show(found, result.data, today)
                }
            }
        }
    }

    private fun show(duel: Duel, all: List<Duel>, today: LocalDate) {
        val outcome = DuelScore.outcome(duel, today)
        val name = duel.opponent.name
        val decided = outcome == DuelOutcome.WON || outcome == DuelOutcome.LOST || outcome == DuelOutcome.DRAW
        // The answers only once they can't spoil the morning: I've played, or it's over.
        val showAnswers = duel.mine != null || outcome != DuelOutcome.WAITING
        val (wins, losses) = DuelScore.lead(all, duel.opponent.userId, today)
        _state.update {
            it.copy(
                phase = DuelResultPhase.SHOWN,
                header = "${duel.day.weekdayName()} · ${duel.deckName} · same 3 cards",
                headline = outcome.headline(name, duel.iChallenged, theyPlayed = duel.theirs != null),
                me = side("You", null, duel.mine, played = duel.mine != null),
                them = side(name, duel.opponent, duel.theirs, played = duel.theirs != null),
                lead = leadText(name, wins, losses),
                cards = duel.cards.mapIndexed { index, card ->
                    DuelCardRowUi(
                        question = card.content.question(),
                        answer = if (showAnswers) card.content.answer() else null,
                        mine = duel.mine?.perCard?.getOrNull(index),
                        theirs = duel.theirs?.perCard?.getOrNull(index),
                    )
                },
                decided = decided,
                ggSent = duel.ggSent,
                ggFromThem = if (duel.ggFromThem) "$name sent GG" else null,
            )
        }
    }

    private fun side(name: String, person: Person?, play: DuelPlay?, played: Boolean): DuelSideUi {
        if (!played || play == null) return DuelSideUi(name, person, "–", "not played yet")
        val seconds = "${(play.millis + 500) / 1000} s"
        val up = play.upAt?.let { "up at ${clockText(it, timeZone())}" } ?: "stopped"
        return DuelSideUi(name, person, "${play.right}/${play.perCard.size}", "$seconds · $up")
    }

    private fun leadText(name: String, wins: Int, losses: Int): String? = when {
        wins == 0 && losses == 0 -> null
        wins > losses -> "You lead $wins–$losses this month"
        losses > wins -> "$name leads $losses–$wins this month"
        else -> "$wins–$losses this month"
    }

    private fun sendGg() {
        val current = duel ?: return
        if (_state.value.ggSent) return
        _state.update { it.copy(ggSent = true) }
        viewModelScope.launch {
            val result = duels.sendGg(current.id)
            if (result is Result.Error) _state.update { it.copy(ggSent = false, message = result.error.message()) }
        }
    }
}
