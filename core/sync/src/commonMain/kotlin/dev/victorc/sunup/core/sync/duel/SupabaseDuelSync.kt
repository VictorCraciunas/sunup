package dev.victorc.sunup.core.sync.duel

import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.account.AccountRepository
import dev.victorc.sunup.core.domain.account.AccountState
import dev.victorc.sunup.core.domain.duel.DuelRepository
import dev.victorc.sunup.core.domain.duel.DuelStatus
import dev.victorc.sunup.core.domain.duel.DuelSync
import dev.victorc.sunup.core.domain.duel.LocalDuel
import dev.victorc.sunup.core.domain.duel.LocalDuelRepository
import dev.victorc.sunup.core.domain.friends.DeviceUnlocked
import dev.victorc.sunup.core.domain.wakeup.WakeAlarmRepository
import dev.victorc.sunup.core.domain.wakeup.firstAlarmOn
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

/**
 * Keeps the phone's duels and the server in step. Everything is resolved lazily, and only once
 * the phone has been unlocked (the morning screen can run before the first unlock after a
 * restart, when neither the account nor the database can be read). Never throws.
 */
internal class SupabaseDuelSync(
    private val server: Lazy<DuelRepository>,
    private val account: Lazy<AccountRepository>,
    private val local: Lazy<LocalDuelRepository>,
    private val alarms: Lazy<WakeAlarmRepository>,
    private val unlocked: DeviceUnlocked,
    private val scope: CoroutineScope,
    private val clock: Clock,
    private val timeZone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) : DuelSync {

    /** One run at a time, so a play is never sent twice. */
    private val running = Mutex()

    override fun afterMorning() = launch { sendPlays() }

    override fun whenOpened() = launch {
        sendPlays()
        fetch()
    }

    private fun launch(work: suspend () -> Unit) {
        if (!unlocked.isUnlocked()) return
        scope.launch {
            safely {
                running.withLock {
                    if (signedIn()) work()
                }
            }
        }
    }

    private suspend fun sendPlays() {
        for (duel in local.value.unsentPlays()) {
            val play = duel.play ?: continue
            if (server.value.recordPlay(duel.id, play) is Result.Success) local.value.markPlaySent(duel.id)
        }
    }

    /**
     * Accepted duels for today and tomorrow come to the phone (and my own challenges, which I
     * play anyway); a duel withdrawn before its first card was shown goes away.
     */
    private suspend fun fetch() {
        val now = clock.now().toLocalDateTime(timeZone())
        val today = now.date
        val tomorrow = today.plus(DatePeriod(days = 1))
        val alarmList = alarms.value.observeAll().first()
        val result = server.value.duels(today.minus(DatePeriod(days = 1)))
        if (result !is Result.Success) return
        val fromServer = result.data.associateBy { it.id }
        val here = local.value.all().associateBy { it.id }

        for (duel in result.data) {
            if (duel.day != today && duel.day != tomorrow) continue
            if (duel.mine != null) continue
            if (!duel.iChallenged && duel.status != DuelStatus.ACCEPTED) continue
            if (duel.id !in here) {
                // Accepted by itself, but no alarm rings that day: the cards wouldn't be played.
                if (!duel.iChallenged && firstAlarmOn(alarmList, duel.day, now) == null) continue
                val saved = local.value.save(
                    LocalDuel(duel.id, duel.day, duel.deckName, duel.opponent.name, duel.iChallenged, duel.cards),
                )
                if (saved !is Result.Success) continue
            }
            // The friend's cards are on this phone: from now on the duel counts.
            if (!duel.iChallenged && !duel.friendHasCards) server.value.markReceived(duel.id)
        }
        for (mine in here.values) {
            if (mine.startedAt != null || mine.day < today) continue
            val now = fromServer[mine.id]
            val withdrawn = now == null || (!now.iChallenged && now.status != DuelStatus.ACCEPTED)
            if (withdrawn) local.value.remove(mine.id)
        }
    }

    /** Signed in with a profile. Waits a moment for the account to load at app start. */
    private suspend fun signedIn(): Boolean {
        val state = withTimeoutOrNull(ACCOUNT_WAIT) {
            account.value.state.first { it !is AccountState.SignedOut }
        } ?: return false
        return state is AccountState.SignedIn
    }

    private suspend fun safely(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Best effort: the next app open tries again.
        }
    }

    private companion object {
        val ACCOUNT_WAIT = 5.seconds
    }
}
