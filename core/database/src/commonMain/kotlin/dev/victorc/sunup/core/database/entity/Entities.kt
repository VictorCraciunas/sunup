package dev.victorc.sunup.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

// Every table carries updatedAt and deletedAt (epoch millis) so sync can be added in v1.1
// without a migration. deletedAt marks a row gone. The one hard delete: "Use my backup" clears
// the phone's decks, cards, progress, answers and mornings before writing the backup's.

@Entity(tableName = "decks")
data class DeckEntity(
    @PrimaryKey val id: String,
    val name: String,
    val kind: String,
    val targetLanguage: String?,
    val nativeLanguage: String?,
    val bothDirections: Boolean,
    val newCardsPerDay: Int,
    /** Comma-separated Game names. */
    val allowedGames: String,
    val examEpochDay: Long?,
    val builtInPackId: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
)

@Entity(tableName = "notes", indices = [Index("deckId")])
data class NoteEntity(
    @PrimaryKey val id: String,
    val deckId: String,
    val type: String,
    val front: String,
    val back: String,
    /** JSON array of strings. */
    val acceptedAnswers: String,
    val example: String?,
    val exampleTranslation: String?,
    val hint: String?,
    val explanation: String?,
    /** JSON array of strings. */
    val wrongAnswers: String,
    /** The card's one game (Game enum name). Added in version 2; older cards became Pick from 4. */
    @ColumnInfo(defaultValue = "PICK_MEANING") val game: String,
    /** True or false cards: whether the statement is true. */
    @ColumnInfo(defaultValue = "NULL") val isTrue: Boolean?,
    /** Match pairs cards: JSON array of [left, right] arrays. */
    @ColumnInfo(defaultValue = "[]") val pairs: String,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
)

@Entity(
    tableName = "review_states",
    primaryKeys = ["noteId", "direction"],
    indices = [Index("dueEpochDay")],
)
data class ReviewStateEntity(
    val noteId: String,
    val direction: String,
    val step: Int,
    val level: String,
    /** Null until the first review. */
    val dueEpochDay: Long?,
    val reviews: Int,
    val lapses: Int,
    val updatedAt: Long,
    val deletedAt: Long? = null,
)

@Entity(tableName = "review_log", indices = [Index("noteId"), Index("reviewedAt")])
data class ReviewLogEntity(
    @PrimaryKey val id: String,
    val noteId: String,
    val direction: String,
    val game: String,
    val grade: String,
    val context: String,
    val reviewedAt: Long,
    val durationMillis: Long?,
    val updatedAt: Long,
    val deletedAt: Long? = null,
)

/**
 * A duel this phone will play (see LocalDuel): its 3 frozen cards as JSON (DuelCardJson), when its
 * first card was shown, and the play. Read by the morning planner after the alarm started ringing.
 */
@Entity(tableName = "duels", indices = [Index("epochDay")])
data class DuelEntity(
    @PrimaryKey val id: String,
    val epochDay: Long,
    val deckName: String,
    val opponentName: String,
    val iChallenged: Boolean,
    val cardsJson: String,
    val startedAt: Long?,
    val playJson: String?,
    val playSent: Boolean,
    val updatedAt: Long,
    val deletedAt: Long? = null,
)

/** One morning (see WakeSession). Never on the ring path: written by the morning screen. */
@Entity(tableName = "wake_sessions", indices = [Index("epochDay")])
data class WakeSessionEntity(
    @PrimaryKey val id: String,
    val alarmId: String,
    val epochDay: Long,
    val rangAt: Long,
    val outcome: String,
    val upAt: Long?,
    val silencingCards: Int,
    val bonusCards: Int,
    val updatedAt: Long,
    val deletedAt: Long? = null,
)

@Entity(tableName = "alarms")
data class AlarmEntity(
    @PrimaryKey val id: String,
    val minuteOfDay: Int,
    /** Bit 0 = Monday … bit 6 = Sunday. 0 = ring once. */
    val repeatDays: Int,
    val enabled: Boolean,
    val label: String,
    val deckId: String?,
    val mode: String,
    val preAlarm: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
)
