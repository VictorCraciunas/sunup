package dev.victorc.sunup.feature.friends.presentation

import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.friends.FoundPerson
import dev.victorc.sunup.core.domain.friends.FriendsError
import dev.victorc.sunup.core.domain.friends.Relation
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class AddFriendViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val friends = FakeFriends()
    private val mia = person("u6", "Mia")
    private val seen = FriendRequestsSeen()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = AddFriendViewModel(friends, seen)

    @Test
    fun showsMyCode() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        assertThat(viewModel.state.value.code).isEqualTo("SUN-4K7Q9M")
    }

    @Test
    fun searchesAfterAPauseFromThreeLetters() = runTest(dispatcher) {
        friends.findResult = Result.Success(listOf(FoundPerson(mia, mutualFriends = 2, relation = Relation.NONE)))
        val viewModel = viewModel()
        viewModel.onAction(AddFriendAction.OnQuery("mi"))
        advanceTimeBy(1_000)
        runCurrent()
        assertThat(friends.searches).isEmpty()

        viewModel.onAction(AddFriendAction.OnQuery("mia"))
        advanceTimeBy(399)
        runCurrent()
        assertThat(friends.searches).isEmpty()
        advanceTimeBy(2)
        runCurrent()
        assertThat(friends.searches).containsExactly("mia")
        assertThat(viewModel.state.value.results.single().detail).isEqualTo("@mia · 2 friends in common")
    }

    @Test
    fun aTypedCodeOpensTheInvite() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.events.test {
            viewModel.onAction(AddFriendAction.OnQuery("sun-4k7q9m"))
            runCurrent()
            assertThat(awaitItem()).isEqualTo(AddFriendEvent.OpenInvite("SUN-4K7Q9M"))
        }
        assertThat(friends.searches).isEmpty()
    }

    @Test
    fun addingMarksRequested() = runTest(dispatcher) {
        friends.findResult = Result.Success(listOf(FoundPerson(mia, mutualFriends = 0, relation = Relation.NONE)))
        val viewModel = viewModel()
        viewModel.onAction(AddFriendAction.OnQuery("mia"))
        advanceTimeBy(401)
        runCurrent()
        viewModel.onAction(AddFriendAction.OnAdd("u6"))
        runCurrent()
        assertThat(friends.calls).containsExactly("request u6")
        assertThat(viewModel.state.value.results.single().relation).isEqualTo(Relation.REQUESTED)
        // The Friends tab reads again.
        assertThat(seen.changes.value).isEqualTo(1)
        assertThat(viewModel.state.value.results.single().detail).isEqualTo("@mia · no friends in common")
    }

    @Test
    fun aMutualRequestMarksFriends() = runTest(dispatcher) {
        friends.findResult = Result.Success(listOf(FoundPerson(mia, mutualFriends = 1, relation = Relation.INCOMING)))
        friends.requestAnswer = Relation.FRIEND
        val viewModel = viewModel()
        viewModel.onAction(AddFriendAction.OnQuery("mia"))
        advanceTimeBy(401)
        runCurrent()
        viewModel.onAction(AddFriendAction.OnAdd("u6"))
        runCurrent()
        assertThat(viewModel.state.value.results.single().relation).isEqualTo(Relation.FRIEND)
    }

    @Test
    fun noInternetSaysSo() = runTest(dispatcher) {
        friends.findResult = Result.Error(FriendsError.NO_INTERNET)
        val viewModel = viewModel()
        viewModel.onAction(AddFriendAction.OnQuery("mia"))
        advanceTimeBy(401)
        runCurrent()
        assertThat(viewModel.state.value.message).isEqualTo(FriendsError.NO_INTERNET.message())
    }
}
