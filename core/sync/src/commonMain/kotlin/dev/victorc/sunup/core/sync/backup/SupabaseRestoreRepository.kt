package dev.victorc.sunup.core.sync.backup

import dev.victorc.sunup.core.database.mapper.toDomain
import dev.victorc.sunup.core.domain.EmptyResult
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.account.AccountError
import dev.victorc.sunup.core.domain.account.AccountRepository
import dev.victorc.sunup.core.domain.account.AccountState
import dev.victorc.sunup.core.domain.backup.BackupError
import dev.victorc.sunup.core.domain.backup.BackupMarks
import dev.victorc.sunup.core.domain.backup.BackupOwner
import dev.victorc.sunup.core.domain.backup.BackupSummary
import dev.victorc.sunup.core.domain.backup.RestoreRepository
import dev.victorc.sunup.core.domain.learning.DeckKind
import dev.victorc.sunup.core.domain.settings.AppSettingsRepository
import dev.victorc.sunup.core.domain.wakeup.Streaks
import dev.victorc.sunup.core.domain.wakeup.TEST_ALARM_ID
import dev.victorc.sunup.core.domain.wakeup.WakeAlarm
import dev.victorc.sunup.core.domain.wakeup.WakeOutcome
import dev.victorc.sunup.core.sync.account.toAccountError
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** Everything a person's backup holds, as downloaded. */
internal data class DownloadedBackup(
    val decks: List<DeckRow>,
    val notes: List<NoteRow>,
    val states: List<ReviewStateRow>,
    val log: List<ReviewLogRow>,
    val sessions: List<WakeSessionRow>,
    val alarms: List<AlarmRow>,
    val settings: AppSettingsRow?,
) {
    val isEmpty: Boolean
        get() = decks.isEmpty() && notes.isEmpty() && states.isEmpty() && log.isEmpty() && sessions.isEmpty() && alarms.isEmpty()
}

/** What "Found your backup" says about it. Rows marked deleted (from before they were removed) don't count. */
internal fun summaryOf(backup: DownloadedBackup, today: LocalDate): BackupSummary {
    val sessions = backup.sessions.filter { it.deletedAt == null }.map { it.toEntity().toDomain() }
    return BackupSummary(
        decks = backup.decks.count { it.deletedAt == null },
        cards = backup.notes.count { it.deletedAt == null },
        alarms = backup.alarms.count { it.deletedAt == null },
        sunrises = sessions.filter { it.outcome == WakeOutcome.UP }.map { it.date }.distinct().size,
        streak = Streaks.current(sessions, today),
    )
}

/**
 * Restore from Supabase: [find] downloads everything once (page by page) and keeps it;
 * [restore] writes it into the phone. Talks to Supabase through [BackupServer] and writes
 * through [RestoreTarget], so its rules are tested with pretend ones (RestoreRunTest).
 */
