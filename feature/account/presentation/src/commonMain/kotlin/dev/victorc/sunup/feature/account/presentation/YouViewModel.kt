package dev.victorc.sunup.feature.account.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.account.AccountRepository
import dev.victorc.sunup.core.domain.account.AccountState
import dev.victorc.sunup.core.domain.account.FindableBy
import dev.victorc.sunup.core.domain.account.Privacy
import dev.victorc.sunup.core.domain.account.Profile
import dev.victorc.sunup.core.domain.backup.BackupRepository
import dev.victorc.sunup.core.domain.backup.BackupState
import dev.victorc.sunup.core.domain.wakeup.Streaks
import dev.victorc.sunup.core.domain.wakeup.WakeOutcome
import dev.victorc.sunup.core.domain.wakeup.WakeSession
import dev.victorc.sunup.core.domain.wakeup.WakeSessionRepository
import kotlin.time.Clock
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

data class YouState(
    /** Null for a moment while signing out or after deleting; the screen closes then. */
    val profile: Profile? = null,
    val email: String = "",
    /** Sunrises in a row, as on Home. */
    val streak: Int = 0,
    /** Days ever woken up by answering. */
    val sunrises: Int = 0,
    /** The Backup card; null when there is no backup to show. */
    val backup: BackupUi? = null,
    /** The "Delete your account?" panel is open. */
    val confirmingDelete: Boolean = false,
    val busy: Boolean = false,
    /** Signing out is on its way (it can take a few seconds on a bad connection). */
    val signingOut: Boolean = false,
    val message: String? = null,
)

sealed interface YouAction {
    data object OnEdit : YouAction
    data object OnPrivacy : YouAction

    /** "Back up now" and "Try again". */
    data object OnBackUpNow : YouAction
    data object OnSignOut : YouAction
    data object OnDelete : YouAction
    data object OnConfirmDelete : YouAction
    data object OnCancelDelete : YouAction
    data object OnBack : YouAction
}

sealed interface YouEvent {
    data object EditProfile : YouEvent
    data object OpenPrivacy : YouEvent
    data object Close : YouEvent

    /** "Backup is paused" → "Choose": "Which one do you want to keep?". */
    data object OpenBackupChoice : YouEvent
}

/** "You" (mockup M4): the profile, sign out, delete my account. */
class YouViewModel(
    private val account: AccountRepository,
    sessions: WakeSessionRepository,
    private val backup: BackupRepository,
    private val clock: Clock,
    private val timeZone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) : ViewModel() {

    private val _state = MutableStateFlow(YouState())
    val state: StateFlow<YouState> = _state.asStateFlow()

    private val _events = Channel<YouEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    init {
        combine(account.state, sessions.observeAll().catch { emit(emptyList()) }, backup.state) { accountState, sessionList, backupState ->
            Triple(accountState, sessionList, backupState)
        }
            .onEach { (accountState, sessionList, backupState) -> show(accountState, sessionList, backupState) }
            .launchIn(viewModelScope)
    }

    fun onAction(action: YouAction) {
        when (action) {
            YouAction.OnEdit -> send(YouEvent.EditProfile)
            YouAction.OnPrivacy -> send(YouEvent.OpenPrivacy)
            // Paused until the choice: its button opens it instead.
            YouAction.OnBackUpNow -> if (backup.state.value == BackupState.ChoicePending) {
                send(YouEvent.OpenBackupChoice)
            } else {
                // The card follows the repository's state by itself.
                viewModelScope.launch { backup.backUpNow() }
            }
            YouAction.OnBack -> send(YouEvent.Close)
            YouAction.OnSignOut -> signOut()
            // Asks first: nothing is deleted until the panel's button.
            YouAction.OnDelete -> _state.update { it.copy(confirmingDelete = true, message = null) }
            // Closing it while deleting doesn't stop the deleting; if that fails, the reason shows on You.
            YouAction.OnCancelDelete -> _state.update { it.copy(confirmingDelete = false, message = if (it.busy) it.message else null) }
            YouAction.OnConfirmDelete -> delete()
        }
    }

    private fun show(accountState: AccountState, sessionList: List<WakeSession>, backupState: BackupState) {
        if (accountState !is AccountState.SignedIn) {
            // Signed out or deleted (here or elsewhere): nothing left to show.
            _state.update { it.copy(profile = null, confirmingDelete = false, busy = false, signingOut = false) }
            send(YouEvent.Close)
            return
        }
        val today = clock.now().toLocalDateTime(timeZone()).date
        _state.update {
            it.copy(
                profile = accountState.profile,
                email = accountState.email,
                backup = backupUi(backupState, clock.now().toEpochMilliseconds(), timeZone()),
                streak = Streaks.current(sessionList, today),
                sunrises = sessionList.filter { session -> session.outcome == WakeOutcome.UP }.map { session -> session.date }.distinct().size,
            )
        }
    }

    private fun signOut() {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, signingOut = true, message = null) }
        // The account's state turns SignedOut, which closes the screen (see show).
        viewModelScope.launch { account.signOut() }
    }

    private fun delete() {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, message = null) }
        viewModelScope.launch {
            val result = account.deleteAccount()
            // Success: the account's state turns SignedOut and closes the screen. Failure: the panel stays, with why.
            if (result is Result.Error) _state.update { it.copy(busy = false, message = result.error.message()) }
        }
    }

    private fun send(event: YouEvent) {
        viewModelScope.launch { _events.send(event) }
    }
}

