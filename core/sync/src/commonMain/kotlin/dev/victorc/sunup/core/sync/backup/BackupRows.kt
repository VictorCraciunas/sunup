package dev.victorc.sunup.core.sync.backup

import dev.victorc.sunup.core.database.dao.AlarmDao
import dev.victorc.sunup.core.database.dao.DeckDao
import dev.victorc.sunup.core.database.dao.NoteDao
import dev.victorc.sunup.core.database.dao.ReviewLogDao
import dev.victorc.sunup.core.database.dao.ReviewStateDao
import dev.victorc.sunup.core.database.dao.WakeSessionDao
import dev.victorc.sunup.core.database.entity.AlarmEntity
import dev.victorc.sunup.core.database.entity.DeckEntity
import dev.victorc.sunup.core.database.entity.NoteEntity
import dev.victorc.sunup.core.database.entity.ReviewLogEntity
import dev.victorc.sunup.core.database.entity.ReviewStateEntity
import dev.victorc.sunup.core.database.entity.WakeSessionEntity
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// One row class per backed-up table: the phone's (Room) row with the server's column names
// (supabase/migrations/20261122000002_backup.sql). No user_id: the server fills it in.
//
// No property has a default value, on purpose. supabase-kt leaves out properties that equal
// their default, and every row of one request must carry the same keys; without defaults a
// null is always written as null, so a value cleared on the phone is cleared on the server.

@Serializable
internal data class DeckRow(
    val id: String,
    val name: String,
    val kind: String,
    @SerialName("target_language") val targetLanguage: String?,
    @SerialName("native_language") val nativeLanguage: String?,
    @SerialName("both_directions") val bothDirections: Boolean,
    @SerialName("new_cards_per_day") val newCardsPerDay: Int,
    @SerialName("allowed_games") val allowedGames: String,
    @SerialName("exam_epoch_day") val examEpochDay: Long?,
    @SerialName("built_in_pack_id") val builtInPackId: String?,
    @SerialName("created_at") val createdAt: Long,
    @SerialName("updated_at") val updatedAt: Long,
    @SerialName("deleted_at") val deletedAt: Long?,
)

@Serializable
internal data class NoteRow(
    val id: String,
    @SerialName("deck_id") val deckId: String,
    val type: String,
    val front: String,
    val back: String,
    @SerialName("accepted_answers") val acceptedAnswers: String,
    val example: String?,
    @SerialName("example_translation") val exampleTranslation: String?,
    val hint: String?,
    val explanation: String?,
    @SerialName("wrong_answers") val wrongAnswers: String,
    val game: String,
    @SerialName("is_true") val isTrue: Boolean?,
    val pairs: String,
    @SerialName("created_at") val createdAt: Long,
    @SerialName("updated_at") val updatedAt: Long,
    @SerialName("deleted_at") val deletedAt: Long?,
)

@Serializable
internal data class ReviewStateRow(
    @SerialName("note_id") val noteId: String,
    val direction: String,
    val step: Int,
    val level: String,
    @SerialName("due_epoch_day") val dueEpochDay: Long?,
    val reviews: Int,
    val lapses: Int,
    @SerialName("updated_at") val updatedAt: Long,
    @SerialName("deleted_at") val deletedAt: Long?,
)

@Serializable
internal data class ReviewLogRow(
    val id: String,
    @SerialName("note_id") val noteId: String,
    val direction: String,
    val game: String,
    val grade: String,
    val context: String,
    @SerialName("reviewed_at") val reviewedAt: Long,
    @SerialName("duration_millis") val durationMillis: Long?,
    @SerialName("updated_at") val updatedAt: Long,
    @SerialName("deleted_at") val deletedAt: Long?,
)

@Serializable
internal data class WakeSessionRow(
    val id: String,
    @SerialName("alarm_id") val alarmId: String,
    @SerialName("epoch_day") val epochDay: Long,
    @SerialName("rang_at") val rangAt: Long,
    val outcome: String,
    @SerialName("up_at") val upAt: Long?,
    @SerialName("silencing_cards") val silencingCards: Int,
    @SerialName("bonus_cards") val bonusCards: Int,
    @SerialName("updated_at") val updatedAt: Long,
    @SerialName("deleted_at") val deletedAt: Long?,
)

@Serializable
internal data class AlarmRow(
    val id: String,
    @SerialName("minute_of_day") val minuteOfDay: Int,
    @SerialName("repeat_days") val repeatDays: Int,
    val enabled: Boolean,
    val label: String,
    @SerialName("deck_id") val deckId: String?,
    val mode: String,
    @SerialName("pre_alarm") val preAlarm: Boolean,
    @SerialName("created_at") val createdAt: Long,
    @SerialName("updated_at") val updatedAt: Long,
    @SerialName("deleted_at") val deletedAt: Long?,
)

