package dev.victorc.sunup.core.sync.backup

import dev.victorc.sunup.core.domain.EmptyResult
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.account.AccountError
import dev.victorc.sunup.core.domain.account.AccountRepository
import dev.victorc.sunup.core.domain.account.AccountState
import dev.victorc.sunup.core.domain.backup.BackupError
import dev.victorc.sunup.core.domain.backup.BackupMarks
import dev.victorc.sunup.core.domain.backup.BackupOwner
import dev.victorc.sunup.core.domain.backup.BackupPause
import dev.victorc.sunup.core.domain.backup.BackupRepository
import dev.victorc.sunup.core.domain.backup.BackupState
import dev.victorc.sunup.core.domain.backup.backupWindow
import dev.victorc.sunup.core.domain.morning.MorningInfoSettings
import dev.victorc.sunup.core.domain.settings.AppSettingsRepository
import dev.victorc.sunup.core.sync.account.toAccountError
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray

/**
 * The backup: sends the rows changed since the last successful run, table by table, in
 * batches, then remembers where it got to (the mark, see `backupWindow`).
 *
 * A run that stops anywhere leaves the mark alone, so the next one sends the same rows again;
 * sending a row twice is harmless (it replaces itself). One run at a time.
 *
 * It talks to Supabase through [BackupServer] and reads the phone through [BackupSource], so
 * these rules are tested with pretend ones (BackupRunTest).
 */
