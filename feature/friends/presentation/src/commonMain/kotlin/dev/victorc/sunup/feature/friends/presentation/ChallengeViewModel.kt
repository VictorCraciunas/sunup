package dev.victorc.sunup.feature.friends.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.duel.DuelCard
import dev.victorc.sunup.core.domain.duel.DuelCardSource
import dev.victorc.sunup.core.domain.duel.DuelRepository
import dev.victorc.sunup.core.domain.duel.LocalDuel
import dev.victorc.sunup.core.domain.duel.LocalDuelRepository
import dev.victorc.sunup.core.domain.duel.SendOutcome
import dev.victorc.sunup.core.domain.learning.DeckRepository
import dev.victorc.sunup.core.domain.wakeup.WakeAlarmRepository
import dev.victorc.sunup.core.domain.wakeup.firstAlarmOn
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

data class DeckChoiceUi(val id: String, val name: String)

data class ChallengeState(
    val friendName: String,
    val decks: List<DeckChoiceUi> = emptyList(),
    val deckId: String? = null,
    /** The 3 questions, as the friend will see them. */
    val questions: List<String> = emptyList(),
    /** "07:00": your first alarm tomorrow, which plays the duel; null when there's none. */
    val alarmTime: String? = null,
    val loading: Boolean = true,
    val sending: Boolean = false,
    val sent: SendOutcome? = null,
    val message: String? = null,
) {
    val canSend: Boolean get() = questions.size == 3 && alarmTime != null && !sending && sent == null
}

sealed interface ChallengeAction {
    data class OnPickDeck(val deckId: String) : ChallengeAction
    data object OnShuffle : ChallengeAction
    data object OnSend : ChallengeAction
    data object OnBack : ChallengeAction
}

sealed interface ChallengeEvent {
    data object Close : ChallengeEvent
}

/**
 * Challenge a friend for tomorrow (mockup 17, the duel only): pick one of your decks (maps
 * too), see the 3 cards, send. Your phone keeps the cards at once: your next morning plays
 * them whether or not the friend accepts (nothing is pushed, so it can't know).
 */
class ChallengeViewModel(
    private val friendId: String,
    friendName: String,
    private val deckName: String?,
    private val decks: DeckRepository,
    private val cards: DuelCardSource,
    private val alarms: WakeAlarmRepository,
    private val duels: DuelRepository,
    private val local: LocalDuelRepository,
    private val seen: FriendRequestsSeen,
    private val clock: Clock,
    private val timeZone: () -> TimeZone,
) : ViewModel() {

    private val _state = MutableStateFlow(ChallengeState(friendName = friendName))
    val state: StateFlow<ChallengeState> = _state.asStateFlow()

    private val _events = Channel<ChallengeEvent>(Channel.BUFFERED)
    val events: Flow<ChallengeEvent> = _events.receiveAsFlow()

    private var picked: List<DuelCard> = emptyList()
    private var pickJob: Job? = null

    private val now get() = clock.now().toLocalDateTime(timeZone())
    private val tomorrow get() = now.date.plus(DatePeriod(days = 1))

    init {
        viewModelScope.launch {
            val all = safely { decks.observeDecks().first() }.orEmpty()
            val time = safely { firstAlarmOn(alarms.observeAll().first(), tomorrow, now) }
            _state.update {
                it.copy(decks = all.map { deck -> DeckChoiceUi(deck.id, deck.name) }, alarmTime = time?.text(), loading = false)
            }
            // Rematch: the same deck (its name as the server keeps it), new cards.
            all.firstOrNull { shortName(it.name) == deckName }?.let { pick(it.id) }
        }
    }

    fun onAction(action: ChallengeAction) {
        when (action) {
            is ChallengeAction.OnPickDeck -> startPick(action.deckId)
            ChallengeAction.OnShuffle -> _state.value.deckId?.let { startPick(it) }
            ChallengeAction.OnSend -> send()
            ChallengeAction.OnBack -> _events.trySend(ChallengeEvent.Close)
        }
    }

    /** The last tap wins: a slower pick for another deck can't land after it. */
    private fun startPick(deckId: String) {
        pickJob?.cancel()
        pickJob = viewModelScope.launch { pick(deckId) }
    }

    private suspend fun pick(deckId: String) {
        if (_state.value.sent != null) return
        _state.update { it.copy(deckId = deckId, message = null) }
        val three = safely { cards.pick(deckId) }
        picked = three.orEmpty()
        _state.update {
            it.copy(
                questions = picked.map { card -> card.content.question() },
                message = if (three == null) "This deck needs 3 cards to duel." else null,
            )
        }
    }

    private fun send() {
        val current = _state.value
        if (!current.canSend) return
        val deck = current.decks.firstOrNull { it.id == current.deckId } ?: return
        val deckName = shortName(deck.name)
        val day = tomorrow
        val chosen = picked
        _state.update { it.copy(sending = true, message = null) }
        viewModelScope.launch {
            when (val result = duels.send(friendId, day, deckName, chosen)) {
                is Result.Success -> {
                    val id = result.data.duelId
                    if (result.data.outcome == SendOutcome.BUSY || id == null) {
                        _state.update { it.copy(sending = false, message = "Already dueling tomorrow") }
                        return@launch
                    }
                    // Mine to play tomorrow, with my notes so my progress moves.
                    local.save(LocalDuel(id, day, deckName, current.friendName, iChallenged = true, cards = chosen))
                    seen.changed()
                    _state.update { it.copy(sending = false, sent = result.data.outcome) }
                }
                is Result.Error -> _state.update { it.copy(sending = false, message = result.error.message()) }
            }
        }
    }

    /** The server keeps a deck name of 60 characters at most. */
    private fun shortName(name: String) = name.trim().take(MAX_DECK_NAME)

    private suspend fun <T> safely(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
}

private const val MAX_DECK_NAME = 60
