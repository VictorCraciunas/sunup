package dev.victorc.sunup.feature.friends.presentation

import assertk.assertThat
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.account.AccountState
import dev.victorc.sunup.core.domain.friends.FriendRequest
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
class FriendsDotViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val friends = FakeFriends()
    private val seen = FriendRequestsSeen()
    private val duels = FakeDuels()
    private val clock = object : Clock {
        override fun now(): Instant = Instant.parse("2026-11-23T09:00:00Z")
    }

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        friends.overviewResult = Result.Success(
            FriendsOverview(emptyList(), listOf(FriendRequest(person("u2", "Mia"), incoming = true))),
        )
    }

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(account: FakeAccount) = FriendsDotViewModel(friends, account, seen, clock, duels = duels, timeZone = { TimeZone.UTC })

    @Test
    fun theDotAppearsOnceTheAccountHasLoaded() = runTest(dispatcher) {
        // At app start the account reads as signed out for a moment, then signed in.
        val account = FakeAccount(AccountState.SignedOut)
        val viewModel = viewModel(account)
        viewModel.check()
        runCurrent()
        assertThat(seen.waiting.value).isFalse()

        account.state.value = signedIn
        runCurrent()
        assertThat(seen.waiting.value).isTrue()
    }

    @Test
    fun aWaitingChallengeShowsTheDot() = runTest(dispatcher) {
        friends.overviewResult = Result.Success(FriendsOverview(emptyList(), emptyList()))
        duels.list = listOf(aDuel(day = LocalDate(2026, 11, 24)))
        viewModel(FakeAccount())
        runCurrent()
        assertThat(seen.waiting.value).isTrue()
    }

    @Test
    fun signingOutClearsTheDot() = runTest(dispatcher) {
        val account = FakeAccount()
        viewModel(account)
        runCurrent()
        assertThat(seen.waiting.value).isTrue()

        account.state.value = AccountState.SignedOut
        runCurrent()
        assertThat(seen.waiting.value).isFalse()
    }
}