internal class SupabaseBackupRepository(
    private val server: BackupServer,
    private val source: BackupSource,
    private val scope: CoroutineScope,
    private val account: AccountRepository,
    private val marks: BackupMarks,
    private val pause: BackupPause,
    private val clock: Clock,
    private val settings: AppSettingsRepository,
    private val owner: BackupOwner,
) : BackupRepository {

    private val _state = MutableStateFlow<BackupState>(BackupState.Off)
    override val state: StateFlow<BackupState> = _state.asStateFlow()

    private val oneAtATime = Mutex()

    /** The switches last sent, and for whom: they have no "changed at", so they are compared. */
    private var sentSettings: Pair<String, MorningInfoSettings>? = null

    /**
     * Who is waiting to choose between their backup and this phone's, found by a run of this
     * launch. While they are, You keeps saying "Backup is paused", even when a later check
     * can't finish (no internet, or the app left in the background).
     */
    private var choiceFor: String? = null

    init {
        scope.launch {
            var signedIn: String? = null
            account.state
                .map { signedInUserId(it) }
                .distinctUntilChanged()
                // collectLatest: signing out stops a run that this started.
                .collectLatest { userId ->
                    val before = signedIn
                    signedIn = userId
                    if (userId == null) {
                        choiceFor = null
                        _state.value = BackupState.Off
                        // Signed out: that person's next sign-in on this phone sends everything again.
                        if (before != null) marks.clear(before)
                    } else {
                        _state.value = idle(userId, marks.get(userId))
                        // Signed in, or the app started signed in: bring the account up to date.
                        if (!pause.isOn()) run(userId)
                    }
                }
        }
    }

    override fun request() {
        if (pause.isOn()) return
        val userId = signedInUserId(account.state.value) ?: return
        scope.launch { run(userId) }
    }

    override suspend fun backUpNow(): EmptyResult<BackupError> {
        val userId = signedInUserId(account.state.value) ?: return Result.Error(BackupError.NOT_SIGNED_IN)
        // In the backup's own scope: closing the screen that asked must not stop it half-way.
        return scope.async { run(userId) }.await()
    }

    private suspend fun run(userId: String): EmptyResult<BackupError> = oneAtATime.withLock {
        val mark = marks.get(userId)
        try {
            if (pause.isOn()) throw Later()
            // Not before the first run is finished: on a new phone, sign-in comes before restore,
            // and backing up then would send this phone's defaults over the backup to restore.
            if (!settings.observeOnboardingDone().first()) throw Later()
            // One phone per person: never into a backup that came from another phone.
            if (!isThisPhonesBackup(userId, mark)) throw ChoiceNeeded()
            val window = backupWindow(mark, clock.now().toEpochMilliseconds())
            val changes = source.changedSince(window.from)
            val switches = settings.observeMorningInfo().first()
            val switchesChanged = sentSettings != userId to switches

            // With nothing to send there is no request at all, and no "Backing up…" on You.
            if (changes.size > 0 || switchesChanged) {
                show(userId, BackupState.Running(changes.size))
                // A deleted deck, card or alarm is removed from the account, not kept marked as
                // deleted: one phone per person, so nothing needs to remember it. (The server
                // takes a removed card's progress with it.)
                sendOrRemove(userId, "decks", DeckRow.serializer(), changes.decks, { it.id }, { it.deletedAt })
                sendOrRemove(userId, "notes", NoteRow.serializer(), changes.notes, { it.id }, { it.deletedAt })
                send(userId, "review_states", "user_id,note_id,direction", ReviewStateRow.serializer(), changes.states)
                send(userId, "review_log", "user_id,id", ReviewLogRow.serializer(), changes.log)
                send(userId, "wake_sessions", "user_id,id", WakeSessionRow.serializer(), changes.sessions)
                sendOrRemove(userId, "alarms", AlarmRow.serializer(), changes.alarms, { it.id }, { it.deletedAt })
                if (switchesChanged) {
                    val row = AppSettingsRow(showWeather = switches.weather, showCalendar = switches.calendar, updatedAt = window.until)
                    send(userId, "app_settings", "user_id", AppSettingsRow.serializer(), listOf(row))
                    sentSettings = userId to switches
                }
            }

            // Only now, with everything on the server, does the mark move.
            marks.set(userId, window.until)
            show(userId, BackupState.On(window.until))
            Result.Success(Unit)
        } catch (e: CancellationException) {
            // Stopped from outside: don't leave "Backing up…" behind.
            show(userId, idle(userId, mark))
            throw e
        } catch (e: Later) {
            // Not a problem to show: the next run sends it.
            show(userId, idle(userId, mark))
            Result.Error(BackupError.UNKNOWN)
        } catch (e: ChoiceNeeded) {
            // Nothing sent and the mark untouched: "Use my backup" or "Keep this phone's" decides.
            choiceFor = userId
            show(userId, BackupState.ChoicePending)
            Result.Error(BackupError.UNKNOWN)
        } catch (e: Exception) {
            val reason = e.toBackupError()
            // Still waiting for the choice: that's what You keeps saying (the choice screen says why it can't go on).
            show(userId, if (choiceFor == userId) BackupState.ChoicePending else BackupState.Waiting(mark, reason))
            Result.Error(reason)
        }
    }

    /** Rows still there are sent; rows deleted on the phone are removed from the account. */
    private suspend fun <T> sendOrRemove(
        userId: String,
        table: String,
        serializer: KSerializer<T>,
        rows: List<T>,
        id: (T) -> String,
        deletedAt: (T) -> Long?,
    ) {
        val (deleted, kept) = rows.partition { deletedAt(it) != null }
        send(userId, table, "user_id,id", serializer, kept)
        for (batch in deleted.map(id).batches()) {
            ready(userId)
            server.delete(table, batch)
        }
    }

    private suspend fun <T> send(userId: String, table: String, conflict: String, serializer: KSerializer<T>, rows: List<T>) {
        for (batch in rows.batches()) {
            ready(userId)
            server.upsert(table, conflict, json.encodeToJsonElement(ListSerializer(serializer), batch).jsonArray)
        }
    }

    /**
     * Whether this phone's rows may go into [userId]'s account. Yes when it already backs up
     * there; when it has a mark for it (signed in before this check existed, or restored here);
     * and when the account holds no backup at all (a new account), which then becomes this
     * phone's. No when the account has a backup from another phone.
     */
    private suspend fun isThisPhonesBackup(userId: String, mark: Long?): Boolean {
        if (owner.get() == userId || mark != null || !hasRowsOnServer(userId)) {
            owner.set(userId)
            choiceFor = null
            return true
        }
        return false
    }

    /** What You shows between runs: "Backup is on", or "Backup is paused" while the choice waits. */
    private fun idle(userId: String, mark: Long?): BackupState =
        if (choiceFor == userId) BackupState.ChoicePending else BackupState.On(mark)

    /** One row asked for per table, stopping at the first that has any. ("You're up!" switches alone don't count.) */
    private suspend fun hasRowsOnServer(userId: String): Boolean = BACKUP_TABLES.any { (table, orderBy) ->
        ready(userId)
        server.select(table, orderBy, 0, 0).isNotEmpty()
    }

    /** Checked before every request: a run can take a while, and things change meanwhile. */
    private suspend fun ready(userId: String) {
        // Signed out (or someone else signed in) half-way: the rest isn't theirs to receive.
        if (signedInUserId(account.state.value) != userId) throw Stopped(BackupError.NOT_SIGNED_IN)
        // An alarm started ringing: not now.
        if (pause.isOn()) throw Later()
        when (server.ready()) {
            ServerReady.YES -> Unit
            ServerReady.LATER -> throw Later()
            ServerReady.NO_INTERNET -> throw Stopped(BackupError.NO_INTERNET)
            ServerReady.SIGNED_OUT -> throw Stopped(BackupError.NOT_SIGNED_IN)
        }
    }

    /** Never shows a state for someone who has signed out meanwhile. */
    private fun show(userId: String, state: BackupState) {
        if (signedInUserId(account.state.value) == userId) _state.value = state
    }

    /** Backup is for a finished account: signed in, with a profile. */
    private fun signedInUserId(state: AccountState): String? = (state as? AccountState.SignedIn)?.profile?.userId

    private fun Throwable.toBackupError(): BackupError = when {
        this is Stopped -> this.error
        else -> when (toAccountError()) {
            AccountError.NO_INTERNET -> BackupError.NO_INTERNET
            AccountError.NOT_SIGNED_IN -> BackupError.NOT_SIGNED_IN
            else -> BackupError.UNKNOWN
        }
    }

    /** The run can't go on, for a reason worth showing. */
    private class Stopped(val error: BackupError) : Exception()

    /** The run can't go on right now (an alarm rings, the sign-in isn't ready): the next one will. */
    private class Later : Exception()

    /** The account's backup came from another phone: nothing goes up until the person chose. */
    private class ChoiceNeeded : Exception()

    private companion object {
        // As supabase-kt writes rows: a null is written as null. The row classes have no
        // default values, so no key is ever left out.
        val json = Json

        /** The tables that make a backup, each with its primary key to sort by. */
        val BACKUP_TABLES = listOf(
            "decks" to listOf("id"),
            "notes" to listOf("id"),
            "review_states" to listOf("note_id", "direction"),
            "review_log" to listOf("id"),
            "wake_sessions" to listOf("id"),
            "alarms" to listOf("id"),
        )
    }
}
