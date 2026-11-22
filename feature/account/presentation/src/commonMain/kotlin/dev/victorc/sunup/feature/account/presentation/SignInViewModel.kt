package dev.victorc.sunup.feature.account.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.account.AccountError
import dev.victorc.sunup.core.domain.account.AccountRepository
import dev.victorc.sunup.core.domain.account.AccountState
import dev.victorc.sunup.core.domain.account.EmailRules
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

/** JOIN: what an account gives (M2). EMAIL: "What's your email?" (K3). CODE: the 6 digits (K4). */
enum class SignInStep { JOIN, EMAIL, CODE }

data class SignInState(
    val step: SignInStep = SignInStep.JOIN,
    val email: String = "",
    /** Digits only, at most [CODE_LENGTH]. */
    val code: String = "",
    val busy: Boolean = false,
    /** A problem to read. */
    val message: String? = null,
    /** Good news to read ("We sent a new code."); never shown as a problem. */
    val notice: String? = null,
    /** Seconds until "Resend code" works again; 0 = now. */
    val canResendInSeconds: Int = 0,
)

sealed interface SignInAction {
    data object OnContinueWithEmail : SignInAction
    data class OnEmail(val text: String) : SignInAction
    data object OnSendCode : SignInAction
    data class OnCode(val text: String) : SignInAction
    data object OnConfirm : SignInAction
    data object OnResend : SignInAction
    data object OnChangeEmail : SignInAction
    data object OnBack : SignInAction

    /** The screen came back after Android closed the app in the background: where it was. */
    data class OnRestore(val step: SignInStep, val email: String) : SignInAction
}

sealed interface SignInEvent {
    /** Signed in. [needsProfile]: a new account, so the profile screen comes next. */
    data class SignedIn(val needsProfile: Boolean) : SignInEvent
    data object Close : SignInEvent
}

const val CODE_LENGTH = 6

/** How long before another code can be asked for (Supabase allows one a minute). */
internal const val RESEND_WAIT_SECONDS = 60

/**
 * How the sign-in email is confirmed.
 *
 * true: by tapping the link in it, which opens Sunup again. This is what Supabase's built-in
 * email offers, and it is used while the project has no email sender of its own.
 * false: by typing the 6-digit code from it. Needs the sender and the email texts from
 * docs/SUPABASE.md (sections 3 and 5). The code page and everything behind it stay in place,
 * so going back to the code is changing this one word.
 */
internal const val CONFIRM_BY_LINK = true

internal val SENT_AGAIN = if (CONFIRM_BY_LINK) "We sent a new email." else "We sent a new code."

class SignInViewModel(private val account: AccountRepository) : ViewModel() {

    private val _state = MutableStateFlow(SignInState())
    val state: StateFlow<SignInState> = _state.asStateFlow()

    private val _events = Channel<SignInEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    private var countdown: Job? = null

    /** The email the last code went to. */
    private var sentTo: String? = null

    /** "Signed in" has been said: it is said once, whichever way it happened. */
    private var finished = false

    init {
        // Signed in while this screen is open: by the code typed here, or by the link in the
        // email, which opens the app from outside. Either way, on to the profile or to You.
        account.state
            .onEach { now -> if (now is AccountState.NeedsProfile || now is AccountState.SignedIn) finish(now) }
            .launchIn(viewModelScope)
        // The link didn't work (expired, used twice): say so here.
        account.linkProblem
            .onEach { problem -> if (problem != null) _state.update { it.copy(busy = false, message = problem.linkMessage()) } }
            .launchIn(viewModelScope)
    }

    private fun finish(now: AccountState) {
        if (finished) return
        finished = true
        viewModelScope.launch { _events.send(SignInEvent.SignedIn(needsProfile = now is AccountState.NeedsProfile)) }
    }

