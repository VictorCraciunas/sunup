package dev.victorc.sunup.feature.friends.presentation

import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import assertk.assertions.isTrue
import dev.victorc.sunup.core.domain.duel.DuelPlay
import dev.victorc.sunup.core.domain.duel.DuelStatus
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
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
class DuelResultViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val duels = FakeDuels()
    private val mine = DuelPlay(3, 41_000, Instant.parse("2026-11-25T07:00:00Z"), listOf(true, true, true))
    private val theirs = DuelPlay(2, 58_000, Instant.parse("2026-11-25T06:41:00Z"), listOf(true, false, true))

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(id: String = "d1") = DuelResultViewModel(id, duels, eveningClock, timeZone = { TimeZone.UTC })

    private fun played(id: String = "d1", day: LocalDate = wednesday, me: DuelPlay? = mine, them: DuelPlay? = theirs) =
        aDuel(id = id, iChallenged = true, day = day, status = DuelStatus.ACCEPTED, mine = me, theirs = them)

    @Test
    fun aWinReadsRight() = runTest(dispatcher) {
        duels.list = listOf(played())
        val viewModel = viewModel()
        runCurrent()
        val state = viewModel.state.value
        assertThat(state.header).isEqualTo("Wednesday · Spanish · same 3 cards")
        assertThat(state.headline).isEqualTo("You won")
        assertThat(state.me.score).isEqualTo("3/3")
        assertThat(state.me.detail).isEqualTo("41 s · up at 07:00")
        assertThat(state.them.score).isEqualTo("2/3")
        assertThat(state.them.detail).isEqualTo("58 s · up at 06:41")
        assertThat(state.cards.map { it.theirs }).containsExactly(true, false, true)
        assertThat(state.cards.first().answer).isEqualTo("a")
    }

    @Test
    fun theirSideWaitsUntilTheyPlay() = runTest(dispatcher) {
        duels.list = listOf(played(them = null))
        val viewModel = viewModel()
        runCurrent()
        val state = viewModel.state.value
        assertThat(state.headline).isEqualTo("Waiting for Andrei")
        assertThat(state.them.score).isEqualTo("–")
        assertThat(state.cards.map { it.theirs }).containsExactly(null, null, null)
    }

    @Test
    fun answersStayHiddenBeforeIPlay() = runTest(dispatcher) {
        duels.list = listOf(aDuel(day = thursday, status = DuelStatus.ACCEPTED))
        val viewModel = viewModel()
        runCurrent()
        assertThat(viewModel.state.value.cards.map { it.answer }).containsExactly(null, null, null)
    }

    @Test
    fun leadLine() = runTest(dispatcher) {
        duels.list = listOf(
            played(id = "d1"),
            played(id = "d2", day = LocalDate(2026, 11, 20)),
            played(id = "d3", day = LocalDate(2026, 11, 18), me = theirs, them = mine),
        )
        val viewModel = viewModel()
        runCurrent()
        assertThat(viewModel.state.value.lead).isEqualTo("You lead 2–1 this month")
    }

    @Test
    fun ggOnce() = runTest(dispatcher) {
        duels.list = listOf(played())
        val viewModel = viewModel()
        runCurrent()
        viewModel.onAction(DuelResultAction.OnSendGg)
        runCurrent()
        viewModel.onAction(DuelResultAction.OnSendGg)
        runCurrent()
        assertThat(duels.calls).containsExactly("gg d1")
        assertThat(viewModel.state.value.ggSent).isTrue()
    }

    @Test
    fun rematchOpensChallengeWithTheDeck() = runTest(dispatcher) {
        duels.list = listOf(played())
        val viewModel = viewModel()
        runCurrent()
        viewModel.events.test {
            viewModel.onAction(DuelResultAction.OnRematch)
            runCurrent()
            assertThat(awaitItem()).isEqualTo(DuelResultEvent.OpenChallenge("u2", "Andrei", "Spanish"))
        }
    }

    @Test
    fun anUnknownDuelSaysSo() = runTest(dispatcher) {
        val viewModel = viewModel("nope")
        runCurrent()
        assertThat(viewModel.state.value.phase).isEqualTo(DuelResultPhase.GONE)
        assertThat(viewModel.state.value.lead).isNull()
    }
}
