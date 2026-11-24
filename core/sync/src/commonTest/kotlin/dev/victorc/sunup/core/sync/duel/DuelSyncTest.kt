package dev.victorc.sunup.core.sync.duel

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNotNull
import dev.victorc.sunup.core.domain.DataError
import dev.victorc.sunup.core.domain.EmptyResult
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.account.AccountError
import dev.victorc.sunup.core.domain.account.AccountRepository
import dev.victorc.sunup.core.domain.account.AccountState
import dev.victorc.sunup.core.domain.account.AvatarColor
import dev.victorc.sunup.core.domain.account.Privacy
import dev.victorc.sunup.core.domain.account.Profile
import dev.victorc.sunup.core.domain.duel.AnswerOutcome
import dev.victorc.sunup.core.domain.duel.Duel
import dev.victorc.sunup.core.domain.duel.DuelCard
import dev.victorc.sunup.core.domain.duel.DuelPlay
import dev.victorc.sunup.core.domain.duel.DuelRepository
import dev.victorc.sunup.core.domain.duel.DuelStatus
import dev.victorc.sunup.core.domain.duel.LocalDuel
import dev.victorc.sunup.core.domain.duel.LocalDuelRepository
import dev.victorc.sunup.core.domain.duel.SentDuel
import dev.victorc.sunup.core.domain.friends.DeviceUnlocked
import dev.victorc.sunup.core.domain.friends.FriendsError
import dev.victorc.sunup.core.domain.friends.Person
import dev.victorc.sunup.core.domain.learning.CardContent
import dev.victorc.sunup.core.domain.wakeup.WakeAlarm
import dev.victorc.sunup.core.domain.wakeup.WakeAlarmRepository
import kotlin.test.Test
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
class DuelSyncTest {

    private val today = LocalDate(2026, 11, 25)
    private val tomorrow = LocalDate(2026, 11, 26)
    private val clock = object : Clock {
        override fun now(): Instant = Instant.parse("2026-11-25T21:00:00Z")
    }
    private val andrei = Person("u2", "Andrei", "andrei", AvatarColor.SKY)
    private val cards = List(3) { DuelCard(CardContent.QuickMath("$it + 1", listOf(1, 2, 3, 4), 0), "Duel") }
    private val server = DuelSyncTestServer()
    private val local = DuelSyncTestLocal()
    private val account = DuelSyncTestAccount(AccountState.SignedIn(Profile("u1", "Alex", "alex", AvatarColor.SUN, Privacy()), "a@b.co"))
    private var unlocked = true
    private var accountAsked = false
    private var alarmList = listOf(WakeAlarm("a1", LocalTime(7, 0), repeatDays = DayOfWeek.entries.toSet()))
    private val alarms = object : WakeAlarmRepository {
        override fun observeAll(): Flow<List<WakeAlarm>> = flowOf(alarmList)
        override suspend fun get(id: String): WakeAlarm? = null
        override suspend fun save(alarm: WakeAlarm): EmptyResult<DataError.Local> = Result.Success(Unit)
        override suspend fun delete(id: String): EmptyResult<DataError.Local> = Result.Success(Unit)
    }

    private fun TestScope.sync() = SupabaseDuelSync(
        server = lazy { server },
        account = lazy {
            accountAsked = true
            account
        },
        local = lazy { local },
        alarms = lazy { alarms },
        unlocked = DeviceUnlocked { unlocked },
        scope = backgroundScope,
        clock = clock,
        timeZone = { TimeZone.UTC },
    )

    private fun duel(id: String, status: DuelStatus, iChallenged: Boolean = false, day: LocalDate = tomorrow) = Duel(
        id = id, opponent = andrei, iChallenged = iChallenged, day = day, deckName = "Spanish", cards = cards,
        status = status, mine = null, theirs = null, ggFromThem = false, ggSent = false, alwaysAccept = false,
    )

    private fun localDuel(id: String, iChallenged: Boolean = false, startedAt: Instant? = null, play: DuelPlay? = null) =
        LocalDuel(id, tomorrow, "Spanish", "Andrei", iChallenged, cards, startedAt = startedAt, play = play)

    @Test
    fun anAcceptedDuelForTomorrowIsSaved() = runTest {
        server.list = listOf(duel("d1", DuelStatus.ACCEPTED), duel("d2", DuelStatus.WAITING))
        sync().whenOpened()
        advanceUntilIdle()
        // A challenge not answered yet isn't played.
        assertThat(local.rows.keys.toList()).containsExactly("d1")
        assertThat(local.rows.getValue("d1").opponentName).isEqualTo("Andrei")
        // The server learns the cards reached this phone.
        assertThat(server.received).containsExactly("d1")
    }

    @Test
    fun aDuelWithNoAlarmThatDayIsNotTaken() = runTest {
        alarmList = emptyList()
        server.list = listOf(duel("d1", DuelStatus.ACCEPTED))
        sync().whenOpened()
        advanceUntilIdle()
        assertThat(local.rows).isEqualTo(mutableMapOf())
        assertThat(server.received).isEmpty()
    }

    @Test
    fun aLocalDuelKeepsItsPlay() = runTest {
        local.rows["d1"] = localDuel("d1", startedAt = Instant.parse("2026-11-26T07:00:00Z"))
        server.list = listOf(duel("d1", DuelStatus.ACCEPTED))
        sync().whenOpened()
        advanceUntilIdle()
        assertThat(local.rows.getValue("d1").startedAt).isNotNull()
        assertThat(local.saves).isEqualTo(0)
    }

