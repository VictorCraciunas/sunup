package dev.victorc.sunup.feature.account.presentation

import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNotNull
import assertk.assertions.isTrue
import dev.victorc.sunup.core.domain.DataError
import dev.victorc.sunup.core.domain.EmptyResult
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.account.AccountError
import dev.victorc.sunup.core.domain.account.AccountState
import dev.victorc.sunup.core.domain.account.AvatarColor
import dev.victorc.sunup.core.domain.account.FindableBy
import dev.victorc.sunup.core.domain.account.Privacy
import dev.victorc.sunup.core.domain.account.Profile
import dev.victorc.sunup.core.domain.backup.BackupState
import dev.victorc.sunup.core.domain.wakeup.WakeSession
import dev.victorc.sunup.core.domain.wakeup.WakeSessionRepository
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.time.Clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

private val alex = Profile("u1", "Alex", "alex.sunrise", AvatarColor.SUN)

private class NoSessions : WakeSessionRepository {
    override fun observeAll(): Flow<List<WakeSession>> = flowOf(emptyList())
    override suspend fun save(session: WakeSession): EmptyResult<DataError.Local> = Result.Success(Unit)
}

@OptIn(ExperimentalCoroutinesApi::class)
class YouViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val account = FakeAccountRepository(AccountState.SignedIn(alex, "a@b.co"))

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val backup = FakeBackupRepository()

    private fun viewModel() = YouViewModel(account, NoSessions(), backup, Clock.System)

    @Test
    fun showsTheBackup() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        assertThat(viewModel.state.value.backup?.title).isEqualTo("Backup is on")

        backup.state.value = BackupState.Running(changes = 3)
        runCurrent()
        assertThat(viewModel.state.value.backup?.detail).isEqualTo("3 changes to send")
    }

    @Test
    fun backUpNowAsksTheRepository() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        viewModel.onAction(YouAction.OnBackUpNow)
        runCurrent()
        assertThat(backup.backUpNows).isEqualTo(1)
    }

    @Test
    fun choosingOpensTheChoice() = runTest(dispatcher) {
        backup.state.value = BackupState.ChoicePending
        val viewModel = viewModel()
        runCurrent()

        viewModel.events.test {
            viewModel.onAction(YouAction.OnBackUpNow)
            runCurrent()
            assertThat(awaitItem()).isEqualTo(YouEvent.OpenBackupChoice)
        }
        assertThat(backup.backUpNows).isEqualTo(0)
    }

    @Test
    fun showsTheProfile() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        assertThat(viewModel.state.value.profile).isEqualTo(alex)
        assertThat(viewModel.state.value.email).isEqualTo("a@b.co")
    }

    @Test
    fun deleteAsksFirst() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        viewModel.onAction(YouAction.OnDelete)
        runCurrent()
        assertThat(viewModel.state.value.confirmingDelete).isTrue()
        assertThat(account.deletes).isEqualTo(0)

        viewModel.onAction(YouAction.OnCancelDelete)
        assertThat(viewModel.state.value.confirmingDelete).isFalse()
        assertThat(account.deletes).isEqualTo(0)
    }

    @Test
    fun confirmDeleteCallsRepositoryThenCloses() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        viewModel.events.test {
            viewModel.onAction(YouAction.OnDelete)
            viewModel.onAction(YouAction.OnConfirmDelete)
            runCurrent()
            assertThat(awaitItem()).isEqualTo(YouEvent.Close)
        }
        assertThat(account.deletes).isEqualTo(1)
    }

    @Test
    fun deleteOfflineKeepsSheetWithMessage() = runTest(dispatcher) {
        account.deleteResult = Result.Error(AccountError.NO_INTERNET)
        val viewModel = viewModel()
        runCurrent()
        viewModel.onAction(YouAction.OnDelete)
        viewModel.onAction(YouAction.OnConfirmDelete)
        runCurrent()

        val state = viewModel.state.value
        assertThat(state.confirmingDelete).isTrue()
        assertThat(state.busy).isFalse()
        assertThat(state.message).isEqualTo(AccountError.NO_INTERNET.message())
        assertThat(state.profile).isNotNull()
    }

    @Test
    fun closingThePanelWhileDeletingStillShowsWhyItFailed() = runTest(dispatcher) {
        account.deleteResult = Result.Error(AccountError.NO_INTERNET)
        val viewModel = viewModel()
        runCurrent()
        viewModel.onAction(YouAction.OnDelete)
        viewModel.onAction(YouAction.OnConfirmDelete)
        // Swiped away before the answer came.
        viewModel.onAction(YouAction.OnCancelDelete)
        assertThat(viewModel.state.value.confirmingDelete).isFalse()
        runCurrent()

        val state = viewModel.state.value
        assertThat(state.confirmingDelete).isFalse()
        assertThat(state.busy).isFalse()
        assertThat(state.message).isEqualTo(AccountError.NO_INTERNET.message())
    }

    @Test
    fun signOutShowsItIsWorking() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        viewModel.onAction(YouAction.OnSignOut)
        assertThat(viewModel.state.value.signingOut).isTrue()
        runCurrent()
        assertThat(viewModel.state.value.signingOut).isFalse()
    }

    @Test
    fun signOutClosesYou() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        viewModel.events.test {
            viewModel.onAction(YouAction.OnSignOut)
            runCurrent()
            assertThat(awaitItem()).isEqualTo(YouEvent.Close)
        }
        assertThat(account.signOuts).isEqualTo(1)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class PrivacyViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val account = FakeAccountRepository(AccountState.SignedIn(alex, "a@b.co"))

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun aChoiceIsSavedAtOnce() = runTest(dispatcher) {
        val viewModel = PrivacyViewModel(account)
        viewModel.onAction(PrivacyAction.OnFindableBy(FindableBy.NO_ONE))
        runCurrent()
        assertThat(account.savedPrivacy).containsExactly(Privacy(findableBy = FindableBy.NO_ONE))
        assertThat(viewModel.state.value.privacy.findableBy).isEqualTo(FindableBy.NO_ONE)
    }

    @Test
    fun aFailedSaveIsPutBack() = runTest(dispatcher) {
        account.savePrivacyResult = Result.Error(AccountError.NO_INTERNET)
        val viewModel = PrivacyViewModel(account)
        viewModel.onAction(PrivacyAction.OnShareSunrises(false))
        runCurrent()
        assertThat(viewModel.state.value.privacy.shareSunrises).isTrue()
        assertThat(viewModel.state.value.message).isEqualTo(AccountError.NO_INTERNET.message())
    }

    @Test
    fun showsTheSavedChoicesWhenTheAccountLoadsLate() = runTest(dispatcher) {
        // Android brought the screen back before the account was read from the phone.
        val late = FakeAccountRepository(AccountState.SignedOut)
        val viewModel = PrivacyViewModel(late)
        viewModel.onAction(PrivacyAction.OnShareSunrises(false))
        runCurrent()
        // Nothing is known yet, so nothing is saved over the real choices.
        assertThat(late.savedPrivacy).isEmpty()

        late.state.value = AccountState.SignedIn(alex.copy(privacy = Privacy(findableBy = FindableBy.NO_ONE)), "a@b.co")
        runCurrent()
        assertThat(viewModel.state.value.privacy.findableBy).isEqualTo(FindableBy.NO_ONE)

        viewModel.onAction(PrivacyAction.OnShareSunrises(false))
        runCurrent()
        assertThat(late.savedPrivacy).containsExactly(Privacy(findableBy = FindableBy.NO_ONE, shareSunrises = false))
    }
}
