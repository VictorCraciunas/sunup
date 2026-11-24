package dev.victorc.sunup.feature.friends.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.victorc.sunup.core.domain.EmptyResult
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.account.AccountRepository
import dev.victorc.sunup.core.domain.account.AccountState
import dev.victorc.sunup.core.domain.duel.Duel
import dev.victorc.sunup.core.domain.duel.DuelRepository
import dev.victorc.sunup.core.domain.duel.DuelStatus
import dev.victorc.sunup.core.domain.duel.LocalDuelRepository
import dev.victorc.sunup.core.domain.friends.FriendMorning
import dev.victorc.sunup.core.domain.friends.FriendRequest
import dev.victorc.sunup.core.domain.friends.FriendsError
import dev.victorc.sunup.core.domain.friends.FriendsOverview
import dev.victorc.sunup.core.domain.friends.FriendsRepository
import dev.victorc.sunup.core.domain.friends.Person
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime

/**
 * LOADING: signed in, nothing shown yet (with [FriendsState.message] when it failed).
 * SIGNED_OUT: the example (mockup M8). NEEDS_PROFILE: finish the profile first.
 * NO_FRIENDS: the invite (M9). LIST: friends this morning (12).
 */
enum class FriendsView { LOADING, SIGNED_OUT, NEEDS_PROFILE, NO_FRIENDS, LIST }

/** [line]: "Up at 06:41 · 34-day streak", "Not up yet", or "" when they don't share. [up]: null when not shared. */
data class FriendRowUi(val person: Person, val line: String, val crown: Boolean, val up: Boolean?)

/** [text]: "Mia (@mia.k) wants to be friends", or "Waiting for Jonas" for one you sent. */
data class RequestUi(val person: Person, val incoming: Boolean, val text: String)

/** A challenge to answer: "Andrei challenges you tomorrow · 3 cards · Spanish". */
data class ChallengeUi(val duelId: String, val text: String)

/** Your next duel: "Waiting for Andrei · tomorrow" (yours, cancellable) or "Duel with Andrei tomorrow · Spanish". */
data class UpcomingDuelUi(val duelId: String, val text: String, val canCancel: Boolean)

/** The most recent duel played: "vs Andrei". */
data class LastDuelUi(val duelId: String, val text: String)

data class FriendsState(
    val view: FriendsView = FriendsView.LOADING,
    val friends: List<FriendRowUi> = emptyList(),
    val requests: List<RequestUi> = emptyList(),
    val loading: Boolean = false,
    val busy: Boolean = false,
    val message: String? = null,
    /** The friend whose menu is open (Challenge, Remove friend, Block). */
    val menuFor: Person? = null,
    val confirmingBlock: Boolean = false,
    val challenges: List<ChallengeUi> = emptyList(),
    val upcoming: UpcomingDuelUi? = null,
    val lastDuel: LastDuelUi? = null,
    /** "Challenge a friend": the list of friends to pick from is open. */
    val pickingFriend: Boolean = false,
)

sealed interface FriendsAction {
    data object OnRefresh : FriendsAction

    /** The tab came into view: reads again if the last look is more than a minute old. */
    data object OnShown : FriendsAction
    data class OnAccept(val userId: String) : FriendsAction
    data class OnDecline(val userId: String) : FriendsAction
    data class OnCancelRequest(val userId: String) : FriendsAction
    data class OnFriendMenu(val person: Person) : FriendsAction
    data object OnRemove : FriendsAction
    data object OnBlock : FriendsAction
    data object OnConfirmBlock : FriendsAction
    data object OnCloseMenu : FriendsAction
    data object OnAddFriend : FriendsAction
    data object OnOpenAccount : FriendsAction
    data class OnOpenChallenge(val duelId: String) : FriendsAction
    data class OnCancelChallenge(val duelId: String) : FriendsAction
    data class OnChallenge(val person: Person) : FriendsAction
    data object OnChallengeAFriend : FriendsAction
    data object OnClosePicker : FriendsAction
    data object OnOpenLastDuel : FriendsAction
}

sealed interface FriendsEvent {
    data object OpenAddFriend : FriendsEvent
    data class OpenAccount(val account: AccountState) : FriendsEvent
    data class OpenIncoming(val duelId: String) : FriendsEvent
    data class OpenChallenge(val friendId: String, val name: String) : FriendsEvent
    data class OpenResult(val duelId: String) : FriendsEvent
}

/**
 * The Friends tab. Follows the account (signed out: the example; no profile: finish it), and
 * reads the friends and requests when signed in, when the tab is shown again after a minute,
 * on Refresh and after every answer. Nothing is pushed.
 */