    @Test
    fun aPlayIsSentOnceAndMarked() = runTest {
        val play = DuelPlay(2, 41_000, null, listOf(true, false, true))
        local.rows["d1"] = localDuel("d1", play = play)
        val sync = sync()
        sync.afterMorning()
        advanceUntilIdle()
        sync.afterMorning()
        advanceUntilIdle()
        assertThat(server.plays).containsExactly("d1" to play)
        assertThat(local.rows.getValue("d1").playSent).isEqualTo(true)
    }

    @Test
    fun lockedPhoneDoesNothing() = runTest {
        unlocked = false
        server.list = listOf(duel("d1", DuelStatus.ACCEPTED))
        val sync = sync()
        sync.whenOpened()
        sync.afterMorning()
        advanceUntilIdle()
        assertThat(local.rows).isEqualTo(mutableMapOf())
        assertThat(accountAsked).isFalse()
    }

    @Test
    fun signedOutDoesNothing() = runTest {
        account.state.value = AccountState.SignedOut
        server.list = listOf(duel("d1", DuelStatus.ACCEPTED))
        sync().whenOpened()
        advanceUntilIdle()
        assertThat(server.asked).isEqualTo(0)
        assertThat(local.rows).isEqualTo(mutableMapOf())
    }

    @Test
    fun aWithdrawnChallengeIsRemoved() = runTest {
        // Mine, cancelled (gone from the list); theirs, declined after I had it.
        local.rows["mine"] = localDuel("mine", iChallenged = true)
        local.rows["theirs"] = localDuel("theirs")
        local.rows["played"] = localDuel("played", startedAt = Instant.parse("2026-11-25T07:00:00Z"))
        server.list = listOf(duel("theirs", DuelStatus.DECLINED))
        sync().whenOpened()
        advanceUntilIdle()
        assertThat(local.removed.sorted()).containsExactly("mine", "theirs")
    }

    @Test
    fun aFailureNeverThrows() = runTest {
        server.failing = true
        local.rows["d1"] = localDuel("d1", play = DuelPlay(1, 1_000, null, listOf(true, false, false)))
        val sync = sync()
        sync.whenOpened()
        sync.afterMorning()
        advanceUntilIdle()
        assertThat(local.rows.getValue("d1").playSent).isFalse()
        assertThat(local.removed).isEmpty()
    }
}

private class DuelSyncTestServer : DuelRepository {
    var list: List<Duel> = emptyList()
    var failing = false
    var asked = 0
    val plays = mutableListOf<Pair<String, DuelPlay>>()
    val received = mutableListOf<String>()

    private fun <T> answer(value: T): Result<T, FriendsError> =
        if (failing) throw IllegalStateException("no network") else Result.Success(value)

    override suspend fun send(friendId: String, day: LocalDate, deckName: String, cards: List<DuelCard>): Result<SentDuel, FriendsError> =
        Result.Error(FriendsError.UNKNOWN)

    override suspend fun duels(fromDay: LocalDate): Result<List<Duel>, FriendsError> {
        asked++
        return answer(list.filter { it.day >= fromDay })
    }

    override suspend fun answer(duelId: String, accept: Boolean): Result<AnswerOutcome, FriendsError> = answer(AnswerOutcome.GONE)
    override suspend fun cancel(duelId: String): EmptyResult<FriendsError> = answer(Unit)
    override suspend fun setAlwaysAccept(userId: String, on: Boolean): EmptyResult<FriendsError> = answer(Unit)

    override suspend fun recordPlay(duelId: String, play: DuelPlay): EmptyResult<FriendsError> {
        val result = answer(Unit)
        plays += duelId to play
        return result
    }

    override suspend fun sendGg(duelId: String): EmptyResult<FriendsError> = answer(Unit)
    override suspend fun report(duelId: String): EmptyResult<FriendsError> = answer(Unit)

    override suspend fun markReceived(duelId: String): EmptyResult<FriendsError> {
        val result = answer(Unit)
        received += duelId
        return result
    }
}

private class DuelSyncTestLocal : LocalDuelRepository {
    val rows = mutableMapOf<String, LocalDuel>()
    val removed = mutableListOf<String>()
    var saves = 0

    override suspend fun save(duel: LocalDuel): EmptyResult<DataError.Local> {
        saves++
        rows[duel.id] = duel
        return Result.Success(Unit)
    }

    override suspend fun waitingOn(day: LocalDate): LocalDuel? = rows.values.firstOrNull { it.day == day && it.startedAt == null }

    override suspend fun markStarted(id: String, at: Instant): EmptyResult<DataError.Local> = edit(id) { it.copy(startedAt = at) }
    override suspend fun savePlay(id: String, play: DuelPlay): EmptyResult<DataError.Local> = edit(id) { it.copy(play = play) }
    override suspend fun unsentPlays(): List<LocalDuel> = rows.values.filter { it.play != null && !it.playSent }
    override suspend fun markPlaySent(id: String): EmptyResult<DataError.Local> = edit(id) { it.copy(playSent = true) }
    override suspend fun all(): List<LocalDuel> = rows.values.toList()

    override suspend fun remove(id: String): EmptyResult<DataError.Local> {
        removed += id
        rows.remove(id)
        return Result.Success(Unit)
    }

    private fun edit(id: String, change: (LocalDuel) -> LocalDuel): EmptyResult<DataError.Local> {
        rows[id]?.let { rows[id] = change(it) }
        return Result.Success(Unit)
    }
}

private class DuelSyncTestAccount(initial: AccountState) : AccountRepository {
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