/** The "You're up!" switches: one row per person. */
@Serializable
internal data class AppSettingsRow(
    @SerialName("show_weather") val showWeather: Boolean,
    @SerialName("show_calendar") val showCalendar: Boolean,
    @SerialName("updated_at") val updatedAt: Long,
)

internal fun DeckEntity.toRow() = DeckRow(
    id, name, kind, targetLanguage, nativeLanguage, bothDirections, newCardsPerDay, allowedGames,
    examEpochDay, builtInPackId, createdAt, updatedAt, deletedAt,
)

internal fun NoteEntity.toRow() = NoteRow(
    id, deckId, type, front, back, acceptedAnswers, example, exampleTranslation, hint, explanation,
    wrongAnswers, game, isTrue, pairs, createdAt, updatedAt, deletedAt,
)

internal fun ReviewStateEntity.toRow() = ReviewStateRow(noteId, direction, step, level, dueEpochDay, reviews, lapses, updatedAt, deletedAt)

internal fun ReviewLogEntity.toRow() = ReviewLogRow(id, noteId, direction, game, grade, context, reviewedAt, durationMillis, updatedAt, deletedAt)

internal fun WakeSessionEntity.toRow() = WakeSessionRow(id, alarmId, epochDay, rangAt, outcome, upAt, silencingCards, bonusCards, updatedAt, deletedAt)

internal fun AlarmEntity.toRow() = AlarmRow(id, minuteOfDay, repeatDays, enabled, label, deckId, mode, preAlarm, createdAt, updatedAt, deletedAt)

internal fun DeckRow.toEntity() = DeckEntity(
    id, name, kind, targetLanguage, nativeLanguage, bothDirections, newCardsPerDay, allowedGames,
    examEpochDay, builtInPackId, createdAt, updatedAt, deletedAt,
)

internal fun NoteRow.toEntity() = NoteEntity(
    id, deckId, type, front, back, acceptedAnswers, example, exampleTranslation, hint, explanation,
    wrongAnswers, game, isTrue, pairs, createdAt, updatedAt, deletedAt,
)

internal fun ReviewStateRow.toEntity() = ReviewStateEntity(noteId, direction, step, level, dueEpochDay, reviews, lapses, updatedAt, deletedAt)

internal fun ReviewLogRow.toEntity() = ReviewLogEntity(id, noteId, direction, game, grade, context, reviewedAt, durationMillis, updatedAt, deletedAt)

internal fun WakeSessionRow.toEntity() = WakeSessionEntity(id, alarmId, epochDay, rangAt, outcome, upAt, silencingCards, bonusCards, updatedAt, deletedAt)

internal fun AlarmRow.toEntity() = AlarmEntity(id, minuteOfDay, repeatDays, enabled, label, deckId, mode, preAlarm, createdAt, updatedAt, deletedAt)

/** How many rows go in one request: a first backup can hold thousands of answers. */
internal const val BACKUP_BATCH = 500

internal fun <T> List<T>.batches(): List<List<T>> = chunked(BACKUP_BATCH)

/** Everything that changed since a moment, ready to send. */
internal data class BackupChanges(
    val decks: List<DeckRow>,
    val notes: List<NoteRow>,
    val states: List<ReviewStateRow>,
    val log: List<ReviewLogRow>,
    val sessions: List<WakeSessionRow>,
    val alarms: List<AlarmRow>,
) {
    val size: Int get() = decks.size + notes.size + states.size + log.size + sessions.size + alarms.size
}

/** Where a run reads what changed. */
internal fun interface BackupSource {
    /** Every row changed at or after [since], deleted ones included. */
    suspend fun changedSince(since: Long): BackupChanges
}

/** The phone's six tables, as the backup reads them. */
internal class BackupTables(
    private val decks: DeckDao,
    private val notes: NoteDao,
    private val states: ReviewStateDao,
    private val log: ReviewLogDao,
    private val sessions: WakeSessionDao,
    private val alarms: AlarmDao,
) : BackupSource {
    override suspend fun changedSince(since: Long) = BackupChanges(
        decks = decks.changedSince(since).map { it.toRow() },
        notes = notes.changedSince(since).map { it.toRow() },
        states = states.changedSince(since).map { it.toRow() },
        log = log.changedSince(since).map { it.toRow() },
        sessions = sessions.changedSince(since).map { it.toRow() },
        alarms = alarms.changedSince(since).map { it.toRow() },
    )
}
