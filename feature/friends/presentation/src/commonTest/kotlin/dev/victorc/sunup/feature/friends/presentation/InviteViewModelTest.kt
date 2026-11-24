package dev.victorc.sunup.feature.friends.presentation

import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.account.AccountState
import dev.victorc.sunup.core.domain.friends.FoundPerson
import dev.victorc.sunup.core.domain.friends.Relation
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class InviteViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val friends = FakeFriends()
    private val account = FakeAccount()
    private val andrei = person("u2", "Andrei")
    private val seen = FriendRequestsSeen()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(code: String = "SUN-AB23CD") = InviteViewModel(code, friends, account, seen)

    @Test
    fun showsThePerson() = runTest(dispatcher) {
        friends.inviteResult = Result.Success(FoundPerson(andrei, mutualFriends = 0, relation = Relation.NONE))
        val viewModel = viewModel()
        runCurrent()
        assertThat(viewModel.state.value.phase).isEqualTo(InvitePhase.FOUND)
        assertThat(viewModel.state.value.person).isEqualTo(andrei)
    }

    @Test
    fun ownCodeSaysSo() = runTest(dispatcher) {
        val viewModel = viewModel(code = "SUN-4K7Q9M")
        runCurrent()
        assertThat(viewModel.state.value.phase).isEqualTo(InvitePhase.OWN)
    }

    @Test
    fun unknownCodeSaysSo() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        assertThat(viewModel.state.value.phase).isEqualTo(InvitePhase.NOT_FOUND)
    }

    @Test
    fun alreadyFriendsSaysSo() = runTest(dispatcher) {
        friends.inviteResult = Result.Success(FoundPerson(andrei, mutualFriends = 0, relation = Relation.FRIEND))
        val viewModel = viewModel()
        runCurrent()
        assertThat(viewModel.state.value.phase).isEqualTo(InvitePhase.ALREADY_FRIENDS)
    }

    @Test
    fun signedOutAsksForAnAccount() = runTest(dispatcher) {
        account.state.value = AccountState.SignedOut
        val viewModel = viewModel()
        runCurrent()
        assertThat(viewModel.state.value.phase).isEqualTo(InvitePhase.SIGNED_OUT)
    }

    @Test
    fun addSendsTheRequestAndCloses() = runTest(dispatcher) {
        friends.inviteResult = Result.Success(FoundPerson(andrei, mutualFriends = 0, relation = Relation.NONE))
        val viewModel = viewModel()
        runCurrent()
        viewModel.events.test {
            viewModel.onAction(InviteAction.OnAdd)
            runCurrent()
            assertThat(awaitItem()).isEqualTo(InviteEvent.Close)
        }
        assertThat(friends.calls).containsExactly("request u2")
        assertThat(seen.changes.value).isEqualTo(1)
    }
}
