package dev.victorc.sunup.core.sync.backup

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import dev.victorc.sunup.core.domain.DataError
import dev.victorc.sunup.core.domain.EmptyResult
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.account.AccountError
import dev.victorc.sunup.core.domain.account.AccountRepository
import dev.victorc.sunup.core.domain.account.AccountState
import dev.victorc.sunup.core.domain.account.AvatarColor
import dev.victorc.sunup.core.domain.account.Privacy
import dev.victorc.sunup.core.domain.account.Profile
import dev.victorc.sunup.core.domain.backup.BACKUP_OVERLAP_MILLIS
import dev.victorc.sunup.core.domain.backup.BackupError
import dev.victorc.sunup.core.domain.backup.BackupMarks
import dev.victorc.sunup.core.domain.backup.BackupOwner
import dev.victorc.sunup.core.domain.backup.BackupPause
import dev.victorc.sunup.core.domain.backup.BackupState
import dev.victorc.sunup.core.domain.morning.MorningInfoSettings
import dev.victorc.sunup.core.domain.settings.AppSettingsRepository
import kotlin.test.Test
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/** The rules of one backup run, with a pretend server and pretend tables. */
@OptIn(ExperimentalCoroutinesApi::class)
class BackupRunTest {

    private val alex = AccountState.SignedIn(Profile("u1", "Alex", "alex", AvatarColor.SUN), "a@b.co")
    private val account = TestAccount(alex)
    private val marks = TestMarks()
    private val server = TestServer()
    private val source = TestSource()
    private val settings = TestSettings()
    private var paused = false
    private var nowMillis = 10_000_000L
    private val clock = object : Clock {
        override fun now(): Instant = Instant.fromEpochMilliseconds(nowMillis)
    }

    /** This phone already backs up to Alex's account, unless a test says otherwise. */
    private val owner = TestOwner("u1")

    /** A repository that has already done the run that starting signed in begins. */
    private fun TestScope.repository(): SupabaseBackupRepository {
        val repository = SupabaseBackupRepository(server, source, backgroundScope, account, marks, BackupPause { paused }, clock, settings, owner)
        runCurrent()
        return repository
    }

    @Test
    fun otherPhonesBackupWaitsForTheChoice() = runTest {
        owner.userId = null
        server.tablesWithRows = setOf("alarms")
        source.changes = changes(decks = 2)
        val repository = repository()

        assertThat(repository.state.value).isEqualTo(BackupState.ChoicePending)
        assertThat(server.sent).isEmpty()
        assertThat(owner.userId).isNull()
        assertThat(marks.get("u1")).isNull()
    }

    @Test
    fun newAccountWithNoBackupBecomesOwnerAndSends() = runTest {
        owner.userId = null
        source.changes = changes(decks = 2)
        val repository = repository()

        assertThat(owner.userId).isEqualTo("u1")
        assertThat(server.sent).containsExactly("decks" to 2, "app_settings" to 1)
        assertThat(repository.state.value).isEqualTo(BackupState.On(nowMillis))
    }

    @Test
    fun markWithoutOwnerIsTakenAsThisPhone() = runTest {
        // Signed in when this version came: the backup already is this phone's.
        owner.userId = null
        marks.set("u1", 5_000_000L)
        server.tablesWithRows = setOf("decks")
        val repository = repository()

        assertThat(owner.userId).isEqualTo("u1")
        assertThat(server.selected).isEmpty()
        assertThat(repository.state.value).isEqualTo(BackupState.On(nowMillis))
    }

    @Test
    fun sameOwnerAfterSignOutRunsWithoutAsking() = runTest {
        // Signing out forgot the mark, but the phone still backs up to this account.
        server.tablesWithRows = setOf("decks")
        source.changes = changes(decks = 1)
        repository()

        assertThat(server.selected).isEmpty()
        assertThat(server.sent).containsExactly("decks" to 1, "app_settings" to 1)
    }

