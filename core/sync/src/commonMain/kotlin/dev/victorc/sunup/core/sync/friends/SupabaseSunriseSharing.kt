package dev.victorc.sunup.core.sync.friends

import dev.victorc.sunup.core.domain.account.AccountRepository
import dev.victorc.sunup.core.domain.account.AccountState
import dev.victorc.sunup.core.domain.friends.DeviceUnlocked
import dev.victorc.sunup.core.domain.friends.SunriseSharing
import dev.victorc.sunup.core.domain.wakeup.Streaks
import dev.victorc.sunup.core.domain.wakeup.WakeOutcome
import dev.victorc.sunup.core.domain.wakeup.WakeSession
import dev.victorc.sunup.core.domain.wakeup.WakeSessionRepository
import dev.victorc.sunup.core.sync.backup.ServerReady
import dev.victorc.sunup.core.sync.backup.SupabaseBackupServer
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** Sends one wake-up note. Throws on failure. */
internal fun interface SunriseServer {
    suspend fun share(day: LocalDate, upAt: Instant, streak: Int)
}

internal class SupabaseSunriseServer(private val client: SupabaseClient) : SunriseServer {
    private val session = SupabaseBackupServer(client)

    override suspend fun share(day: LocalDate, upAt: Instant, streak: Int) {
        // Without the sign-in on the request it would be refused: try again at the next app open.
        if (session.ready() != ServerReady.YES) return
        client.from("sunrises").upsert(SunriseRow(day = day.toString(), upAt = upAt.toString(), streak = streak)) {
            onConflict = "user_id,day"
            // user_id isn't sent: the server fills in the signed-in person.
            defaultToNull = false
        }
    }
}

/**
 * The note friends see on the Friends tab. Everything is resolved lazily, and only once the
 * phone has been unlocked: the morning screen can run before the first unlock after a reboot,
 * when the account's storage can't be read. Nothing here ever throws.
 *
 * @param server null in a build without a Supabase project
 */
internal class SupabaseSunriseSharing(
    private val server: Lazy<SunriseServer?>,
    private val account: Lazy<AccountRepository>,
    private val sessions: Lazy<WakeSessionRepository>,
    private val unlocked: DeviceUnlocked,
    private val scope: CoroutineScope,
    private val clock: Clock,
    private val timeZone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) : SunriseSharing {

    override fun shareMorning(day: LocalDate, upAt: Instant, streak: Int) {
        if (!unlocked.isUnlocked()) return
        scope.launch {
            safely {
                if (!allowed()) return@safely
                // A later alarm the same day (a nap) keeps the morning's time.
                val earlier = upTimes(sessions.value.observeAll().first(), day).minOrNull()
                server.value?.share(day, minOf(upAt, earlier ?: upAt), streak)
            }
        }
    }

    override fun catchUp() {
        if (!unlocked.isUnlocked()) return
        scope.launch {
            safely {
                if (!allowed()) return@safely
                val today = clock.now().toLocalDateTime(timeZone()).date
                val all = sessions.value.observeAll().first()
                val up = upTimes(all, today).minOrNull() ?: return@safely
                server.value?.share(today, up, Streaks.current(all, today))
            }
        }
    }

    private fun upTimes(all: List<WakeSession>, day: LocalDate): List<Instant> =
        all.filter { it.date == day && it.outcome == WakeOutcome.UP }.mapNotNull { it.upAt }

    /** Signed in with a profile, and sharing sunrises. Waits a moment for the account to load at app start. */
    private suspend fun allowed(): Boolean {
        val state = withTimeoutOrNull(ACCOUNT_WAIT) {
            account.value.state.first { it !is AccountState.SignedOut }
        } ?: return false
        return state is AccountState.SignedIn && state.profile.privacy.shareSunrises
    }

    private suspend fun safely(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Best effort: the next app open sends it again.
        }
    }

    private companion object {
        val ACCOUNT_WAIT = 5.seconds
    }
}
