package dev.victorc.sunup.feature.friends.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.duel.AnswerOutcome
import dev.victorc.sunup.core.domain.duel.Duel
import dev.victorc.sunup.core.domain.duel.DuelRepository
import dev.victorc.sunup.core.domain.duel.DuelStatus
import dev.victorc.sunup.core.domain.duel.LocalDuel
import dev.victorc.sunup.core.domain.duel.LocalDuelRepository
import dev.victorc.sunup.core.domain.friends.FriendsRepository
import dev.victorc.sunup.core.domain.wakeup.WakeAlarmRepository
import dev.victorc.sunup.core.domain.wakeup.firstAlarmOn
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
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
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime

/** ASK: Accept / Not tomorrow. ACCEPTED: "Added to your 7:00 wake-up". DECLINED: "No problem" with Undo. */
enum class IncomingPhase { LOADING, ASK, ACCEPTED, DECLINED, GONE, PROBLEM }

data class IncomingState(
    val phase: IncomingPhase = IncomingPhase.LOADING,
    val name: String = "",
    val opponentId: String = "",
    val deckName: String = "",
    /** "Andrei challenges you tomorrow · 3 cards · Spanish". */
    val title: String = "",
    /** "tomorrow" or "today". */
    val dayWord: String = "tomorrow",
    /** The questions only: the answers are never shown before the morning. */
    val questions: List<String> = emptyList(),
    /** "07:00": the alarm that will play it; null when there's no alarm that day. */
    val alarmTime: String? = null,
    val alwaysAccept: Boolean = false,
    val busy: Boolean = false,
    val confirmingBlock: Boolean = false,
    val reported: Boolean = false,
    val message: String? = null,
) {
    val canAccept: Boolean get() = alarmTime != null && !busy
}

sealed interface IncomingAction {
    data object OnAccept : IncomingAction
    data object OnDecline : IncomingAction
    data class OnAlwaysAccept(val on: Boolean) : IncomingAction
    data object OnBlock : IncomingAction
    data object OnConfirmBlock : IncomingAction
    data object OnCancelBlock : IncomingAction
    data object OnReport : IncomingAction
    data object OnRetry : IncomingAction
    data object OnClose : IncomingAction
}

sealed interface IncomingEvent {
    data object Close : IncomingEvent
}

/**
 * A challenge from a friend (mockup 18): the questions (never the answers), Accept for
 * tomorrow / Not tomorrow (silent, with Undo), Always accept from them, Block, Report. Accepting
 * brings the 3 cards onto the phone at once, so the morning needs no internet.
 */