data class PrivacyState(
    val privacy: Privacy = Privacy(),
    val message: String? = null,
)

sealed interface PrivacyAction {
    data class OnFindableBy(val findableBy: FindableBy) : PrivacyAction
    data class OnAskBeforeCards(val on: Boolean) : PrivacyAction
    data class OnShareSunrises(val on: Boolean) : PrivacyAction
}

/** "Who can reach me" (mockup M6). Each choice is saved as soon as it's made. */
class PrivacyViewModel(private val account: AccountRepository) : ViewModel() {

    private val _state = MutableStateFlow(PrivacyState(privacy = current() ?: Privacy()))
    val state: StateFlow<PrivacyState> = _state.asStateFlow()

    /** Choices on their way to the server. While there are any, the screen is ahead of the account. */
    private var saves = 0

    init {
        // Android can bring this screen back before the account has been read from the phone,
        // so the saved choices may arrive after the screen. Follow the account.
        account.state.onEach { now ->
            val saved = (now as? AccountState.SignedIn)?.profile?.privacy ?: return@onEach
            if (saves == 0) _state.update { it.copy(privacy = saved) }
        }.launchIn(viewModelScope)
    }

    fun onAction(action: PrivacyAction) {
        // Not loaded yet: the screen shows placeholders, and saving them would replace the real choices.
        if (current() == null) return
        val before = _state.value.privacy
        val after = when (action) {
            is PrivacyAction.OnFindableBy -> before.copy(findableBy = action.findableBy)
            is PrivacyAction.OnAskBeforeCards -> before.copy(askBeforeCards = action.on)
            is PrivacyAction.OnShareSunrises -> before.copy(shareSunrises = action.on)
        }
        if (after == before) return
        // Shows the choice at once; puts it back if saving fails.
        _state.update { it.copy(privacy = after, message = null) }
        saves++
        viewModelScope.launch {
            val result = account.savePrivacy(after)
            saves--
            _state.update {
                it.copy(
                    // Once nothing is on its way, show what the account really holds.
                    privacy = if (saves == 0) current() ?: before else it.privacy,
                    message = if (result is Result.Error) result.error.message() else it.message,
                )
            }
        }
    }

    private fun current(): Privacy? = (account.state.value as? AccountState.SignedIn)?.profile?.privacy
}
