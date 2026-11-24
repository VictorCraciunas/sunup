package dev.victorc.sunup.feature.friends.presentation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.account.AccountRepository
import dev.victorc.sunup.core.domain.account.AccountState
import dev.victorc.sunup.core.domain.duel.DuelRepository
import dev.victorc.sunup.core.domain.duel.DuelStatus
import dev.victorc.sunup.core.domain.duel.DuelSync
import dev.victorc.sunup.core.domain.friends.FriendsRepository
import dev.victorc.sunup.core.domain.friends.SunriseSharing
import kotlin.time.Clock
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.koin.compose.viewmodel.koinViewModel

/**
 * Shared between the friends screens: whether someone is waiting for an answer (a friend request
 * or a challenge: the Friends tab's dot), and a count that goes up when Add a friend or an invite sent
 * a request, so the Friends tab reads again.
 */
class FriendRequestsSeen {
    private val _waiting = MutableStateFlow(false)
    val waiting: StateFlow<Boolean> = _waiting.asStateFlow()

    private val _changes = MutableStateFlow(0)
    val changes: StateFlow<Int> = _changes.asStateFlow()

    fun update(waiting: Boolean) {
        _waiting.value = waiting
    }

    /** A request was sent from another screen. */
    fun changed() {
        _changes.update { it + 1 }
    }
}

internal class FriendsGateViewModel(private val sharing: SunriseSharing, private val duels: DuelSync) : ViewModel() {
    fun opened() {
        sharing.catchUp()
        duels.whenOpened()
    }
}

/**
 * When the app comes to the front: sends this morning's wake-up note and a duel's play if they
 * didn't go out when the morning ended (phone locked, no internet), and brings accepted duels
 * for today and tomorrow onto the phone. Placed once, at the root of the app.
 */
@Composable
fun FriendsWhenOpened() {
    val viewModel = koinViewModel<FriendsGateViewModel>()
    LifecycleEventEffect(Lifecycle.Event.ON_START) { viewModel.opened() }
}

internal class FriendsDotViewModel(
    private val friends: FriendsRepository,
    private val account: AccountRepository,
    private val seen: FriendRequestsSeen,
    private val clock: Clock,
    private val duels: DuelRepository,
    private val timeZone: () -> TimeZone,
) : ViewModel() {
    val dot: StateFlow<Boolean> = seen.waiting
    private var job: Job? = null

    init {
        // At app start the account reads as signed out until the saved sign-in is loaded, and
        // signing in happens later still: look as soon as it's signed in, clear when it isn't.
        viewModelScope.launch {
            account.state.map { it is AccountState.SignedIn }.distinctUntilChanged().collect { signedIn ->
                if (signedIn) check() else seen.update(false)
            }
        }
        // Something was answered on another screen (Home's challenge card, say): look again.
        viewModelScope.launch {
            seen.changes.drop(1).collect { check() }
        }
    }

    fun check() {
        if (account.state.value !is AccountState.SignedIn || job?.isActive == true) return
        job = viewModelScope.launch {
            val today = clock.now().toLocalDateTime(timeZone()).date
            val result = friends.overview(today)
            if (result !is Result.Success) return@launch
            val challenges = (duels.duels(today) as? Result.Success)?.data.orEmpty()
                .any { !it.iChallenged && it.status == DuelStatus.WAITING && it.day >= today }
            seen.update(result.data.requests.any { it.incoming } || challenges)
        }
    }
}

/**
 * True while a friend request waits for an answer. Looked up when the app comes to the front
 * (signed in only); the Friends tab keeps it current while it's open.
 */
@Composable
fun rememberFriendsDot(): Boolean {
    val viewModel = koinViewModel<FriendsDotViewModel>()
    LifecycleEventEffect(Lifecycle.Event.ON_START) { viewModel.check() }
    val dot by viewModel.dot.collectAsStateWithLifecycle()
    return dot
}
