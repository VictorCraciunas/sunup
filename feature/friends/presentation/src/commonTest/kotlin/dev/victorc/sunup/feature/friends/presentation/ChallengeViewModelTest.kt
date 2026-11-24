package dev.victorc.sunup.feature.friends.presentation

import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import dev.victorc.sunup.core.domain.duel.DuelCardSource
import dev.victorc.sunup.core.domain.duel.SendOutcome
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
class ChallengeViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val decks = FakeDecks()
    private val alarms = FakeAlarms()
    private val duels = FakeDuels()
    private val local = FakeLocalDuels()
    private val seen = FriendRequestsSeen()
    private var picks = 0
    private val cards = DuelCardSource { deckId ->
        picks++
        if (deckId == "bio") null else threeCards("q$picks-")
    }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(deckName: String? = null) = ChallengeViewModel(
        friendId = "u2",
        friendName = "Andrei",
        deckName = deckName,
        decks = decks,
        cards = cards,
        alarms = alarms,
        duels = duels,
        local = local,
        seen = seen,
        clock = eveningClock,
        timeZone = { TimeZone.UTC },
    )

    @Test
    fun picksThreeCardsFromTheDeck() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        assertThat(viewModel.state.value.decks.map { it.name }).containsExactly("Spanish", "Biology")
        assertThat(viewModel.state.value.alarmTime).isEqualTo("07:00")

        viewModel.onAction(ChallengeAction.OnPickDeck("es"))
        runCurrent()
        assertThat(viewModel.state.value.questions).containsExactly("q1-0", "q1-1", "q1-2")

        viewModel.onAction(ChallengeAction.OnShuffle)
        runCurrent()
        assertThat(viewModel.state.value.questions).containsExactly("q2-0", "q2-1", "q2-2")
    }

    @Test
    fun aDeckWithTooFewCardsSaysSo() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        viewModel.onAction(ChallengeAction.OnPickDeck("bio"))
        runCurrent()
        assertThat(viewModel.state.value.questions).isEmpty()
        assertThat(viewModel.state.value.message).isEqualTo("This deck needs 3 cards to duel.")
        assertThat(viewModel.state.value.canSend).isFalse()
    }

    @Test
    fun noAlarmTomorrowCantSend() = runTest(dispatcher) {
        alarms.all.value = emptyList()
        val viewModel = viewModel()
        runCurrent()
        viewModel.onAction(ChallengeAction.OnPickDeck("es"))
        runCurrent()
        assertThat(viewModel.state.value.alarmTime).isNull()
        assertThat(viewModel.state.value.canSend).isFalse()
        viewModel.onAction(ChallengeAction.OnSend)
        runCurrent()
        assertThat(duels.calls).isEmpty()
    }

    @Test
    fun sendingSavesTheDuelOnThePhone() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        viewModel.onAction(ChallengeAction.OnPickDeck("es"))
        runCurrent()
        viewModel.onAction(ChallengeAction.OnSend)
        runCurrent()
        assertThat(duels.calls).containsExactly("send u2 2026-11-26 Spanish")
        val saved = local.rows.getValue("d-new")
        assertThat(saved.iChallenged).isEqualTo(true)
        assertThat(saved.day).isEqualTo(thursday)
        assertThat(saved.cards.map { it.noteId }).containsExactly("n0", "n1", "n2")
        assertThat(viewModel.state.value.sent).isEqualTo(SendOutcome.SENT)
        assertThat(seen.changes.value).isEqualTo(1)
    }

    @Test
    fun busySaysAlreadyDueling() = runTest(dispatcher) {
        duels.sendOutcome = SendOutcome.BUSY
        val viewModel = viewModel()
        runCurrent()
        viewModel.onAction(ChallengeAction.OnPickDeck("es"))
        runCurrent()
        viewModel.onAction(ChallengeAction.OnSend)
        runCurrent()
        assertThat(viewModel.state.value.message).isEqualTo("Already dueling tomorrow")
        assertThat(viewModel.state.value.sent).isNull()
        assertThat(local.rows).isEqualTo(mutableMapOf())
    }

    @Test
    fun rematchPreselectsTheDeck() = runTest(dispatcher) {
        val viewModel = viewModel(deckName = "Spanish")
        runCurrent()
        assertThat(viewModel.state.value.deckId).isEqualTo("es")
        assertThat(viewModel.state.value.questions.size).isEqualTo(3)
    }

    @Test
    fun aLongDeckNameIsShortened() = runTest(dispatcher) {
        val long = "Spanish verbs for the B2 exam, with all the irregular ones too, part two"
        decks.list = listOf(spanish.copy(name = long))
        val viewModel = viewModel()
        runCurrent()
        viewModel.onAction(ChallengeAction.OnPickDeck("es"))
        runCurrent()
        viewModel.onAction(ChallengeAction.OnSend)
        runCurrent()
        assertThat(duels.calls.single()).isEqualTo("send u2 2026-11-26 ${long.take(60)}")
        // Rematch finds it again by its short name.
        val again = viewModel(deckName = long.take(60))
        runCurrent()
        assertThat(again.state.value.deckId).isEqualTo("es")
    }

    @Test
    fun aSlowFirstPickDoesntReplaceTheSecond() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        viewModel.onAction(ChallengeAction.OnPickDeck("es"))
        viewModel.onAction(ChallengeAction.OnPickDeck("es"))
        runCurrent()
        assertThat(viewModel.state.value.questions).containsExactly("q2-0", "q2-1", "q2-2")
    }

    @Test
    fun doneCloses() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        viewModel.events.test {
            viewModel.onAction(ChallengeAction.OnBack)
            runCurrent()
            assertThat(awaitItem()).isEqualTo(ChallengeEvent.Close)
        }
    }
}
