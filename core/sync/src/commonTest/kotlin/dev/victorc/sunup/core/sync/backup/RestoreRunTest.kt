package dev.victorc.sunup.core.sync.backup

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import dev.victorc.sunup.core.database.entity.DeckEntity
import dev.victorc.sunup.core.database.entity.NoteEntity
import dev.victorc.sunup.core.database.entity.ReviewLogEntity
import dev.victorc.sunup.core.database.entity.ReviewStateEntity
import dev.victorc.sunup.core.database.entity.WakeSessionEntity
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
import dev.victorc.sunup.core.domain.backup.BackupMarks
import dev.victorc.sunup.core.domain.backup.BackupOwner
import dev.victorc.sunup.core.domain.backup.BackupSummary
import dev.victorc.sunup.core.domain.morning.MorningInfoSettings
import dev.victorc.sunup.core.domain.settings.AppSettingsRepository
import dev.victorc.sunup.core.domain.wakeup.TEST_ALARM_ID
import kotlin.test.Test
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/** The rules of restore, with a pretend server and a pretend phone database. */
class RestoreRunTest {

    private val server = RestoreTestServer()
    private val target = RestoreTestTarget()
    private val marks = RestoreTestMarks()
    private val settings = RestoreTestSettings()
    private val account = RestoreTestAccount(AccountState.SignedIn(Profile("u1", "Alex", "alex", AvatarColor.SUN), "a@b.co"))

    // Sunday 23 Nov 2026, 10:00 UTC.
    private val now = Instant.parse("2026-11-23T10:00:00Z")
    private val today = LocalDate(2026, 11, 23)
    private val clock = object : Clock {
        override fun now(): Instant = this@RestoreRunTest.now
    }

    private val owner = RestoreTestOwner()
    private val phone = RestoreTestSource()

    private val repository = SupabaseRestoreRepository(
        server, target, account, marks, settings, clock, source = phone, owner = owner, timeZone = { TimeZone.UTC },
    )

    @Test
    fun replaceTellsTheTargetToClearFirst() = runTest {
        server.put("decks", DeckRow.serializer(), deck("d1"))
        repository.find()

        repository.restore(rebuildMap = {}, replace = true)

        assertThat(target.replaced).containsExactly(true)
        assertThat(target.written).containsExactly(listOf(1, 0, 0, 0, 0))
    }

    @Test
    fun aNewPhoneRestoreDoesntClear() = runTest {
        server.put("decks", DeckRow.serializer(), deck("d1"))
        repository.find()

        repository.restore(rebuildMap = {})

        assertThat(target.replaced).containsExactly(false)
    }

    @Test
    fun restoreMakesThisPhoneTheOwner() = runTest {
        server.put("decks", DeckRow.serializer(), deck("d1"))
        repository.find()

        repository.restore(rebuildMap = {})

        assertThat(owner.userId).isEqualTo("u1")
    }

    @Test
    fun replaceWaitsForTheAlarmsBeforeClaimingTheAccount() = runTest {
        server.put("decks", DeckRow.serializer(), deck("d1"))
        repository.find()

        repository.restore(rebuildMap = {}, replace = true)

        // The phone's alarms aren't swapped yet: if the app stops here, the question comes back.
        assertThat(owner.userId).isNull()
        assertThat(marks.marks["u1"]).isNull()

        repository.adopt()

        assertThat(owner.userId).isEqualTo("u1")
        assertThat(marks.marks["u1"]).isEqualTo(now.toEpochMilliseconds())
    }

    @Test
    fun adoptSendingAllLeavesNoMark() = runTest {
        server.put("decks", DeckRow.serializer(), deck("d1"))
        repository.find()
        repository.restore(rebuildMap = {}, replace = true)

        // The phone kept alarms older than the restore: the first backup sends everything.
        repository.adopt(sendAll = true)

        assertThat(owner.userId).isEqualTo("u1")
        assertThat(marks.marks["u1"]).isNull()
    }

    @Test
    fun adoptWithoutAReplaceDoesNothing() = runTest {
        repository.adopt()

        assertThat(owner.userId).isNull()
        assertThat(marks.marks["u1"]).isNull()
    }

