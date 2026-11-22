package dev.victorc.sunup.feature.account.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.account.AccountError
import dev.victorc.sunup.core.domain.account.AccountRepository
import dev.victorc.sunup.core.domain.account.AccountState
import dev.victorc.sunup.core.domain.account.AvatarColor
import dev.victorc.sunup.core.domain.account.UsernameProblem
import dev.victorc.sunup.core.domain.account.UsernameRules
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface UsernameStatus {
    data object Empty : UsernameStatus

    /** Waiting for the pause after typing, or for the server's answer. */
    data object Checking : UsernameStatus
    data object Free : UsernameStatus
    data object Taken : UsernameStatus
    data class Invalid(val problem: UsernameProblem) : UsernameStatus

    /** Couldn't ask (no internet): not known to be free, so it can't be saved yet. */
    data object Offline : UsernameStatus

    /** Asked, but the answer was a problem that isn't the internet (too many tries, the server). */
    data object CheckFailed : UsernameStatus
}

data class ProfileSetupState(
    val name: String = "",
    /** As it would be saved: lowercase, no "@". */
    val username: String = "",
    val color: AvatarColor = AvatarColor.SUN,
    val usernameStatus: UsernameStatus = UsernameStatus.Empty,
    val saving: Boolean = false,
    val message: String? = null,
    /** Changing an existing profile, not making the first one. */
    val isEdit: Boolean = false,
) {
    val canSave: Boolean get() = name.isNotBlank() && usernameStatus == UsernameStatus.Free && !saving

    /** The avatar's letter. */
    val letter: String get() = name.trim().firstOrNull()?.uppercase() ?: "?"
}

sealed interface ProfileSetupAction {
    data class OnName(val text: String) : ProfileSetupAction
    data class OnUsername(val text: String) : ProfileSetupAction
    data class OnColor(val color: AvatarColor) : ProfileSetupAction
    data object OnSave : ProfileSetupAction
    data object OnBack : ProfileSetupAction
}

sealed interface ProfileSetupEvent {
    data class Done(val wasEdit: Boolean) : ProfileSetupEvent
    data object Close : ProfileSetupEvent
}

internal const val NAME_MAX = 40

/** The pause after the last keystroke before asking the server whether a username is free. */
internal const val USERNAME_CHECK_PAUSE_MILLIS = 400L

class ProfileSetupViewModel(private val account: AccountRepository) : ViewModel() {

    /** The account the form was last filled in from. */
    private var seededFrom: AccountState = account.state.value

    private val _state = MutableStateFlow(start(seededFrom))
    val state: StateFlow<ProfileSetupState> = _state.asStateFlow()

    private val _events = Channel<ProfileSetupEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    private var check: Job? = null

    /** Saved: the screen is closing, so the form no longer follows the account. */
    private var saved = false

    init {
        // The account can arrive after this screen (Android brought the app back), or turn out
        // to have a profile already (the phone started without internet). Until the person
        // changes something, the form follows it.
        account.state.onEach { now ->
            if (saved || (now !is AccountState.NeedsProfile && now !is AccountState.SignedIn)) return@onEach
            val form = _state.value
            when {
                form == start(seededFrom) -> {
                    seededFrom = now
                    _state.value = start(now)
                }
                // Typed into the first-time form before the profile was known: an edit all the same.
                now is AccountState.SignedIn && !form.saving && !form.isEdit -> _state.update { it.copy(isEdit = true) }
            }
        }.launchIn(viewModelScope)
    }

    fun onAction(action: ProfileSetupAction) {
        when (action) {
            is ProfileSetupAction.OnName -> _state.update { it.copy(name = action.text.take(NAME_MAX), message = null) }
            is ProfileSetupAction.OnUsername -> typeUsername(action.text)
            is ProfileSetupAction.OnColor -> _state.update { it.copy(color = action.color) }
            ProfileSetupAction.OnSave -> save()
            ProfileSetupAction.OnBack -> viewModelScope.launch { _events.send(ProfileSetupEvent.Close) }
        }
    }

    private fun typeUsername(text: String) {
        val username = UsernameRules.clean(text).take(UsernameRules.MAX + 1)
        check?.cancel()
        val problem = UsernameRules.problem(username)
        val status = when {
            username.isEmpty() -> UsernameStatus.Empty
            problem != null -> UsernameStatus.Invalid(problem)
            else -> UsernameStatus.Checking
        }
        _state.update { it.copy(username = username, usernameStatus = status, message = null) }
        if (status != UsernameStatus.Checking) return

        check = viewModelScope.launch {
            delay(USERNAME_CHECK_PAUSE_MILLIS)
            val answer = account.isUsernameFree(username)
            // Typed on since? Then this answer is for an old username.
            if (_state.value.username != username) return@launch
            val checked = when (answer) {
                is Result.Success -> if (answer.data) UsernameStatus.Free else UsernameStatus.Taken
                is Result.Error -> if (answer.error == AccountError.NO_INTERNET) UsernameStatus.Offline else UsernameStatus.CheckFailed
            }
            _state.update { it.copy(usernameStatus = checked) }
        }
    }

    private fun save() {
        val current = _state.value
        if (!current.canSave) return
        _state.update { it.copy(saving = true, message = null) }
        viewModelScope.launch {
            when (val result = account.saveProfile(current.name.trim(), current.username, current.color)) {
                is Result.Success -> {
                    saved = true
                    _state.update { it.copy(saving = false) }
                    _events.send(ProfileSetupEvent.Done(wasEdit = current.isEdit))
                }
                is Result.Error -> _state.update {
                    // Someone took it between the check and the save.
                    if (result.error == AccountError.USERNAME_TAKEN) {
                        it.copy(saving = false, usernameStatus = UsernameStatus.Taken)
                    } else {
                        it.copy(saving = false, message = result.error.message())
                    }
                }
            }
        }
    }

    private fun start(account: AccountState): ProfileSetupState = when (account) {
        is AccountState.SignedIn -> ProfileSetupState(
            name = account.profile.name,
            username = account.profile.username,
            color = account.profile.color,
            // Their own username is theirs to keep.
            usernameStatus = UsernameStatus.Free,
            isEdit = true,
        )
        is AccountState.NeedsProfile -> ProfileSetupState(name = nameFromEmail(account.email))
        else -> ProfileSetupState()
    }
}

/** A first guess at a name from "alex.sun@example.com": "Alex". The person can change it. */
internal fun nameFromEmail(email: String): String =
    email.substringBefore('@')
        .takeWhile { it.isLetter() }
        .take(NAME_MAX)
        .lowercase()
        .replaceFirstChar { it.uppercase() }
