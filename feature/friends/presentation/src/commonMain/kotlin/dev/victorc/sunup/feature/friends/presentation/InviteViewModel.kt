package dev.victorc.sunup.feature.friends.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.account.AccountRepository
import dev.victorc.sunup.core.domain.account.AccountState
import dev.victorc.sunup.core.domain.friends.FriendsError
import dev.victorc.sunup.core.domain.friends.FriendsRepository
import dev.victorc.sunup.core.domain.friends.Person
import dev.victorc.sunup.core.domain.friends.Relation
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class InvitePhase { LOADING, SIGNED_OUT, NEEDS_PROFILE, FOUND, OWN, NOT_FOUND, ALREADY_FRIENDS, PROBLEM }

data class InviteState(
    val phase: InvitePhase = InvitePhase.LOADING,
    val person: Person? = null,
    val adding: Boolean = false,
    val message: String? = null,
)

sealed interface InviteAction {
    data object OnAdd : InviteAction
    data object OnNotNow : InviteAction
    data object OnRetry : InviteAction
    data object OnOpenAccount : InviteAction
}

sealed interface InviteEvent {
    data object Close : InviteEvent
    data class OpenAccount(val account: AccountState) : InviteEvent
}

/**
 * An invite code, from a link that opened the app or typed in Add a friend: whose it is, and
 * Add / Not now. Signed out, it asks for an account first, and looks the code up as soon as
 * the account is there (the screen stays under sign-in).
 */
class InviteViewModel(
    private val code: String,
    private val friends: FriendsRepository,
    private val account: AccountRepository,
    private val seen: FriendRequestsSeen,
) : ViewModel() {

    private val _state = MutableStateFlow(InviteState())
    val state: StateFlow<InviteState> = _state.asStateFlow()

    private val _events = Channel<InviteEvent>(Channel.BUFFERED)
    val events: Flow<InviteEvent> = _events.receiveAsFlow()

    private var lookup: Job? = null

    init {
        viewModelScope.launch {
            account.state.map { it.phase() }.distinctUntilChanged().collect { phase ->
                lookup?.cancel()
                if (phase == InvitePhase.LOADING) look() else _state.value = InviteState(phase = phase)
            }
        }
    }

    fun onAction(action: InviteAction) {
        when (action) {
            InviteAction.OnAdd -> add()
            InviteAction.OnNotNow -> _events.trySend(InviteEvent.Close)
            InviteAction.OnRetry -> look()
            InviteAction.OnOpenAccount -> _events.trySend(InviteEvent.OpenAccount(account.state.value))
        }
    }

    private fun look() {
        lookup?.cancel()
        lookup = viewModelScope.launch {
            _state.value = InviteState(phase = InvitePhase.LOADING)
            val mine = friends.myInviteCode()
            if (mine is Result.Success && mine.data == code) {
                _state.value = InviteState(phase = InvitePhase.OWN)
                return@launch
            }
            _state.value = when (val result = friends.personForInvite(code)) {
                is Result.Success -> InviteState(
                    phase = if (result.data.relation == Relation.FRIEND) InvitePhase.ALREADY_FRIENDS else InvitePhase.FOUND,
                    person = result.data.person,
                )
                is Result.Error -> when (result.error) {
                    FriendsError.NOT_FOUND -> InviteState(phase = InvitePhase.NOT_FOUND)
                    FriendsError.NOT_SIGNED_IN -> InviteState(phase = InvitePhase.SIGNED_OUT)
                    else -> InviteState(phase = InvitePhase.PROBLEM, message = result.error.message())
                }
            }
        }
    }

    private fun add() {
        val current = _state.value
        val person = current.person ?: return
        if (current.phase != InvitePhase.FOUND || current.adding) return
        _state.update { it.copy(adding = true, message = null) }
        viewModelScope.launch {
            when (val result = friends.sendRequest(person.userId)) {
                is Result.Success -> {
                    seen.changed()
                    _events.trySend(InviteEvent.Close)
                }
                is Result.Error -> _state.update { it.copy(adding = false, message = result.error.message()) }
            }
        }
    }

    private companion object {
        /** LOADING here means "signed in: look the code up". */
        fun AccountState.phase(): InvitePhase = when (this) {
            AccountState.Unavailable, AccountState.SignedOut -> InvitePhase.SIGNED_OUT
            is AccountState.NeedsProfile -> InvitePhase.NEEDS_PROFILE
            is AccountState.SignedIn -> InvitePhase.LOADING
        }
    }
}