    @Test
    fun forgetMakesThisPhoneTheOwner() = runTest {
        repository.forget()

        assertThat(owner.userId).isEqualTo("u1")
    }

    @Test
    fun failedRestoreLeavesTheOwnerAlone() = runTest {
        server.put("decks", DeckRow.serializer(), deck("d1"))
        repository.find()
        target.fail = true

        val result = repository.restore(rebuildMap = {}, replace = true)

        assertThat(result).isEqualTo(Result.Error(BackupError.UNKNOWN))
        assertThat(owner.userId).isNull()
        assertThat(marks.marks["u1"]).isNull()
    }

    @Test
    fun failedForgetLeavesTheOwnerAlone() = runTest {
        server.readiness = ServerReady.NO_INTERNET

        assertThat(repository.forget()).isEqualTo(Result.Error(BackupError.NO_INTERNET))
        assertThat(owner.userId).isNull()
    }

    @Test
    fun thisPhoneCountsTheLocalRowsWithoutTheTestAlarm() = runTest {
        phone.changes = BackupChanges(
            decks = listOf(deck("d1"), deck("d2")),
            notes = List(5) { note("n$it") },
            states = emptyList(),
            log = emptyList(),
            sessions = listOf(morning("w1", daysAgo = 1)),
            alarms = listOf(alarm("a1"), alarm(TEST_ALARM_ID)),
        )

        assertThat(repository.thisPhone()).isEqualTo(Result.Success(BackupSummary(decks = 2, cards = 5, alarms = 1, sunrises = 1, streak = 1)))
    }

    @Test
    fun anEmptyAccountHasNoBackup() = runTest {
        assertThat(repository.find()).isEqualTo(Result.Success(null))
    }

    @Test
    fun theSummarySaysWhatThereIs() = runTest {
        server.put("decks", DeckRow.serializer(), deck("d1"), deck("d2"), deck("gone", deletedAt = 5))
        server.put("notes", NoteRow.serializer(), note("n1"), note("n2"), note("n3"))
        server.put("alarms", AlarmRow.serializer(), alarm("a1"), alarm("a2"))
        // Up on the three days before today: a three-day streak.
        server.put("wake_sessions", WakeSessionRow.serializer(), morning("w1", daysAgo = 1), morning("w2", daysAgo = 2), morning("w3", daysAgo = 3))

        assertThat(repository.find()).isEqualTo(Result.Success(BackupSummary(decks = 2, cards = 3, alarms = 2, sunrises = 3, streak = 3)))
    }

    @Test
    fun bigTablesComePageByPage() = runTest {
        server.put("notes", NoteRow.serializer(), *Array(2_345) { note("n$it") })

        val found = repository.find()

        assertThat((found as Result.Success).data?.cards).isEqualTo(2_345)
        // Until an empty page: a project that answers fewer than 1,000 rows a request still gets them all.
        assertThat(server.pages("notes")).containsExactly(0L to 999L, 1_000L to 1_999L, 2_000L to 2_999L, 2_345L to 3_344L)
    }

    @Test
    fun restoreWritesEverythingAndGivesTheAlarmsBack() = runTest {
        server.put("decks", DeckRow.serializer(), deck("d1"))
        server.put("notes", NoteRow.serializer(), note("n1"), note("n2"))
        server.put("review_states", ReviewStateRow.serializer(), ReviewStateRow("n1", "FORWARD", 2, "NONE", 20_000, 3, 0, 1, null))
        server.put("review_log", ReviewLogRow.serializer(), ReviewLogRow("l1", "n1", "FORWARD", "PICK_MEANING", "GOOD", "MORNING", 7, null, 7, null))
        server.put("wake_sessions", WakeSessionRow.serializer(), morning("w1", daysAgo = 1))
        server.put("alarms", AlarmRow.serializer(), alarm("a1"), alarm("gone", deletedAt = 5))
        server.put("app_settings", AppSettingsRow.serializer(), AppSettingsRow(showWeather = true, showCalendar = false, updatedAt = 1))
        repository.find()

        val alarms = (repository.restore(rebuildMap = {}) as Result.Success).data

        assertThat(target.written).containsExactly(listOf(1, 2, 1, 1, 1))
        assertThat(alarms.map { it.id }).containsExactly("a1")
        assertThat(settings.weather).isEqualTo(true)
        assertThat(settings.calendar).isEqualTo(false)
        // This phone's first backup sends only what changes from now.
        assertThat(marks.marks["u1"]).isEqualTo(now.toEpochMilliseconds())
    }