    @Test
    fun ownerCheckThatFailsSendsNothingAndClaimsNothing() = runTest {
        owner.userId = null
        server.failOn = "decks"
        source.changes = changes(decks = 1)
        val repository = repository()

        assertThat(repository.state.value).isEqualTo(BackupState.Waiting(null, BackupError.UNKNOWN))
        assertThat(owner.userId).isNull()
        assertThat(server.sent).isEmpty()
    }

    @Test
    fun anotherAccountOwningThisPhoneStillAsks() = runTest {
        owner.userId = "u2"
        server.tablesWithRows = setOf("notes")
        val repository = repository()

        assertThat(repository.state.value).isEqualTo(BackupState.ChoicePending)
        assertThat(owner.userId).isEqualTo("u2")
        assertThat(server.sent).isEmpty()
    }

    @Test
    fun pausedStaysPausedWhenALaterCheckCantFinish() = runTest {
        owner.userId = null
        server.tablesWithRows = setOf("alarms")
        val repository = repository()

        // Left in the background: the sign-in isn't ready, then no internet.
        server.readiness = ServerReady.LATER
        repository.backUpNow()
        assertThat(repository.state.value).isEqualTo(BackupState.ChoicePending)
        server.readiness = ServerReady.NO_INTERNET
        repository.backUpNow()
        assertThat(repository.state.value).isEqualTo(BackupState.ChoicePending)
        assertThat(server.sent).isEmpty()
    }

    @Test
    fun onceChosenTheNextRunGoesOn() = runTest {
        owner.userId = null
        server.tablesWithRows = setOf("alarms")
        source.changes = changes(decks = 1)
        val repository = repository()

        // "Keep this phone's": the account is emptied and this phone becomes its backup.
        owner.userId = "u1"
        repository.backUpNow()

        assertThat(server.sent).containsExactly("decks" to 1, "app_settings" to 1)
        assertThat(repository.state.value).isEqualTo(BackupState.On(nowMillis))
    }

    @Test
    fun startingSignedInBacksUp() = runTest {
        source.changes = changes(decks = 2)
        val repository = repository()
        // Everything, the first time; then the "You're up!" switches.
        assertThat(source.sinces).containsExactly(0L)
        assertThat(server.sent).containsExactly("decks" to 2, "app_settings" to 1)
        assertThat(marks.get("u1")).isEqualTo(nowMillis)
        assertThat(repository.state.value).isEqualTo(BackupState.On(nowMillis))
    }

    @Test
    fun nothingChangedSendsNothing() = runTest {
        val repository = repository()
        server.sent.clear()
        nowMillis += 5_000

        assertThat(repository.backUpNow()).isEqualTo(Result.Success(Unit))
        assertThat(server.sent).isEmpty()
        // Still up to date as of now.
        assertThat(repository.state.value).isEqualTo(BackupState.On(nowMillis))
    }

    @Test
    fun theSwitchesAreSentAgainOnlyWhenTheyChange() = runTest {
        val repository = repository()
        server.sent.clear()
        settings.info = MorningInfoSettings(weather = true, calendar = false)
        repository.backUpNow()
        repository.backUpNow()
        assertThat(server.sent).containsExactly("app_settings" to 1)
    }

    @Test
    fun aLaterRunLooksBackAMinute() = runTest {
        val repository = repository()
        val mark = nowMillis
        nowMillis += 300_000
        repository.backUpNow()
        assertThat(source.sinces.last()).isEqualTo(mark - BACKUP_OVERLAP_MILLIS)
    }