class IncomingDuelViewModel(
    private val duelId: String,
    private val duels: DuelRepository,
    private val local: LocalDuelRepository,
    private val friends: FriendsRepository,
    private val alarms: WakeAlarmRepository,
    private val seen: FriendRequestsSeen,
    private val clock: Clock,
    private val timeZone: () -> TimeZone,
) : ViewModel() {

    private val _state = MutableStateFlow(IncomingState())
    val state: StateFlow<IncomingState> = _state.asStateFlow()

    private val _events = Channel<IncomingEvent>(Channel.BUFFERED)
    val events: Flow<IncomingEvent> = _events.receiveAsFlow()

    private var duel: Duel? = null

    init {
        load()
    }

    fun onAction(action: IncomingAction) {
        when (action) {
            IncomingAction.OnAccept -> answer(accept = true)
            IncomingAction.OnDecline -> answer(accept = false)
            is IncomingAction.OnAlwaysAccept -> alwaysAccept(action.on)
            IncomingAction.OnBlock -> _state.update { it.copy(confirmingBlock = true) }
            IncomingAction.OnCancelBlock -> _state.update { it.copy(confirmingBlock = false) }
            IncomingAction.OnConfirmBlock -> block()
            IncomingAction.OnReport -> report()
            IncomingAction.OnRetry -> load()
            IncomingAction.OnClose -> _events.trySend(IncomingEvent.Close)
        }
    }

    private fun load() {
        viewModelScope.launch {
            _state.update { it.copy(phase = IncomingPhase.LOADING, message = null) }
            val now = clock.now().toLocalDateTime(timeZone())
            val today = now.date
            when (val result = duels.duels(today.minus(DatePeriod(days = 1)))) {
                is Result.Error -> _state.update { it.copy(phase = IncomingPhase.PROBLEM, message = result.error.message()) }
                is Result.Success -> {
                    val found = result.data.firstOrNull { it.id == duelId && !it.iChallenged }
                    if (found == null || found.day < today) {
                        _state.update { it.copy(phase = IncomingPhase.GONE) }
                        return@launch
                    }
                    duel = found
                    val time = try {
                        firstAlarmOn(alarms.observeAll().first(), found.day, now)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        null
                    }
                    val day = if (found.day == today) "today" else "tomorrow"
                    _state.update {
                        it.copy(
                            phase = when (found.status) {
                                DuelStatus.ACCEPTED -> IncomingPhase.ACCEPTED
                                DuelStatus.DECLINED -> IncomingPhase.DECLINED
                                DuelStatus.WAITING -> IncomingPhase.ASK
                            },
                            name = found.opponent.name,
                            opponentId = found.opponent.userId,
                            deckName = found.deckName,
                            title = "${found.opponent.name} challenges you $day · 3 cards · ${found.deckName}",
                            dayWord = day,
                            questions = found.cards.map { card -> card.content.question() },
                            alarmTime = time?.text(),
                            alwaysAccept = found.alwaysAccept,
                        )
                    }
                    // Accepted (by itself, say): make sure the cards are on the phone.
                    if (found.status == DuelStatus.ACCEPTED && found.mine == null) keepOnPhone(found)
                }
            }
        }
    }

    private fun answer(accept: Boolean) {
        val current = duel ?: return
        if (_state.value.busy || (accept && !_state.value.canAccept)) return
        _state.update { it.copy(busy = true, message = null) }
        viewModelScope.launch {
            when (val result = duels.answer(current.id, accept)) {
                is Result.Error -> _state.update { it.copy(busy = false, message = result.error.message()) }
                is Result.Success -> {
                    seen.changed()
                    when (result.data) {
                        AnswerOutcome.ACCEPTED -> {
                            keepOnPhone(current)
                            _state.update { it.copy(busy = false, phase = IncomingPhase.ACCEPTED) }
                        }
                        AnswerOutcome.DECLINED -> {
                            local.remove(current.id)
                            _state.update { it.copy(busy = false, phase = IncomingPhase.DECLINED) }
                        }
                        AnswerOutcome.BUSY -> _state.update {
                            it.copy(busy = false, message = "Already dueling ${it.dayWord}")
                        }
                        AnswerOutcome.GONE -> _state.update { it.copy(busy = false, phase = IncomingPhase.GONE) }
                    }
                }
            }
        }
    }

    /** The friend's copy: the cards aren't theirs, so no notes. Then the duel counts (the server is told). */
    private suspend fun keepOnPhone(found: Duel) {
        val saved = local.save(
            LocalDuel(
                id = found.id,
                day = found.day,
                deckName = found.deckName,
                opponentName = found.opponent.name,
                iChallenged = false,
                cards = found.cards.map { it.copy(noteId = null) },
            ),
        )
        if (saved is Result.Success && !found.iChallenged) duels.markReceived(found.id)
    }

    private fun alwaysAccept(on: Boolean) {
        val opponent = _state.value.opponentId.ifEmpty { return }
        val before = _state.value.alwaysAccept
        _state.update { it.copy(alwaysAccept = on) }
        viewModelScope.launch {
            val result = duels.setAlwaysAccept(opponent, on)
            if (result is Result.Error) _state.update { it.copy(alwaysAccept = before, message = result.error.message()) }
        }
    }

    private fun block() {
        val opponent = _state.value.opponentId.ifEmpty { return }
        _state.update { it.copy(confirmingBlock = false, busy = true) }
        viewModelScope.launch {
            when (val result = friends.block(opponent)) {
                is Result.Success -> {
                    duel?.let { local.remove(it.id) }
                    seen.changed()
                    _events.trySend(IncomingEvent.Close)
                }
                is Result.Error -> _state.update { it.copy(busy = false, message = result.error.message()) }
            }
        }
    }

    private fun report() {
        val current = duel ?: return
        if (_state.value.reported) return
        viewModelScope.launch {
            when (val result = duels.report(current.id)) {
                is Result.Success -> _state.update { it.copy(reported = true, message = null) }
                is Result.Error -> _state.update { it.copy(message = result.error.message()) }
            }
        }
    }
}