    @Test
    fun aMapDeckIsRebuiltThenGetsItsOwnSettingsBack() = runTest {
        server.put("decks", DeckRow.serializer(), deck("d1"), deck("geo-europe", kind = "GEOGRAPHY", packId = "geo-europe"))
        repository.find()
        val rebuilt = mutableListOf<String>()

        repository.restore(rebuildMap = { rebuilt += it })

        assertThat(rebuilt).containsExactly("geo-europe")
        assertThat(target.putBack.map { it.id }).containsExactly("geo-europe")
    }

    @Test
    fun aMapThatCantBeRebuiltDoesntStopTheRest() = runTest {
        server.put("decks", DeckRow.serializer(), deck("geo-europe", kind = "GEOGRAPHY", packId = "geo-europe"))
        server.put("alarms", AlarmRow.serializer(), alarm("a1"))
        repository.find()

        val result = repository.restore(rebuildMap = { throw IllegalStateException("no map file") })

        assertThat((result as Result.Success).data.map { it.id }).containsExactly("a1")
    }

    @Test
    fun aPageThatFailsWritesNothing() = runTest {
        server.put("decks", DeckRow.serializer(), deck("d1"))
        server.failOn = "notes"

        assertThat(repository.find()).isEqualTo(Result.Error(BackupError.UNKNOWN))
        assertThat(repository.restore(rebuildMap = {})).isEqualTo(Result.Error(BackupError.UNKNOWN))
        assertThat(target.written).isEmpty()
        assertThat(marks.marks["u1"]).isNull()
    }

    @Test
    fun aServerThatAnswersFewerRowsStillGivesThemAll() = runTest {
        server.put("notes", NoteRow.serializer(), *Array(250) { note("n$it") })
        server.cap = 100

        val found = repository.find()

        assertThat((found as Result.Success).data?.cards).isEqualTo(250)
    }

    @Test
    fun noInternetIsSaidSo() = runTest {
        server.readiness = ServerReady.NO_INTERNET
        assertThat(repository.find()).isEqualTo(Result.Error(BackupError.NO_INTERNET))
        assertThat(server.selected).isEmpty()
    }

    @Test
    fun startFreshDeletesEveryTableOfThatPerson() = runTest {
        assertThat(repository.forget()).isEqualTo(Result.Success(Unit))
        assertThat(server.deletedAll).containsExactly(
            "decks" to "u1", "notes" to "u1", "review_states" to "u1", "review_log" to "u1",
            "wake_sessions" to "u1", "alarms" to "u1", "app_settings" to "u1",
        )
    }

    @Test
    fun signedOutThereIsNothingToFind() = runTest {
        account.state.value = AccountState.SignedOut
        assertThat(repository.find()).isEqualTo(Result.Error(BackupError.NOT_SIGNED_IN))
    }

    private fun deck(id: String, kind: String = "STUDY", packId: String? = null, deletedAt: Long? = null) =
        DeckRow(id, "Deck", kind, null, null, false, 5, "", null, packId, 1, 2, deletedAt)

    private fun note(id: String) =
        NoteRow(id, "d1", "WORD", "a", "b", "[]", null, null, null, null, "[]", "PICK_MEANING", null, "[]", 1, 2, null)

    private fun alarm(id: String, deletedAt: Long? = null) = AlarmRow(id, 420, 31, true, "", null, "NORMAL", false, 1, 2, deletedAt)

    private fun morning(id: String, daysAgo: Int): WakeSessionRow {
        val day = today.toEpochDays() - daysAgo
        return WakeSessionRow(id, "a1", day, 1, "UP", 2, 1, 0, 2, null)
    }
}

