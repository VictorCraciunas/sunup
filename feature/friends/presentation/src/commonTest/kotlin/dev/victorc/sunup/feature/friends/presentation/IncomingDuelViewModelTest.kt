package dev.victorc.sunup.feature.friends.presentation

import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import dev.victorc.sunup.core.domain.duel.AnswerOutcome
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
import kotlinx.datetime.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
class IncomingDuelViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val duels = FakeDuels().apply { list = listOf(aDuel()) }
    private val local = FakeLocalDuels()
    private val friends = FakeFriends()
    private val alarms = FakeAlarms()
    private val seen = FriendRequestsSeen()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = IncomingDuelViewModel(
        duelId = "d1",
        duels = duels,
        local = local,
        friends = friends,
        alarms = alarms,
        seen = seen,
        clock = eveningClock,
        timeZone = { TimeZone.UTC },
    )

    @Test
    fun showsQuestionsNotAnswers() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        val state = viewModel.state.value
        assertThat(state.phase).isEqualTo(IncomingPhase.ASK)
        assertThat(state.title).isEqualTo("Andrei challenges you tomorrow · 3 cards · Spanish")
        assertThat(state.questions).containsExactly("q0", "q1", "q2")
        assertThat(state.alarmTime).isEqualTo("07:00")
    }

    @Test
    fun acceptSavesTheCardsOnThePhone() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        viewModel.onAction(IncomingAction.OnAccept)
        runCurrent()
        assertThat(duels.calls).containsExactly("answer d1 true", "received d1")
        assertThat(viewModel.state.value.phase).isEqualTo(IncomingPhase.ACCEPTED)
        val saved = local.rows.getValue("d1")
        assertThat(saved.iChallenged).isFalse()
        assertThat(saved.opponentName).isEqualTo("Andrei")
        // Not the friend's own cards: no notes.
        assertThat(saved.cards.map { it.noteId }).containsExactly(null, null, null)
    }

    @Test
    fun busySaysAlreadyDueling() = runTest(dispatcher) {
        duels.answerOutcome = AnswerOutcome.BUSY
        val viewModel = viewModel()
        runCurrent()
        viewModel.onAction(IncomingAction.OnAccept)
        runCurrent()
        assertThat(viewModel.state.value.phase).isEqualTo(IncomingPhase.ASK)
        assertThat(viewModel.state.value.message).isEqualTo("Already dueling tomorrow")
        assertThat(local.rows).isEqualTo(mutableMapOf())
    }

    @Test
    fun notTomorrowThenUndo() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        viewModel.onAction(IncomingAction.OnDecline)
        runCurrent()
        assertThat(viewModel.state.value.phase).isEqualTo(IncomingPhase.DECLINED)
        viewModel.onAction(IncomingAction.OnAccept)
        runCurrent()
        assertThat(duels.calls).containsExactly("answer d1 false", "answer d1 true", "received d1")
        assertThat(viewModel.state.value.phase).isEqualTo(IncomingPhase.ACCEPTED)
    }

    @Test
    fun noAlarmCantAccept() = runTest(dispatcher) {
        alarms.all.value = emptyList()
        val viewModel = viewModel()
        runCurrent()
        assertThat(viewModel.state.value.canAccept).isFalse()
        viewModel.onAction(IncomingAction.OnAccept)
        runCurrent()
        assertThat(duels.calls).isEmpty()
    }

    @Test
    fun alwaysAcceptIsSaved() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        viewModel.onAction(IncomingAction.OnAlwaysAccept(true))
        runCurrent()
        assertThat(duels.calls).containsExactly("always u2 true")
        assertThat(viewModel.state.value.alwaysAccept).isTrue()
    }

    @Test
    fun blockAsksThenCloses() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        viewModel.onAction(IncomingAction.OnBlock)
        assertThat(viewModel.state.value.confirmingBlock).isTrue()
        viewModel.events.test {
            viewModel.onAction(IncomingAction.OnConfirmBlock)
            runCurrent()
            assertThat(awaitItem()).isEqualTo(IncomingEvent.Close)
        }
        assertThat(friends.calls).containsExactly("block u2")
    }
}