    @Test
    fun theMarkMovesOnlyWhenEverythingArrived() = runTest {
        val repository = repository()
        val before = marks.get("u1")
        server.sent.clear()
        source.changes = changes(decks = 1, alarms = 1)
        server.failOn = "alarms"
        nowMillis += 5_000

        assertThat(repository.backUpNow()).isEqualTo(Result.Error(BackupError.UNKNOWN))
        assertThat(server.sent).containsExactly("decks" to 1)
        assertThat(marks.get("u1")).isEqualTo(before)
        assertThat(repository.state.value).isEqualTo(BackupState.Waiting(before, BackupError.UNKNOWN))

        // The next try sends the same rows again, and only then moves on.
        server.failOn = null
        assertThat(repository.backUpNow()).isEqualTo(Result.Success(Unit))
        assertThat(server.sent).containsExactly("decks" to 1, "decks" to 1, "alarms" to 1)
        assertThat(marks.get("u1")).isEqualTo(nowMillis)
        assertThat(repository.state.value).isEqualTo(BackupState.On(nowMillis))
    }

    @Test
    fun aDeletedDeckCardOrAlarmIsRemovedFromTheAccount() = runTest {
        // One phone per person: nothing needs to remember what was deleted, so it just goes.
        val repository = repository()
        server.sent.clear()
        source.changes = changes(decks = 1, deletedDecks = 1, deletedNotes = 2, alarms = 1, deletedAlarms = 1)

        assertThat(repository.backUpNow()).isEqualTo(Result.Success(Unit))
        assertThat(server.sent).containsExactly("decks" to 1, "alarms" to 1)
        assertThat(server.deleted).containsExactly(
            "decks" to listOf("gone-d0"),
            "notes" to listOf("gone-n0", "gone-n1"),
            "alarms" to listOf("gone-a0"),
        )
    }

    @Test
    fun aFailedDeleteIsTriedAgain() = runTest {
        val repository = repository()
        val before = marks.get("u1")
        source.changes = changes(deletedAlarms = 1)
        server.failOn = "alarms"
        nowMillis += 5_000

        assertThat(repository.backUpNow()).isEqualTo(Result.Error(BackupError.UNKNOWN))
        assertThat(marks.get("u1")).isEqualTo(before)

        server.failOn = null
        repository.backUpNow()
        assertThat(server.deleted).containsExactly("alarms" to listOf("gone-a0"))
        assertThat(marks.get("u1")).isEqualTo(nowMillis)
    }

    @Test
    fun aBigTableGoesInBatches() = runTest {
        val repository = repository()
        server.sent.clear()
        source.changes = changes(log = 1_201)
        repository.backUpNow()
        assertThat(server.sent).containsExactly("review_log" to 500, "review_log" to 500, "review_log" to 201)
    }

    @Test
    fun noInternetWaits() = runTest {
        val repository = repository()
        val before = marks.get("u1")
        server.sent.clear()
        source.changes = changes(decks = 1)
        server.readiness = ServerReady.NO_INTERNET

        assertThat(repository.backUpNow()).isEqualTo(Result.Error(BackupError.NO_INTERNET))
        assertThat(server.sent).isEmpty()
        assertThat(marks.get("u1")).isEqualTo(before)
        assertThat(repository.state.value).isEqualTo(BackupState.Waiting(before, BackupError.NO_INTERNET))
    }

    @Test
    fun aSignInThatIsNotReadyYetIsNotAProblem() = runTest {
        // The app is in the background, or the sign-in is still being renewed: later, quietly.
        val repository = repository()
        val before = marks.get("u1")
        server.sent.clear()
        source.changes = changes(decks = 1)
        server.readiness = ServerReady.LATER

        repository.backUpNow()
        assertThat(server.sent).isEmpty()
        assertThat(marks.get("u1")).isEqualTo(before)
        assertThat(repository.state.value).isEqualTo(BackupState.On(before))
    }

    @Test
    fun nothingStartsWhileAnAlarmRings() = runTest {
        val repository = repository()
        val before = marks.get("u1")
        server.sent.clear()
        source.changes = changes(decks = 1)
        paused = true

        repository.request()
        runCurrent()
        repository.backUpNow()
        assertThat(server.sent).isEmpty()
        assertThat(repository.state.value).isEqualTo(BackupState.On(before))
    }