private class RestoreTestServer : BackupServer {
    var readiness = ServerReady.YES
    var failOn: String? = null

    /** The most rows the pretend server answers a request (Supabase's "max rows"). */
    var cap = Int.MAX_VALUE
    private val tables = mutableMapOf<String, List<JsonObject>>()

    /** Table, from, to: every page asked for. */
    val selected = mutableListOf<Triple<String, Long, Long>>()
    val deletedAll = mutableListOf<Pair<String, String>>()

    fun <T> put(table: String, serializer: KSerializer<T>, vararg rows: T) {
        tables[table] = rows.map { row ->
            // As the server sends them: with user_id, which the row classes don't have.
            JsonObject(Json.encodeToJsonElement(serializer, row).jsonObject + ("user_id" to JsonPrimitive("u1")))
        }
    }

    fun pages(table: String) = selected.filter { it.first == table }.map { it.second to it.third }

    override suspend fun ready(): ServerReady = readiness

    override suspend fun upsert(table: String, conflict: String, rows: JsonArray) = Unit

    override suspend fun delete(table: String, ids: List<String>) = Unit

    override suspend fun select(table: String, orderBy: List<String>, from: Long, to: Long): JsonArray {
        if (table == failOn) throw IllegalStateException("the server said no")
        selected += Triple(table, from, to)
        val rows = tables[table].orEmpty()
        return JsonArray(rows.drop(from.toInt()).take(minOf((to - from + 1).toInt(), cap)))
    }

    override suspend fun deleteAll(table: String, userId: String) {
        deletedAll += table to userId
    }
}

private class RestoreTestTarget : RestoreTarget {
    /** How many decks, cards, progress rows, answers and mornings each write had. */
    val written = mutableListOf<List<Int>>()
    val putBack = mutableListOf<DeckEntity>()

    /** Whether each write was asked to clear the phone first. */
    val replaced = mutableListOf<Boolean>()
    var fail = false

    override suspend fun write(
        decks: List<DeckEntity>,
        notes: List<NoteEntity>,
        states: List<ReviewStateEntity>,
        log: List<ReviewLogEntity>,
        sessions: List<WakeSessionEntity>,
        replace: Boolean,
    ) {
        if (fail) throw IllegalStateException("the database said no")
        replaced += replace
        written += listOf(decks.size, notes.size, states.size, log.size, sessions.size)
    }

    override suspend fun putBackDecks(decks: List<DeckEntity>) {
        putBack += decks
    }
}

private class RestoreTestOwner : BackupOwner {
    var userId: String? = null
    override suspend fun get(): String? = userId
    override suspend fun set(userId: String) {
        this.userId = userId
    }
}

private class RestoreTestSource : BackupSource {
    var changes = BackupChanges(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
    override suspend fun changedSince(since: Long): BackupChanges = changes
}

private class RestoreTestMarks : BackupMarks {
    val marks = mutableMapOf<String, Long>()
    override suspend fun get(userId: String): Long? = marks[userId]
    override suspend fun set(userId: String, mark: Long) {
        marks[userId] = mark
    }
    override suspend fun clear(userId: String) {
        marks.remove(userId)
    }
}

private class RestoreTestSettings : AppSettingsRepository {
    var weather: Boolean? = null
    var calendar: Boolean? = null
    override fun observeOnboardingDone(): Flow<Boolean> = flowOf(false)
    override suspend fun setOnboardingDone(): EmptyResult<DataError.Local> = Result.Success(Unit)
    override fun observeMorningInfo(): Flow<MorningInfoSettings> = flowOf(MorningInfoSettings())
    override suspend fun setShowWeather(on: Boolean): EmptyResult<DataError.Local> {
        weather = on
        return Result.Success(Unit)
    }
    override suspend fun setShowCalendar(on: Boolean): EmptyResult<DataError.Local> {
        calendar = on
        return Result.Success(Unit)
    }
}

private class RestoreTestAccount(initial: AccountState) : AccountRepository {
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
