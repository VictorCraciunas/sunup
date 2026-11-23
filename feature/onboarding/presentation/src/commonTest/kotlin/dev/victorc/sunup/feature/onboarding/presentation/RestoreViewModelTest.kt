package dev.victorc.sunup.feature.onboarding.presentation

import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import dev.victorc.sunup.core.alarm.AlarmError
import dev.victorc.sunup.core.domain.DataError
import dev.victorc.sunup.core.domain.EmptyResult
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.account.AccountError
import dev.victorc.sunup.core.domain.account.AccountRepository
import dev.victorc.sunup.core.domain.account.AccountState
import dev.victorc.sunup.core.domain.account.AvatarColor
import dev.victorc.sunup.core.domain.account.Privacy
import dev.victorc.sunup.core.domain.account.Profile
import dev.victorc.sunup.core.domain.backup.BackupError
import dev.victorc.sunup.core.domain.backup.BackupSummary
import dev.victorc.sunup.core.domain.backup.RestoreRepository
import dev.victorc.sunup.core.domain.morning.MorningInfoSettings
import dev.victorc.sunup.core.domain.settings.AppSettingsRepository
import dev.victorc.sunup.core.domain.wakeup.WakeAlarm
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalTime

@OptIn(ExperimentalCoroutinesApi::class)
class RestoreViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val summary = BackupSummary(decks = 4, cards = 312, alarms = 3, sunrises = 47, streak = 12)
    private val restore = FakeRestore(Result.Success(summary))
    private val account = FakeAccount(AccountState.SignedIn(Profile("u1", "Alex", "alex", AvatarColor.SUN), "you@example.com"))
    private val settings = FakeSettings()

    /** Alarms whose saving fails while switched on (e.g. notifications off). */
    private val refused = mutableSetOf<String>()

    /** Alarms the engine sets but whose app copy fails to save (AlarmError.NOT_SAVED). */
    private val notSaved = mutableSetOf<String>()
    private val saved = mutableListOf<WakeAlarm>()
    private val rebuilt = mutableListOf<String>()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = RestoreViewModel(
        restore = restore,
        account = account,
        settings = settings,
        saveAlarm = { alarm ->
            if (alarm.enabled && alarm.id in refused) {
                Result.Error(AlarmError.NOTIFICATIONS_OFF)
            } else if (alarm.id in notSaved) {
                saved += alarm
                Result.Error(AlarmError.NOT_SAVED)
            } else {
                saved += alarm
                Result.Success<Instant?>(null)
            }
        },
        rebuildMap = { rebuilt += it },
    )

    @Test
    fun aBackupIsFoundAndSummed() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        assertThat(viewModel.state.value.phase).isEqualTo(RestorePhase.FOUND)
        assertThat(viewModel.state.value.summary).isEqualTo(summary)
    }

    @Test
    fun noBackupSaysForWhichEmail() = runTest(dispatcher) {
        restore.findResult = Result.Success(null)
        val viewModel = viewModel()
        runCurrent()
        assertThat(viewModel.state.value.phase).isEqualTo(RestorePhase.NONE)
        assertThat(viewModel.state.value.email).isEqualTo("you@example.com")
    }

    @Test
    fun noInternetCanTryAgain() = runTest(dispatcher) {
        restore.findResult = Result.Error(BackupError.NO_INTERNET)
        val viewModel = viewModel()
        runCurrent()
        assertThat(viewModel.state.value.phase).isEqualTo(RestorePhase.FINDING)
        assertThat(viewModel.state.value.problem).isEqualTo(BackupError.NO_INTERNET.restoreMessage())

        restore.findResult = Result.Success(summary)
        viewModel.onAction(RestoreAction.OnTryAgain)
        runCurrent()
        assertThat(viewModel.state.value.phase).isEqualTo(RestorePhase.FOUND)
        assertThat(viewModel.state.value.problem).isNull()
    }

    @Test
    fun restoreThenPermissionsThenTheAlarms() = runTest(dispatcher) {
        val work = WakeAlarm(id = "a1", time = LocalTime(7, 0), repeatDays = setOf(DayOfWeek.MONDAY))
        val weekend = WakeAlarm(id = "a2", time = LocalTime(9, 30), repeatDays = setOf(DayOfWeek.SATURDAY))
        val old = WakeAlarm(id = "a3", time = LocalTime(6, 15), enabled = false)
        restore.restoreResult = Result.Success(listOf(weekend, work, old))
        refused += "a2"
        val viewModel = viewModel()
        runCurrent()

        viewModel.onAction(RestoreAction.OnRestore)
        runCurrent()
        assertThat(viewModel.state.value.phase).isEqualTo(RestorePhase.PERMISSIONS)
        // Nothing rings before the phone allows it.
        assertThat(saved).isEmpty()

        viewModel.onAction(RestoreAction.OnPermissionsDone)
        runCurrent()
        val state = viewModel.state.value
        assertThat(state.phase).isEqualTo(RestorePhase.DONE)
        assertThat(state.alarms).containsExactly(
            // Was off on the old phone: still off.
            RestoredAlarmUi("06:15", "Once", on = false),
            RestoredAlarmUi("07:00", "Mon", on = true),
            // Couldn't be set: kept, switched off, to switch on later.
            RestoredAlarmUi("09:30", "Sat", on = false, refused = true),
        )
        assertThat(saved.map { it.id to it.enabled }).containsExactly("a3" to false, "a1" to true, "a2" to false)
        assertThat(settings.onboardingDone).isTrue()

        viewModel.events.test {
            viewModel.onAction(RestoreAction.OnFinish)
            runCurrent()
            assertThat(awaitItem()).isEqualTo(RestoreEvent.Finished)
        }
    }

    @Test
    fun anAlarmThatRingsButWasntSavedInTheAppCountsAsSet() = runTest(dispatcher) {
        // NOT_SAVED: the engine has it (it rings); only the app's copy failed. Don't switch it off.
        restore.restoreResult = Result.Success(listOf(WakeAlarm(id = "a1", time = LocalTime(7, 0))))
        notSaved += "a1"
        val viewModel = viewModel()
        runCurrent()
        viewModel.onAction(RestoreAction.OnRestore)
        runCurrent()
        viewModel.onAction(RestoreAction.OnPermissionsDone)
        runCurrent()
        assertThat(viewModel.state.value.alarms.single().on).isTrue()
        assertThat(saved.map { it.enabled }).containsExactly(true)
    }

    @Test
    fun backBeforeRestoringSignsOutAndLeaves() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        viewModel.events.test {
            viewModel.onAction(RestoreAction.OnBack)
            runCurrent()
            assertThat(awaitItem()).isEqualTo(RestoreEvent.Left)
        }
        // Back on the welcome screen signed out, so "Get started" can't back up into this account.
        assertThat(account.signOuts).isEqualTo(1)
    }

    @Test
    fun backWhileRestoringOrSettingAlarmsDoesNothing() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        viewModel.onAction(RestoreAction.OnRestore)
        runCurrent()
        assertThat(viewModel.state.value.phase).isEqualTo(RestorePhase.PERMISSIONS)
        viewModel.events.test {
            viewModel.onAction(RestoreAction.OnBack)
            runCurrent()
            expectNoEvents()
        }
        assertThat(viewModel.state.value.phase).isEqualTo(RestorePhase.PERMISSIONS)
        assertThat(account.signOuts).isEqualTo(0)
    }

    @Test
    fun backOnWelcomeBackFinishes() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        viewModel.onAction(RestoreAction.OnRestore)
        runCurrent()
        viewModel.onAction(RestoreAction.OnPermissionsDone)
        runCurrent()
        viewModel.events.test {
            viewModel.onAction(RestoreAction.OnBack)
            runCurrent()
            assertThat(awaitItem()).isEqualTo(RestoreEvent.Finished)
        }
    }

    @Test
    fun startFreshWhenTheBackupCouldntBeReachedSignsOut() = runTest(dispatcher) {
        // Whether there is a backup isn't known: carrying on signed in would back this phone up into it.
        restore.findResult = Result.Error(BackupError.NO_INTERNET)
        val viewModel = viewModel()
        runCurrent()
        viewModel.events.test {
            viewModel.onAction(RestoreAction.OnStartFresh)
            runCurrent()
            assertThat(awaitItem()).isEqualTo(RestoreEvent.StartFresh)
        }
        assertThat(account.signOuts).isEqualTo(1)
        assertThat(restore.forgets).isEqualTo(0)
    }

    @Test
    fun aRestoreThatFailsCanBeTriedAgain() = runTest(dispatcher) {
        restore.restoreResult = Result.Error(BackupError.NO_INTERNET)
        val viewModel = viewModel()
        runCurrent()
        viewModel.onAction(RestoreAction.OnRestore)
        runCurrent()
        assertThat(viewModel.state.value.phase).isEqualTo(RestorePhase.FOUND)
        assertThat(viewModel.state.value.problem).isEqualTo(BackupError.NO_INTERNET.restoreMessage())

        restore.restoreResult = Result.Success(emptyList())
        viewModel.onAction(RestoreAction.OnTryAgain)
        runCurrent()
        assertThat(viewModel.state.value.phase).isEqualTo(RestorePhase.PERMISSIONS)
    }

    @Test
    fun startFreshAsksFirstThenDeletesTheBackup() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        viewModel.events.test {
            viewModel.onAction(RestoreAction.OnStartFresh)
            runCurrent()
            assertThat(viewModel.state.value.confirmingFresh).isTrue()
            assertThat(restore.forgets).isEqualTo(0)

            viewModel.onAction(RestoreAction.OnConfirmStartFresh)
            runCurrent()
            assertThat(restore.forgets).isEqualTo(1)
            assertThat(awaitItem()).isEqualTo(RestoreEvent.StartFresh)
        }
        assertThat(viewModel.state.value.confirmingFresh).isFalse()
    }

    @Test
    fun startFreshWithNoBackupNeedsNoQuestion() = runTest(dispatcher) {
        restore.findResult = Result.Success(null)
        val viewModel = viewModel()
        runCurrent()
        viewModel.events.test {
            viewModel.onAction(RestoreAction.OnStartFresh)
            runCurrent()
            assertThat(awaitItem()).isEqualTo(RestoreEvent.StartFresh)
        }
        assertThat(restore.forgets).isEqualTo(0)
    }

    @Test
    fun anotherEmailSignsOutFirst() = runTest(dispatcher) {
        restore.findResult = Result.Success(null)
        val viewModel = viewModel()
        runCurrent()
        viewModel.events.test {
            viewModel.onAction(RestoreAction.OnTryAnotherEmail)
            runCurrent()
            assertThat(awaitItem()).isEqualTo(RestoreEvent.SignInAgain)
        }
        assertThat(account.signOuts).isEqualTo(1)
    }

    @Test
    fun aMapDeckIsRebuiltThroughTheGivenWay() = runTest(dispatcher) {
        restore.rebuildsDuringRestore = listOf("geo-europe")
        val viewModel = viewModel()
        runCurrent()
        viewModel.onAction(RestoreAction.OnRestore)
        runCurrent()
        assertThat(rebuilt).containsExactly("geo-europe")
    }
}

