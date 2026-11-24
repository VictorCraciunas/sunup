package dev.victorc.sunup.core.sync.friends

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isFalse
import dev.victorc.sunup.core.domain.DataError
import dev.victorc.sunup.core.domain.EmptyResult
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.account.AccountError
import dev.victorc.sunup.core.domain.account.AccountRepository
import dev.victorc.sunup.core.domain.account.AccountState
import dev.victorc.sunup.core.domain.account.AvatarColor
import dev.victorc.sunup.core.domain.account.Privacy
import dev.victorc.sunup.core.domain.account.Profile
import dev.victorc.sunup.core.domain.friends.DeviceUnlocked
import dev.victorc.sunup.core.domain.wakeup.WakeOutcome
import dev.victorc.sunup.core.domain.wakeup.WakeSession
import dev.victorc.sunup.core.domain.wakeup.WakeSessionRepository
import kotlin.test.Test
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
class SunriseSharingTest {

    private val today = LocalDate(2026, 11, 23)
    private val now = Instant.parse("2026-11-23T08:00:00Z")
    private val clock = object : Clock {
        override fun now(): Instant = this@SunriseSharingTest.now
    }
    private val sent = mutableListOf<Triple<LocalDate, Instant, Int>>()
    private var failing = false
    private val server = SunriseServer { day, upAt, streak ->
        if (failing) throw IllegalStateException("no network")
        sent += Triple(day, upAt, streak)
    }
    private val alex = Profile("u1", "Alex", "alex", AvatarColor.SUN, Privacy(shareSunrises = true))
    private val account = SharingTestAccount(AccountState.SignedIn(alex, "a@b.co"))
    private val sessions = SharingTestSessions()
    private var unlocked = true
    private var accountAsked = false

    private fun TestScope.sharing() = SupabaseSunriseSharing(
        server = lazy { server },
        account = lazy {
            accountAsked = true
            account
        },
        sessions = lazy { sessions },
        unlocked = DeviceUnlocked { unlocked },
        scope = backgroundScope,
        clock = clock,
        timeZone = { TimeZone.UTC },
    )

    @Test
    fun sharesWhenSignedInAndSharing() = runTest {
        sharing().shareMorning(today, Instant.parse("2026-11-23T06:41:00Z"), streak = 12)
        advanceUntilIdle()
        assertThat(sent).containsExactly(Triple(today, Instant.parse("2026-11-23T06:41:00Z"), 12))
    }

    @Test
    fun sharingOffSendsNothing() = runTest {
        account.state.value = AccountState.SignedIn(alex.copy(privacy = Privacy(shareSunrises = false)), "a@b.co")
        sharing().shareMorning(today, now, streak = 1)
        advanceUntilIdle()
        assertThat(sent).isEmpty()
    }

    @Test
    fun signedOutSendsNothing() = runTest {
        account.state.value = AccountState.SignedOut
        sharing().shareMorning(today, now, streak = 1)
        advanceUntilIdle()
        assertThat(sent).isEmpty()
    }

    @Test
    fun lockedPhoneSendsNothing() = runTest {
        // Before the first unlock the account's storage can't be read: don't even ask for it.
        unlocked = false
        val sharing = sharing()
        sharing.shareMorning(today, now, streak = 1)
        sharing.catchUp()
        advanceUntilIdle()
        assertThat(sent).isEmpty()
        assertThat(accountAsked).isFalse()
    }

    @Test
    fun catchUpSendsToday() = runTest {
        sessions.list = listOf(
            morning("w1", LocalDate(2026, 11, 21), upAt = "2026-11-21T06:50:00Z"),
            morning("w2", LocalDate(2026, 11, 22), upAt = "2026-11-22T06:55:00Z"),
            morning("w3", today, upAt = "2026-11-23T06:41:00Z"),
        )
        sharing().catchUp()
        advanceUntilIdle()
        assertThat(sent).containsExactly(Triple(today, Instant.parse("2026-11-23T06:41:00Z"), 3))
    }

    @Test
    fun aLaterAlarmKeepsTheMorningsTime() = runTest {
        // A nap alarm at 14:00 mustn't turn "Up at 06:30" into "Up at 14:00".
        sessions.list = listOf(morning("w1", today, upAt = "2026-11-23T06:30:00Z"))
        sharing().shareMorning(today, Instant.parse("2026-11-23T14:00:00Z"), streak = 1)
        advanceUntilIdle()
        assertThat(sent).containsExactly(Triple(today, Instant.parse("2026-11-23T06:30:00Z"), 1))
    }

    @Test
    fun catchUpSendsTheEarliestMorningOfToday() = runTest {
        sessions.list = listOf(
            morning("w1", today, upAt = "2026-11-23T14:00:00Z"),
            morning("w2", today, upAt = "2026-11-23T06:30:00Z"),
        )
        sharing().catchUp()
        advanceUntilIdle()
        assertThat(sent).containsExactly(Triple(today, Instant.parse("2026-11-23T06:30:00Z"), 1))
    }

    @Test
    fun catchUpWithNoMorningTodaySendsNothing() = runTest {
        sessions.list = listOf(morning("w1", LocalDate(2026, 11, 22), upAt = "2026-11-22T06:55:00Z"))
        sharing().catchUp()
        advanceUntilIdle()
        assertThat(sent).isEmpty()
    }

    @Test
    fun aFailedSendNeverThrows() = runTest {
        failing = true
        sharing().shareMorning(today, now, streak = 1)
        advanceUntilIdle()
        assertThat(sent).isEmpty()
    }

    private fun morning(id: String, day: LocalDate, upAt: String) = WakeSession(
        id = id,
        alarmId = "a1",
        date = day,
        rangAt = Instant.parse(upAt),
        outcome = WakeOutcome.UP,
        upAt = Instant.parse(upAt),
    )
}

private class SharingTestSessions : WakeSessionRepository {
    var list: List<WakeSession> = emptyList()
    override fun observeAll(): Flow<List<WakeSession>> = flowOf(list)
    override suspend fun save(session: WakeSession): EmptyResult<DataError.Local> = Result.Success(Unit)
}

private class SharingTestAccount(initial: AccountState) : AccountRepository {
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
