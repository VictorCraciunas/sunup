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
import dev.victorc.sunup.core.domain.wakeup.TEST_ALARM_ID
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

    /** "Use my backup": the phone's own alarms before restoring, and what happened to alarms, in order. */
    private var phoneAlarms = emptyList<WakeAlarm>()
    private val alarmLog = mutableListOf<String>()
    private var backupsAsked = 0

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        restore.onAdopt = { sendAll -> alarmLog += if (sendAll) "adopt:all" else "adopt" }
    }

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(mode: RestoreMode = RestoreMode.NEW_PHONE) = RestoreViewModel(
        restore = restore,
        account = account,
        settings = settings,
        mode = mode,
        phoneAlarms = { phoneAlarms },
        deleteAlarm = { id -> alarmLog += "delete:$id" },
        requestBackup = { backupsAsked++ },
        saveAlarm = { alarm ->
            alarmLog += "save:${alarm.id}"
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

    private val phoneSummary = BackupSummary(decks = 1, cards = 20, alarms = 1, sunrises = 2, streak = 2)

    @Test
    fun replaceShowsBothSides() = runTest(dispatcher) {
        restore.thisPhoneResult = Result.Success(phoneSummary)
        val viewModel = viewModel(RestoreMode.REPLACE)
        runCurrent()
        val state = viewModel.state.value
        assertThat(state.phase).isEqualTo(RestorePhase.FOUND)
        assertThat(state.summary).isEqualTo(summary)
        assertThat(state.thisPhone).isEqualTo(phoneSummary)
    }

    @Test
    fun useMyBackupSetsItsAlarmsThenRemovesThePhonesOld() = runTest(dispatcher) {
        phoneAlarms = listOf(
            WakeAlarm(id = "old1", time = LocalTime(6, 0)),
            WakeAlarm(id = TEST_ALARM_ID, time = LocalTime(12, 0)),
        )
        restore.restoreResult = Result.Success(listOf(WakeAlarm(id = "b1", time = LocalTime(7, 0))))
        val viewModel = viewModel(RestoreMode.REPLACE)
        runCurrent()

        viewModel.onAction(RestoreAction.OnRestore)
        runCurrent()

        assertThat(restore.replaces).containsExactly(true)
        // The backup's alarm is set before the phone's old one goes: never a moment with none.
        // Only then is the account this phone's backup, and a backup run sent for.
        assertThat(alarmLog).containsExactly("save:b1", "delete:old1", "adopt")
        assertThat(backupsAsked).isEqualTo(1)
        // Already set up: no permission checklist, and the first run isn't marked again.
        assertThat(viewModel.state.value.phase).isEqualTo(RestorePhase.DONE)
        assertThat(settings.onboardingDone).isFalse()
    }

    @Test
    fun replaceKeepsAnAlarmTheBackupAlsoHas() = runTest(dispatcher) {
        phoneAlarms = listOf(WakeAlarm(id = "same", time = LocalTime(6, 0)))
        restore.restoreResult = Result.Success(listOf(WakeAlarm(id = "same", time = LocalTime(7, 0))))
        val viewModel = viewModel(RestoreMode.REPLACE)
        runCurrent()

        viewModel.onAction(RestoreAction.OnRestore)
        runCurrent()

        assertThat(alarmLog).containsExactly("save:same", "adopt")
    }

    @Test
    fun aRefusedBackupAlarmKeepsThePhonesOld() = runTest(dispatcher) {
        phoneAlarms = listOf(WakeAlarm(id = "old1", time = LocalTime(6, 0)))
        restore.restoreResult = Result.Success(listOf(WakeAlarm(id = "b1", time = LocalTime(7, 0))))
        refused += "b1"
        val viewModel = viewModel(RestoreMode.REPLACE)
        runCurrent()

        viewModel.onAction(RestoreAction.OnRestore)
        runCurrent()

        // b1 couldn't be set: old1 still rings, so it stays, is backed up with the rest, and is listed.
        assertThat(alarmLog).containsExactly("save:b1", "save:b1", "adopt:all")
        assertThat(viewModel.state.value.phase).isEqualTo(RestorePhase.DONE)
        assertThat(viewModel.state.value.alarms).containsExactly(
            RestoredAlarmUi("06:00", "Once", on = true),
            RestoredAlarmUi("07:00", "Once", on = false, refused = true),
        )
    }

    @Test
    fun aBackupWithNoAlarmsKeepsThePhonesOld() = runTest(dispatcher) {
        phoneAlarms = listOf(WakeAlarm(id = "old1", time = LocalTime(6, 0)))
        restore.restoreResult = Result.Success(emptyList())
        val viewModel = viewModel(RestoreMode.REPLACE)
        runCurrent()

        viewModel.onAction(RestoreAction.OnRestore)
        runCurrent()

        assertThat(alarmLog).containsExactly("adopt:all")
        assertThat(viewModel.state.value.alarms).containsExactly(RestoredAlarmUi("06:00", "Once", on = true))
    }

    @Test
    fun failedReplaceLeavesThePhonesAlarms() = runTest(dispatcher) {
        phoneAlarms = listOf(WakeAlarm(id = "old1", time = LocalTime(6, 0)))
        restore.restoreResult = Result.Error(BackupError.NO_INTERNET)
        val viewModel = viewModel(RestoreMode.REPLACE)
        runCurrent()

        viewModel.onAction(RestoreAction.OnRestore)
        runCurrent()

        assertThat(alarmLog).isEmpty()
        assertThat(viewModel.state.value.phase).isEqualTo(RestorePhase.FOUND)
        assertThat(viewModel.state.value.problem).isEqualTo("No internet. Connect, then try again.")
    }

    @Test
    fun keepThisPhoneAsksThenForgets() = runTest(dispatcher) {
        val viewModel = viewModel(RestoreMode.REPLACE)
        runCurrent()

        viewModel.events.test {
            viewModel.onAction(RestoreAction.OnKeepThisPhone)
            runCurrent()
            assertThat(viewModel.state.value.confirmingKeep).isTrue()
            assertThat(restore.forgets).isEqualTo(0)

            viewModel.onAction(RestoreAction.OnConfirmKeep)
            runCurrent()
            assertThat(awaitItem()).isEqualTo(RestoreEvent.Kept)
        }
        assertThat(restore.forgets).isEqualTo(1)
        // This phone's rows go up now, into the emptied account.
        assertThat(backupsAsked).isEqualTo(1)
    }

    @Test
    fun noBackupAfterAllLeavesWithoutAsking() = runTest(dispatcher) {
        restore.findResult = Result.Success(null)
        val viewModel = viewModel(RestoreMode.REPLACE)

        viewModel.events.test {
            runCurrent()
            assertThat(awaitItem()).isEqualTo(RestoreEvent.Kept)
        }
        assertThat(restore.forgets).isEqualTo(0)
        assertThat(backupsAsked).isEqualTo(1)
    }

    @Test
    fun signOutInsteadChangesNothing() = runTest(dispatcher) {
        val viewModel = viewModel(RestoreMode.REPLACE)
        runCurrent()

        viewModel.events.test {
            viewModel.onAction(RestoreAction.OnSignOut)
            runCurrent()
            assertThat(awaitItem()).isEqualTo(RestoreEvent.Left)
        }
        assertThat(account.signOuts).isEqualTo(1)
        assertThat(restore.forgets).isEqualTo(0)
        assertThat(restore.replaces).isEmpty()
    }

    @Test
    fun backBeforeChoosingLeavesStillSignedIn() = runTest(dispatcher) {
        val viewModel = viewModel(RestoreMode.REPLACE)
        runCurrent()

        viewModel.events.test {
            viewModel.onAction(RestoreAction.OnBack)
            runCurrent()
            assertThat(awaitItem()).isEqualTo(RestoreEvent.Later)
        }
        assertThat(account.signOuts).isEqualTo(0)
    }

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
    var thisPhoneResult: Result<BackupSummary, BackupError> = Result.Success(BackupSummary(0, 0, 0, 0, 0))
    var rebuildsDuringRestore: List<String> = emptyList()
    var forgets = 0

    /** Each restore's "replace". */
    val replaces = mutableListOf<Boolean>()
    var onAdopt: (sendAll: Boolean) -> Unit = {}

    override suspend fun adopt(sendAll: Boolean) = onAdopt(sendAll)

    override suspend fun find(): Result<BackupSummary?, BackupError> = findResult

    override suspend fun thisPhone(): Result<BackupSummary, BackupError> = thisPhoneResult

    override suspend fun restore(
        rebuildMap: suspend (packId: String) -> Unit,
        replace: Boolean,
    ): Result<List<WakeAlarm>, BackupError> {
        replaces += replace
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
