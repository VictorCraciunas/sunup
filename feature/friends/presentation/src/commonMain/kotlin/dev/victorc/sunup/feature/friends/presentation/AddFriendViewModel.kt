package dev.victorc.sunup.feature.friends.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.friends.FoundPerson
import dev.victorc.sunup.core.domain.friends.FriendsRepository
import dev.victorc.sunup.core.domain.friends.InviteLink
import dev.victorc.sunup.core.domain.friends.Person
import dev.victorc.sunup.core.domain.friends.Relation
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** [detail]: "@mia.k · 2 friends in common". */
data class FoundRowUi(val person: Person, val detail: String, val relation: Relation, val adding: Boolean = false)

data class AddFriendState(
    /** Your invite code; null while loading or when it couldn't be read. */
    val code: String? = null,
    val codeMessage: String? = null,
    val query: String = "",
    val results: List<FoundRowUi> = emptyList(),
    val searching: Boolean = false,
    /** A search finished for the current query (so "nobody found" can be said). */
    val searched: Boolean = false,
    val message: String? = null,
)

sealed interface AddFriendAction {
    data class OnQuery(val text: String) : AddFriendAction
    data class OnAdd(val userId: String) : AddFriendAction
    data object OnShare : AddFriendAction
    data object OnRetryCode : AddFriendAction
    data object OnBack : AddFriendAction
}

sealed interface AddFriendEvent {
    data class OpenInvite(val code: String) : AddFriendEvent
    data class Share(val text: String) : AddFriendEvent
    data object Back : AddFriendEvent
}

/**
 * Add a friend (mockup M5): your invite code to share, and a search by username. Searching
 * starts 400 ms after typing stops, from 3 characters. A code typed in the search ("SUN-…")
 * opens that invite instead.
 */
class AddFriendViewModel(
    private val friends: FriendsRepository,
    private val seen: FriendRequestsSeen,
) : ViewModel() {

    private val _state = MutableStateFlow(AddFriendState())
    val state: StateFlow<AddFriendState> = _state.asStateFlow()

    private val _events = Channel<AddFriendEvent>(Channel.BUFFERED)
    val events: Flow<AddFriendEvent> = _events.receiveAsFlow()

    private var searchJob: Job? = null

    init {
        loadCode()
    }

    fun onAction(action: AddFriendAction) {
        when (action) {
            is AddFriendAction.OnQuery -> onQuery(action.text)
            is AddFriendAction.OnAdd -> add(action.userId)
            AddFriendAction.OnShare -> _state.value.code?.let { _events.trySend(AddFriendEvent.Share(InviteLink.shareText(it))) }
            AddFriendAction.OnRetryCode -> loadCode()
            AddFriendAction.OnBack -> _events.trySend(AddFriendEvent.Back)
        }
    }

    private fun loadCode() {
        viewModelScope.launch {
            _state.update { it.copy(codeMessage = null) }
            when (val result = friends.myInviteCode()) {
                is Result.Success -> _state.update { it.copy(code = result.data) }
                is Result.Error -> _state.update { it.copy(codeMessage = result.error.message()) }
            }
        }
    }

    private fun onQuery(text: String) {
        searchJob?.cancel()
        _state.update { it.copy(query = text, message = null, searched = false) }
        InviteLink.typedCode(text)?.let { code ->
            _state.update { it.copy(searching = false) }
            _events.trySend(AddFriendEvent.OpenInvite(code))
            return
        }
        val query = text.trim().removePrefix("@").lowercase()
        if (query.length < MIN_QUERY) {
            _state.update { it.copy(results = emptyList(), searching = false) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(PAUSE_MILLIS)
            _state.update { it.copy(searching = true) }
            when (val result = friends.find(query)) {
                is Result.Success -> _state.update {
                    it.copy(results = result.data.map { found -> found.toRow() }, searching = false, searched = true)
                }
                is Result.Error -> _state.update { it.copy(searching = false, message = result.error.message()) }
            }
        }
    }

    private fun add(userId: String) {
        val row = _state.value.results.firstOrNull { it.person.userId == userId } ?: return
        // Already asked, or friends already: the button shows that instead of Add.
        if (row.adding || row.relation == Relation.REQUESTED || row.relation == Relation.FRIEND) return
        setRow(userId) { it.copy(adding = true) }
        viewModelScope.launch {
            when (val result = friends.sendRequest(userId)) {
                is Result.Success -> {
                    setRow(userId) { it.copy(relation = result.data, adding = false) }
                    seen.changed()
                }
                is Result.Error -> {
                    setRow(userId) { it.copy(adding = false) }
                    _state.update { it.copy(message = result.error.message()) }
                }
            }
        }
    }

    private fun setRow(userId: String, change: (FoundRowUi) -> FoundRowUi) {
        _state.update { state ->
            state.copy(results = state.results.map { if (it.person.userId == userId) change(it) else it })
        }
    }

    private companion object {
        const val MIN_QUERY = 3
        const val PAUSE_MILLIS = 400L

        fun FoundPerson.toRow() = FoundRowUi(
            person = person,
            detail = "@${person.username} · ${mutualText(mutualFriends)}",
            relation = relation,
        )
    }
}