    @Test
    fun anAlarmThatStartsHalfWayStopsTheRun() = runTest {
        val repository = repository()
        val before = marks.get("u1")
        server.sent.clear()
        source.changes = changes(decks = 1, alarms = 1)
        server.afterUpsert = { paused = true }

        repository.backUpNow()
        assertThat(server.sent).containsExactly("decks" to 1)
        assertThat(marks.get("u1")).isEqualTo(before)
    }

    @Test
    fun signingOutHalfWayStopsTheRun() = runTest {
        val repository = repository()
        server.sent.clear()
        source.changes = changes(decks = 1, alarms = 1)
        server.afterUpsert = { account.state.value = AccountState.SignedOut }

        assertThat(repository.backUpNow()).isEqualTo(Result.Error(BackupError.NOT_SIGNED_IN))
        assertThat(server.sent).containsExactly("decks" to 1)
        runCurrent()
        assertThat(repository.state.value).isEqualTo(BackupState.Off)
    }

    @Test
    fun signingOutTurnsItOffAndTheNextSignInSendsEverything() = runTest {
        val repository = repository()
        account.state.value = AccountState.SignedOut
        runCurrent()
        assertThat(repository.state.value).isEqualTo(BackupState.Off)
        assertThat(marks.get("u1")).isNull()

        account.state.value = alex
        runCurrent()
        assertThat(source.sinces.last()).isEqualTo(0L)
        assertThat(repository.state.value).isEqualTo(BackupState.On(nowMillis))
    }

    @Test
    fun nothingIsBackedUpBeforeTheFirstRunIsDone() = runTest {
        // Signing in on a new phone happens before restore: backing up then would send the new
        // phone's defaults over the backup that is about to be restored.
        settings.onboardingDone = false
        source.changes = changes(decks = 1)
        val repository = repository()

        repository.backUpNow()
        assertThat(server.sent).isEmpty()
        assertThat(marks.get("u1")).isNull()
        assertThat(repository.state.value).isEqualTo(BackupState.On(null))

        settings.onboardingDone = true
        repository.backUpNow()
        assertThat(server.sent).containsExactly("decks" to 1, "app_settings" to 1)
    }

    @Test
    fun signedOutThereIsNoBackup() = runTest {
        account.state.value = AccountState.SignedOut
        val repository = repository()
        assertThat(repository.state.value).isEqualTo(BackupState.Off)
        assertThat(repository.backUpNow()).isEqualTo(Result.Error(BackupError.NOT_SIGNED_IN))
        repository.request()
        runCurrent()
        assertThat(server.sent).isEmpty()
    }

    private fun changes(
        decks: Int = 0,
        alarms: Int = 0,
        log: Int = 0,
        deletedDecks: Int = 0,
        deletedNotes: Int = 0,
        deletedAlarms: Int = 0,
    ) = BackupChanges(
        decks = List(decks) { deck("d$it", deletedAt = null) } + List(deletedDecks) { deck("gone-d$it", deletedAt = 9) },
        notes = List(deletedNotes) { NoteRow("gone-n$it", "d1", "WORD", "a", "b", "[]", null, null, null, null, "[]", "PICK_MEANING", null, "[]", 1, 2, 9) },
        states = emptyList(),
        log = List(log) { ReviewLogRow("l$it", "n1", "FORWARD", "PICK_MEANING", "GOOD", "MORNING", 7, null, 7, null) },
        sessions = emptyList(),
        alarms = List(alarms) { alarm("a$it", deletedAt = null) } + List(deletedAlarms) { alarm("gone-a$it", deletedAt = 9) },
    )

    private fun deck(id: String, deletedAt: Long?) = DeckRow(id, "Deck", "STUDY", null, null, false, 5, "", null, null, 1, 2, deletedAt)