private class FakeRestore(var findResult: Result<BackupSummary?, BackupError>) : RestoreRepository {
    var restoreResult: Result<List<WakeAlarm>, BackupError> = Result.Success(emptyList())
    var rebuildsDuringRestore: List<String> = emptyList()
    var forgets = 0

    override suspend fun find(): Result<BackupSummary?, BackupError> = findResult

    override suspend fun restore(rebuildMap: suspend (packId: String) -> Unit): Result<List<WakeAlarm>, BackupError> {
        rebuildsDuringRestore.forEach { rebuildMap(it) }
        return restoreResult
    }

    override suspend fun forget(): EmptyResult<BackupError> {
        forgets++
        return Result.Success(Unit)
    }
}

private class FakeSettings : AppSettingsRepository {
    var onboardingDone = false
    override fun observeOnboardingDone(): Flow<Boolean> = flowOf(onboardingDone)
    override suspend fun setOnboardingDone(): EmptyResult<DataError.Local> {
        onboardingDone = true
        return Result.Success(Unit)
    }
    override fun observeMorningInfo(): Flow<MorningInfoSettings> = flowOf(MorningInfoSettings())
    override suspend fun setShowWeather(on: Boolean): EmptyResult<DataError.Local> = Result.Success(Unit)
    override suspend fun setShowCalendar(on: Boolean): EmptyResult<DataError.Local> = Result.Success(Unit)
}

private class FakeAccount(initial: AccountState) : AccountRepository {
    override val state = MutableStateFlow(initial)
    override val linkProblem: StateFlow<AccountError?> = MutableStateFlow(null)
    var signOuts = 0
    override suspend fun sendCode(email: String): EmptyResult<AccountError> = Result.Success(Unit)
    override suspend fun verifyCode(email: String, code: String): EmptyResult<AccountError> = Result.Success(Unit)
    override fun openSignInLink(link: String) = Unit
    override suspend fun isUsernameFree(username: String): Result<Boolean, AccountError> = Result.Success(true)
    override suspend fun saveProfile(name: String, username: String, color: AvatarColor): EmptyResult<AccountError> = Result.Success(Unit)
    override suspend fun savePrivacy(privacy: Privacy): EmptyResult<AccountError> = Result.Success(Unit)
    override suspend fun signOut(): EmptyResult<AccountError> {
        signOuts++
        state.value = AccountState.SignedOut
        return Result.Success(Unit)
    }
    override suspend fun deleteAccount(): EmptyResult<AccountError> = Result.Success(Unit)
}