internal class SupabaseRestoreRepository(
    private val server: BackupServer,
    private val target: RestoreTarget,
    private val account: AccountRepository,
    private val marks: BackupMarks,
    private val settings: AppSettingsRepository,
    private val clock: Clock,
    private val source: BackupSource,
    private val owner: BackupOwner,
    private val timeZone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) : RestoreRepository {

    /** The last [find]'s download, and whose it is. */
    private var found: Pair<String, DownloadedBackup>? = null

    /** "Use my backup" written for this person, at this time, waiting for [adopt]. */
    private var replaced: Pair<String, Long>? = null

    override suspend fun find(): Result<BackupSummary?, BackupError> {
        val userId = signedInUserId() ?: return Result.Error(BackupError.NOT_SIGNED_IN)
        return attempt {
            ready()
            val backup = download()
            found = userId to backup
            if (backup.isEmpty) null else summaryOf(backup, clock.now().toLocalDateTime(timeZone()).date)
        }
    }

    override suspend fun thisPhone(): Result<BackupSummary, BackupError> = attempt {
        val phone = source.changedSince(0L)
        val asBackup = DownloadedBackup(
            decks = phone.decks,
            notes = phone.notes,
            states = phone.states,
            log = phone.log,
            sessions = phone.sessions,
            alarms = phone.alarms.filter { it.id != TEST_ALARM_ID },
            settings = null,
        )
        summaryOf(asBackup, clock.now().toLocalDateTime(timeZone()).date)
    }

    override suspend fun restore(
        rebuildMap: suspend (packId: String) -> Unit,
        replace: Boolean,
    ): Result<List<WakeAlarm>, BackupError> {
        val userId = signedInUserId() ?: return Result.Error(BackupError.NOT_SIGNED_IN)
        val backup = found?.takeIf { it.first == userId }?.second ?: return Result.Error(BackupError.UNKNOWN)
        return attempt {
            val decks = backup.decks.filter { it.deletedAt == null }.map { it.toEntity() }
            target.write(
                decks = decks,
                notes = backup.notes.filter { it.deletedAt == null }.map { it.toEntity() },
                states = backup.states.filter { it.deletedAt == null }.map { it.toEntity() },
                log = backup.log.filter { it.deletedAt == null }.map { it.toEntity() },
                sessions = backup.sessions.filter { it.deletedAt == null }.map { it.toEntity() },
                replace = replace,
            )

            // Map decks: the countries come with the app. Rebuilding one keeps the progress just
            // written (it only adds what's missing), then the deck gets its own settings back.
            val maps = decks.filter { it.kind == DeckKind.GEOGRAPHY.name && it.builtInPackId != null }
            for (map in maps) {
                try {
                    rebuildMap(map.builtInPackId!!)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // The map file couldn't be read: the deck and its progress are back, without
                    // its countries; adding the same map pack again in Decks fills them in.
                }
            }
            if (maps.isNotEmpty()) target.putBackDecks(maps)

            backup.settings?.let {
                settings.setShowWeather(it.showWeather)
                settings.setShowCalendar(it.showCalendar)
            }

            // Everything here is already in the account: this phone's first backup sends only what changes from now.
            val restoredAt = clock.now().toEpochMilliseconds()
            if (replace) {
                // Not this phone's backup yet: its old alarms are still to be swapped ([adopt]).
                replaced = userId to restoredAt
            } else {
                marks.set(userId, restoredAt)
                // The account now holds what this phone holds: it's this phone's backup from here on.
                owner.set(userId)
            }
            found = null
            backup.alarms.filter { it.deletedAt == null }.map { it.toEntity().toDomain() }
        }
    }

    override suspend fun adopt(sendAll: Boolean) {
        val (userId, restoredAt) = replaced ?: return
        replaced = null
        if (signedInUserId() != userId) return
        // No mark: the first backup sends everything, the phone's kept alarms included.
        if (!sendAll) marks.set(userId, restoredAt)
        owner.set(userId)
    }

    override suspend fun forget(): EmptyResult<BackupError> {
        val userId = signedInUserId() ?: return Result.Error(BackupError.NOT_SIGNED_IN)
        return attempt {
            ready()
            for (table in TABLES) server.deleteAll(table, userId)
            // Empty now: this phone's backup goes into it from here on.
            owner.set(userId)
            found = null
        }
    }

    private suspend fun download() = DownloadedBackup(
        decks = all("decks", listOf("id"), DeckRow.serializer()),
        notes = all("notes", listOf("id"), NoteRow.serializer()),
        states = all("review_states", listOf("note_id", "direction"), ReviewStateRow.serializer()),
        log = all("review_log", listOf("id"), ReviewLogRow.serializer()),
        sessions = all("wake_sessions", listOf("id"), WakeSessionRow.serializer()),
        alarms = all("alarms", listOf("id"), AlarmRow.serializer()),
        settings = all("app_settings", listOf("user_id"), AppSettingsRow.serializer()).firstOrNull(),
    )

    /**
     * Every row of [table], page by page, until a page comes back empty. (Not "until a short
     * page": a project set to answer fewer rows a request would then lose the rest.)
     */
    private suspend fun <T> all(table: String, orderBy: List<String>, serializer: KSerializer<T>): List<T> {
        val rows = mutableListOf<T>()
        var from = 0L
        while (true) {
            // Before every page: a long download can outlast a sign-in that needs renewing.
            ready()
            val page = server.select(table, orderBy, from, from + PAGE - 1)
            if (page.isEmpty()) return rows
            rows += json.decodeFromJsonElement(ListSerializer(serializer), page)
            from += page.size
        }
    }

    private suspend fun ready() {
        when (server.ready()) {
            ServerReady.YES -> Unit
            // In front of the person, a sign-in still not ready after the wait means no connection.
            ServerReady.LATER, ServerReady.NO_INTERNET -> throw Stopped(BackupError.NO_INTERNET)
            ServerReady.SIGNED_OUT -> throw Stopped(BackupError.NOT_SIGNED_IN)
        }
    }

    private fun signedInUserId(): String? = when (val state = account.state.value) {
        is AccountState.SignedIn -> state.profile.userId
        is AccountState.NeedsProfile -> state.userId
        else -> null
    }

    private suspend fun <T> attempt(block: suspend () -> T): Result<T, BackupError> = try {
        Result.Success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.Error(
            when {
                e is Stopped -> e.error
                else -> when (e.toAccountError()) {
                    AccountError.NO_INTERNET -> BackupError.NO_INTERNET
                    AccountError.NOT_SIGNED_IN -> BackupError.NOT_SIGNED_IN
                    else -> BackupError.UNKNOWN
                }
            },
        )
    }

    private class Stopped(val error: BackupError) : Exception()

    companion object {
        /** Supabase answers at most 1,000 rows a request. */
        const val PAGE = 1_000L

        val TABLES = listOf("decks", "notes", "review_states", "review_log", "wake_sessions", "alarms", "app_settings")

        // The rows also carry user_id, which the row classes don't have.
        private val json = Json { ignoreUnknownKeys = true }
    }
}