class FriendsViewModel(
    private val friends: FriendsRepository,
    private val account: AccountRepository,
    private val seen: FriendRequestsSeen,
    private val clock: Clock,
    private val duels: DuelRepository,
    private val local: LocalDuelRepository,
    private val timeZone: () -> TimeZone,
) : ViewModel() {

    private val _state = MutableStateFlow(FriendsState())
    val state: StateFlow<FriendsState> = _state.asStateFlow()

    private val _events = Channel<FriendsEvent>(Channel.BUFFERED)
    val events: Flow<FriendsEvent> = _events.receiveAsFlow()

    private var loadJob: Job? = null
    private var loadedAt: Instant? = null

    init {
        viewModelScope.launch {
            account.state.map { it.key() }.distinctUntilChanged().collect { key ->
                loadJob?.cancel()
                loadedAt = null
                _state.value = when (key) {
                    SIGNED_OUT -> FriendsState(view = FriendsView.SIGNED_OUT)
                    NEEDS_PROFILE -> FriendsState(view = FriendsView.NEEDS_PROFILE)
                    else -> FriendsState(view = FriendsView.LOADING)
                }
                if (key != SIGNED_OUT && key != NEEDS_PROFILE) load()
            }
        }
        // Add a friend or an invite sent a request: read again, so Back shows it.
        viewModelScope.launch {
            seen.changes.drop(1).collect {
                if (signedIn()) {
                    loadJob?.join()
                    load()
                }
            }
        }
    }

    fun onAction(action: FriendsAction) {
        when (action) {
            FriendsAction.OnRefresh -> if (signedIn()) load()
            FriendsAction.OnShown -> {
                val last = loadedAt
                // A minute old, or the first read failed (no internet then).
                val stale = if (last == null) _state.value.message != null else clock.now() - last > STALE_AFTER
                if (signedIn() && stale) load()
            }
            is FriendsAction.OnAccept -> act { friends.accept(action.userId) }
            is FriendsAction.OnDecline -> act { friends.forgetRequest(action.userId) }
            is FriendsAction.OnCancelRequest -> act { friends.forgetRequest(action.userId) }
            is FriendsAction.OnFriendMenu -> _state.update { it.copy(menuFor = action.person, confirmingBlock = false) }
            FriendsAction.OnRemove -> {
                val person = closeMenu() ?: return
                act { friends.remove(person.userId) }
            }
            FriendsAction.OnBlock -> _state.update { if (it.menuFor != null) it.copy(confirmingBlock = true) else it }
            FriendsAction.OnConfirmBlock -> {
                val person = closeMenu() ?: return
                act { friends.block(person.userId) }
            }
            FriendsAction.OnCloseMenu -> closeMenu()
            FriendsAction.OnAddFriend -> _events.trySend(FriendsEvent.OpenAddFriend)
            FriendsAction.OnOpenAccount -> _events.trySend(FriendsEvent.OpenAccount(account.state.value))
            is FriendsAction.OnOpenChallenge -> _events.trySend(FriendsEvent.OpenIncoming(action.duelId))
            is FriendsAction.OnCancelChallenge -> act {
                val result = duels.cancel(action.duelId)
                // My phone won't play it either.
                if (result is Result.Success) local.remove(action.duelId)
                result
            }
            is FriendsAction.OnChallenge -> {
                _state.update { it.copy(menuFor = null, confirmingBlock = false, pickingFriend = false) }
                _events.trySend(FriendsEvent.OpenChallenge(action.person.userId, action.person.name))
            }
            FriendsAction.OnChallengeAFriend -> _state.update { it.copy(pickingFriend = true) }
            FriendsAction.OnClosePicker -> _state.update { it.copy(pickingFriend = false) }
            FriendsAction.OnOpenLastDuel -> _state.value.lastDuel?.let { _events.trySend(FriendsEvent.OpenResult(it.duelId)) }
        }
    }

    private fun signedIn() = account.state.value is AccountState.SignedIn

    private fun closeMenu(): Person? {
        val person = _state.value.menuFor
        _state.update { it.copy(menuFor = null, confirmingBlock = false) }
        return person
    }

    private fun load() {
        if (loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            _state.update { it.copy(loading = true, message = null) }
            val today = clock.now().toLocalDateTime(timeZone()).date
            when (val result = friends.overview(today)) {
                is Result.Success -> {
                    loadedAt = clock.now()
                    // Duels are extra: if they can't be read, the friends still show.
                    val duelList = (duels.duels(today.minus(DatePeriod(days = 1))) as? Result.Success)?.data.orEmpty()
                    show(result.data, duelList, today)
                }
                is Result.Error -> _state.update { it.copy(loading = false, message = result.error.message()) }
            }
        }
    }

    private fun act(call: suspend () -> EmptyResult<FriendsError>) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true, message = null) }
            when (val result = call()) {
                is Result.Success -> {
                    _state.update { it.copy(busy = false) }
                    loadJob?.join()
                    load()
                }
                is Result.Error -> _state.update { it.copy(busy = false, message = result.error.message()) }
            }
        }
    }

    private fun show(overview: FriendsOverview, duelList: List<Duel>, today: LocalDate) {
        val zone = timeZone()
        val crowned = crowned(overview.friends)
        val rows = ordered(overview.friends).map { morning ->
            FriendRowUi(
                person = morning.person,
                line = lineFor(morning, zone),
                crown = morning.person.userId == crowned,
                up = if (morning.shares) morning.upAt != null else null,
            )
        }
        val requests = overview.requests
            // Requests to answer first, then the ones waiting for someone else.
            .sortedWith(compareByDescending<FriendRequest> { it.incoming }.thenBy { it.person.name.lowercase() })
            .map { request ->
                val person = request.person
                RequestUi(
                    person = person,
                    incoming = request.incoming,
                    text = if (request.incoming) "${person.name} (@${person.username}) wants to be friends" else "Waiting for ${person.name}",
                )
            }
        val challenges = duelList
            .filter { !it.iChallenged && it.status == DuelStatus.WAITING && it.day >= today }
            .map { ChallengeUi(it.id, "${it.opponent.name} challenges you ${dayWord(it.day, today)} · 3 cards · ${it.deckName}") }
        seen.update(overview.requests.any { it.incoming } || challenges.isNotEmpty())
        _state.update {
            it.copy(
                view = if (rows.isEmpty()) FriendsView.NO_FRIENDS else FriendsView.LIST,
                friends = rows,
                requests = requests,
                loading = false,
                message = null,
                challenges = challenges,
                upcoming = upcomingOf(duelList, today),
                lastDuel = duelList.firstOrNull { d -> d.mine != null || d.theirs != null }?.let { d -> LastDuelUi(d.id, "vs ${d.opponent.name}") },
            )
        }
    }

    private companion object {
        const val SIGNED_OUT = "out"
        const val NEEDS_PROFILE = "profile"
        val STALE_AFTER = 60.seconds

        fun AccountState.key(): String = when (this) {
            AccountState.Unavailable, AccountState.SignedOut -> SIGNED_OUT
            is AccountState.NeedsProfile -> NEEDS_PROFILE
            is AccountState.SignedIn -> "in:${profile.userId}"
        }

        fun dayWord(day: LocalDate, today: LocalDate) = if (day == today) "today" else "tomorrow"

        /** My next duel not played yet: one I sent (waiting, can be cancelled) or one accepted. */
        fun upcomingOf(duelList: List<Duel>, today: LocalDate): UpcomingDuelUi? {
            val next = duelList
                .filter { it.day >= today && it.mine == null }
                .filter { (it.iChallenged && it.status == DuelStatus.WAITING) || it.status == DuelStatus.ACCEPTED }
                .minByOrNull { it.day } ?: return null
            val name = next.opponent.name
            val day = dayWord(next.day, today)
            return if (next.status == DuelStatus.WAITING) {
                UpcomingDuelUi(next.id, "Waiting for $name · $day", canCancel = true)
            } else {
                UpcomingDuelUi(next.id, "Duel with $name $day · ${next.deckName}", canCancel = false)
            }
        }

        /** Up first (earliest up first), then not up yet, then those who don't share; each by name. */
        fun ordered(friends: List<FriendMorning>): List<FriendMorning> = friends.sortedWith(
            compareBy<FriendMorning> {
                when {
                    !it.shares -> 2
                    it.upAt == null -> 1
                    else -> 0
                }
            }
                .thenBy { it.upAt }
                .thenBy { it.person.name.lowercase() },
        )

        /** The one up friend with the longest streak (2 days at least); nobody on a tie. */
        fun crowned(friends: List<FriendMorning>): String? {
            val up = friends.filter { it.shares && it.upAt != null && (it.streak ?: 0) >= 2 }
            val best = up.maxOfOrNull { it.streak ?: 0 } ?: return null
            return up.singleOrNull { it.streak == best }?.person?.userId
        }

        fun lineFor(morning: FriendMorning, zone: TimeZone): String {
            if (!morning.shares) return ""
            val upAt = morning.upAt ?: return "Not up yet"
            val streak = morning.streak ?: 0
            val time = "Up at ${clockText(upAt, zone)}"
            return if (streak > 0) "$time · $streak-day streak" else time
        }
    }
}