    private fun alarm(id: String, deletedAt: Long?) = AlarmRow(id, 420, 0, true, "", null, "ONE_CARD", false, 1, 2, deletedAt)
}

private class TestServer : BackupServer {
    var readiness = ServerReady.YES
    var failOn: String? = null
    var afterUpsert: () -> Unit = {}

    /** Table and how many rows, in the order they arrived. */
    val sent = mutableListOf<Pair<String, Int>>()

    /** Table and the ids removed, in the order they arrived. */
    val deleted = mutableListOf<Pair<String, List<String>>>()

    override suspend fun ready(): ServerReady = readiness

    override suspend fun upsert(table: String, conflict: String, rows: JsonArray) {
        if (table == failOn) throw IllegalStateException("the server said no")
        sent += table to rows.size
        afterUpsert()
    }

    override suspend fun delete(table: String, ids: List<String>) {
        if (table == failOn) throw IllegalStateException("the server said no")
        deleted += table to ids
    }

    /** Tables that hold rows in the account (each answers one row). */
    var tablesWithRows = emptySet<String>()

    /** Tables asked for rows, in order. */
    val selected = mutableListOf<String>()

    override suspend fun select(table: String, orderBy: List<String>, from: Long, to: Long): JsonArray {
        if (table == failOn) throw IllegalStateException("the server said no")
        selected += table
        return if (table in tablesWithRows && from == 0L) JsonArray(listOf(JsonObject(emptyMap()))) else JsonArray(emptyList())
    }

    override suspend fun deleteAll(table: String, userId: String) = Unit
}

private class TestOwner(var userId: String?) : BackupOwner {
    override suspend fun get(): String? = userId
    override suspend fun set(userId: String) {
        this.userId = userId
    }
}

private class TestSource : BackupSource {
    var changes = BackupChanges(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
    val sinces = mutableListOf<Long>()

    override suspend fun changedSince(since: Long): BackupChanges {
        sinces += since
        return changes
    }
}

private class TestMarks : BackupMarks {
    private val marks = mutableMapOf<String, Long>()
    override suspend fun get(userId: String): Long? = marks[userId]
    override suspend fun set(userId: String, mark: Long) {
        marks[userId] = mark
    }
    override suspend fun clear(userId: String) {
        marks.remove(userId)
    }
}

private class TestSettings : AppSettingsRepository {
    var info = MorningInfoSettings()
    var onboardingDone = true
    override fun observeOnboardingDone(): Flow<Boolean> = flowOf(onboardingDone)
    override suspend fun setOnboardingDone(): EmptyResult<DataError.Local> = Result.Success(Unit)
    override fun observeMorningInfo(): Flow<MorningInfoSettings> = flowOf(info)
    override suspend fun setShowWeather(on: Boolean): EmptyResult<DataError.Local> = Result.Success(Unit)
    override suspend fun setShowCalendar(on: Boolean): EmptyResult<DataError.Local> = Result.Success(Unit)
}

private class TestAccount(initial: AccountState) : AccountRepository {
    override val state = MutableStateFlow(initial)
    override val linkProblem: StateFlow<AccountError?> = MutableStateFlow(null)
    override suspend fun sendCode(email: String): EmptyResult<AccountError> = Result.Success(Unit)
    override suspend fun verifyCode(email: String, code: String): EmptyResult<AccountError> = Result.Success(Unit)
    override fun openSignInLink(link: String) = Unit
    override suspend fun isUsernameFree(username: String): Result<Boolean, AccountError> = Result.Success(true)
    override suspend fun saveProfile(name: String, username: String, color: AvatarColor): EmptyResult<AccountError> = Result.Success(Unit)
    override suspend fun savePrivacy(privacy: Privacy): EmptyResult<AccountError> = Result.Success(Unit)
    override suspend fun signOut(): EmptyResult<AccountError> = Result.Success(Unit)
    override suspend fun deleteAccount(): EmptyResult<AccountError> = Result.Success(Unit)
}