    fun onAction(action: SignInAction) {
        when (action) {
            SignInAction.OnContinueWithEmail -> _state.update { it.copy(step = SignInStep.EMAIL, message = null, notice = null) }
            is SignInAction.OnEmail -> _state.update { it.copy(email = action.text, message = null, notice = null) }
            SignInAction.OnSendCode -> sendCode(resend = false)
            is SignInAction.OnCode -> typeCode(action.text)
            SignInAction.OnConfirm -> verify()
            SignInAction.OnResend -> if (_state.value.canResendInSeconds == 0) sendCode(resend = true)
            SignInAction.OnChangeEmail -> _state.update { it.copy(step = SignInStep.EMAIL, code = "", message = null, notice = null) }
            SignInAction.OnBack -> back()
            is SignInAction.OnRestore -> restore(action.step, action.email)
        }
    }

    private fun back() {
        when (_state.value.step) {
            SignInStep.CODE -> _state.update { it.copy(step = SignInStep.EMAIL, code = "", message = null, notice = null) }
            SignInStep.EMAIL -> _state.update { it.copy(step = SignInStep.JOIN, message = null, notice = null) }
            SignInStep.JOIN -> viewModelScope.launch { _events.send(SignInEvent.Close) }
        }
    }

    /** Picks up where the person was. Only into a fresh screen, never over what is on it. */
    private fun restore(step: SignInStep, email: String) {
        val current = _state.value
        if (current.step != SignInStep.JOIN || current.email.isNotEmpty() || step == SignInStep.JOIN) return
        // The code page needs the email the code went to.
        val landing = if (step == SignInStep.CODE && !EmailRules.looksValid(email.trim())) SignInStep.EMAIL else step
        _state.update { it.copy(step = landing, email = email) }
    }

    private fun sendCode(resend: Boolean) {
        val current = _state.value
        if (current.busy) return
        val email = current.email.trim()
        if (!EmailRules.looksValid(email)) {
            _state.update { it.copy(message = AccountError.INVALID_EMAIL.message()) }
            return
        }
        // A code went to this email less than a minute ago: it still works, and asking for
        // another this soon is refused. So "Send code" goes back to the code page.
        if (!resend && email.equals(sentTo, ignoreCase = true) && current.canResendInSeconds > 0) {
            _state.update { it.copy(step = SignInStep.CODE, code = "", message = null, notice = null) }
            return
        }
        _state.update { it.copy(busy = true, message = null, notice = null) }
        viewModelScope.launch {
            when (val result = account.sendCode(email)) {
                is Result.Success -> {
                    sentTo = email
                    _state.update {
                        it.copy(
                            step = SignInStep.CODE,
                            code = "",
                            busy = false,
                            message = null,
                            notice = if (resend) SENT_AGAIN else null,
                        )
                    }
                    startCountdown()
                }
                is Result.Error -> _state.update { it.copy(busy = false, message = result.error.message()) }
            }
        }
    }

    private fun typeCode(text: String) {
        // The field stays usable while a code is checked (so the keyboard stays up); typing waits.
        if (_state.value.busy) return
        val digits = text.filter { it in '0'..'9' }.take(CODE_LENGTH)
        _state.update { it.copy(code = digits, message = null, notice = null) }
        // The last digit confirms by itself: nothing more to tap.
        if (digits.length == CODE_LENGTH) verify()
    }

    private fun verify() {
        val current = _state.value
        if (current.busy) return
        if (current.code.length < CODE_LENGTH) {
            _state.update { it.copy(message = "Type all $CODE_LENGTH digits.") }
            return
        }
        _state.update { it.copy(busy = true, message = null, notice = null) }
        viewModelScope.launch {
            when (val result = account.verifyCode(current.email.trim(), current.code)) {
                is Result.Success -> {
                    _state.update { it.copy(busy = false) }
                    finish(account.state.value)
                }
                // The email stays; the code is typed again.
                is Result.Error -> _state.update { it.copy(busy = false, code = "", message = result.error.message()) }
            }
        }
    }

    private fun startCountdown() {
        countdown?.cancel()
        _state.update { it.copy(canResendInSeconds = RESEND_WAIT_SECONDS) }
        countdown = viewModelScope.launch {
            while (_state.value.canResendInSeconds > 0) {
                delay(1_000)
                _state.update { it.copy(canResendInSeconds = (it.canResendInSeconds - 1).coerceAtLeast(0)) }
            }
        }
    }
}
