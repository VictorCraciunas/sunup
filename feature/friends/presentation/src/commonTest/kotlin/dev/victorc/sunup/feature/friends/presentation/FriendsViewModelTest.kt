package dev.victorc.sunup.feature.friends.presentation

import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isTrue
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.account.AccountState
import dev.victorc.sunup.core.domain.friends.FriendMorning
import dev.victorc.sunup.core.domain.friends.FriendRequest
import dev.victorc.sunup.core.domain.friends.FriendsError
import dev.victorc.sunup.core.domain.friends.FriendsOverview
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
class FriendsViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val friends = FakeFriends()
    private val account = FakeAccount()
    private val seen = FriendRequestsSeen()
    private val clock = object : Clock {
        override fun now(): Instant = Instant.parse("2026-11-23T09:00:00Z")
    }

    private val andrei = person("u2", "Andrei")
    private val ioana = person("u3", "Ioana")
    private val elena = person("u4", "Elena")
    private val mihai = person("u5", "Mihai")

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = FriendsViewModel(friends, account, seen, clock, timeZone = { TimeZone.UTC })

    private fun up(person: dev.victorc.sunup.core.domain.friends.Person, at: String, streak: Int) =
        FriendMorning(person, shares = true, upAt = Instant.parse(at), streak = streak)

    private fun list(vararg morning: FriendMorning, requests: List<FriendRequest> = emptyList()) {
        friends.overviewResult = Result.Success(FriendsOverview(morning.toList(), requests))
    }

    @Test
    fun signedOutShowsTheExample() = runTest(dispatcher) {
        account.state.value = AccountState.SignedOut
        val viewModel = viewModel()
        runCurrent()
        assertThat(viewModel.state.value.view).isEqualTo(FriendsView.SIGNED_OUT)
        assertThat(friends.overviews).isEmpty()
    }

    @Test
    fun needsProfileAsksForIt() = runTest(dispatcher) {
        account.state.value = AccountState.NeedsProfile("u1", "a@b.co")
        val viewModel = viewModel()
        runCurrent()
        assertThat(viewModel.state.value.view).isEqualTo(FriendsView.NEEDS_PROFILE)
    }

    @Test
    fun noFriendsShowsTheInvite() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        assertThat(viewModel.state.value.view).isEqualTo(FriendsView.NO_FRIENDS)
        // Today on the phone's own calendar.
        assertThat(friends.overviews).containsExactly(LocalDate(2026, 11, 23))
    }

    @Test
    fun friendsAreOrderedEarliestUpFirst() = runTest(dispatcher) {
        list(
            up(ioana, "2026-11-23T06:58:00Z", 9),
            FriendMorning(elena, shares = true, upAt = null, streak = null),
            up(andrei, "2026-11-23T06:41:00Z", 34),
            FriendMorning(mihai, shares = false, upAt = null, streak = null),
        )
        val viewModel = viewModel()
        runCurrent()
        assertThat(viewModel.state.value.view).isEqualTo(FriendsView.LIST)
        assertThat(viewModel.state.value.friends.map { it.person.name }).containsExactly("Andrei", "Ioana", "Elena", "Mihai")
    }

    @Test
    fun linesReadRight() = runTest(dispatcher) {
        list(
            up(andrei, "2026-11-23T06:41:00Z", 34),
            up(ioana, "2026-11-23T07:10:00Z", 1),
            FriendMorning(elena, shares = true, upAt = null, streak = null),
            FriendMorning(mihai, shares = false, upAt = null, streak = null),
        )
        val viewModel = viewModel()
        runCurrent()
        assertThat(viewModel.state.value.friends.map { it.line })
            .containsExactly("Up at 06:41 · 34-day streak", "Up at 07:10 · 1-day streak", "Not up yet", "")
    }

    @Test
    fun theLongestStreakGetsTheCrown() = runTest(dispatcher) {
        list(up(andrei, "2026-11-23T06:41:00Z", 34), up(ioana, "2026-11-23T06:58:00Z", 9))
        val viewModel = viewModel()
        runCurrent()
        assertThat(viewModel.state.value.friends.map { it.crown }).containsExactly(true, false)
    }

    @Test
    fun aTieGetsNoCrown() = runTest(dispatcher) {
        list(up(andrei, "2026-11-23T06:41:00Z", 9), up(ioana, "2026-11-23T06:58:00Z", 9))
        val viewModel = viewModel()
        runCurrent()
        assertThat(viewModel.state.value.friends.map { it.crown }).containsExactly(false, false)
    }

    @Test
    fun acceptingReloads() = runTest(dispatcher) {
        list(requests = listOf(FriendRequest(andrei, incoming = true)))
        val viewModel = viewModel()
        runCurrent()
        assertThat(seen.waiting.value).isTrue()

        viewModel.onAction(FriendsAction.OnAccept("u2"))
        runCurrent()
        assertThat(friends.calls).containsExactly("accept u2")
        assertThat(friends.overviews.size).isEqualTo(2)
    }

    @Test
    fun blockAsksFirst() = runTest(dispatcher) {
        list(up(andrei, "2026-11-23T06:41:00Z", 34))
        val viewModel = viewModel()
        runCurrent()
        viewModel.onAction(FriendsAction.OnFriendMenu(andrei))
        viewModel.onAction(FriendsAction.OnBlock)
        runCurrent()
        assertThat(viewModel.state.value.confirmingBlock).isTrue()
        assertThat(friends.calls).isEmpty()

        viewModel.onAction(FriendsAction.OnConfirmBlock)
        runCurrent()
        assertThat(friends.calls).containsExactly("block u2")
    }

    @Test
    fun noInternetShowsTryAgain() = runTest(dispatcher) {
        friends.overviewResult = Result.Error(FriendsError.NO_INTERNET)
        val viewModel = viewModel()
        runCurrent()
        assertThat(viewModel.state.value.view).isEqualTo(FriendsView.LOADING)
        assertThat(viewModel.state.value.loading).isEqualTo(false)
        assertThat(viewModel.state.value.message).isEqualTo(FriendsError.NO_INTERNET.message())

        list(up(andrei, "2026-11-23T06:41:00Z", 34))
        viewModel.onAction(FriendsAction.OnRefresh)
        runCurrent()
        assertThat(viewModel.state.value.view).isEqualTo(FriendsView.LIST)
    }

    @Test
    fun aRequestSentFromAnotherScreenReloads() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        assertThat(viewModel.state.value.view).isEqualTo(FriendsView.NO_FRIENDS)

        // Add a friend (or an invite) sent a request: back on the tab, it's already there.
        list(requests = listOf(FriendRequest(andrei, incoming = false)))
        seen.changed()
        runCurrent()
        assertThat(friends.overviews.size).isEqualTo(2)
        assertThat(viewModel.state.value.requests.single().text).isEqualTo("Waiting for Andrei")
    }

    @Test
    fun aFailedFirstReadIsTriedAgainWhenShown() = runTest(dispatcher) {
        friends.overviewResult = Result.Error(FriendsError.NO_INTERNET)
        val viewModel = viewModel()
        runCurrent()

        list(up(andrei, "2026-11-23T06:41:00Z", 34))
        viewModel.onAction(FriendsAction.OnShown)
        runCurrent()
        assertThat(viewModel.state.value.view).isEqualTo(FriendsView.LIST)
    }

    @Test
    fun aRecentReadIsNotRepeatedWhenShown() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        viewModel.onAction(FriendsAction.OnShown)
        runCurrent()
        assertThat(friends.overviews.size).isEqualTo(1)
    }

    @Test
    fun addAFriendOpensItsScreen() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        viewModel.events.test {
            viewModel.onAction(FriendsAction.OnAddFriend)
            runCurrent()
            assertThat(awaitItem()).isEqualTo(FriendsEvent.OpenAddFriend)
        }
    }
}
