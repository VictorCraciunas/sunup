package dev.victorc.sunup.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
import dev.victorc.sunup.core.database.entity.AlarmEntity
import dev.victorc.sunup.core.database.entity.DeckEntity
import dev.victorc.sunup.core.database.entity.DuelEntity
import dev.victorc.sunup.core.database.entity.NoteEntity
import dev.victorc.sunup.core.database.entity.ReviewLogEntity
import dev.victorc.sunup.core.database.entity.ReviewStateEntity
import dev.victorc.sunup.core.database.entity.WakeSessionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DeckDao {
    /** "Use my backup": this phone's own rows go before the backup's are written. */
    @Query("DELETE FROM decks")
    suspend fun deleteAll()

    @Upsert
    suspend fun upsert(deck: DeckEntity)

    @Upsert
    suspend fun upsertAll(decks: List<DeckEntity>)

    @Query("SELECT * FROM decks WHERE deletedAt IS NULL ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<DeckEntity>>

    @Query("SELECT * FROM decks WHERE id = :id AND deletedAt IS NULL")
    suspend fun get(id: String): DeckEntity?

    @Query("UPDATE decks SET deletedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)

    /** For the backup: every deck changed at or after [since], deleted ones too. */
    @Query("SELECT * FROM decks WHERE updatedAt >= :since ORDER BY updatedAt")
    suspend fun changedSince(since: Long): List<DeckEntity>
}

@Dao
interface NoteDao {
    /** "Use my backup": this phone's own rows go before the backup's are written. */
    @Query("DELETE FROM notes")
    suspend fun deleteAll()

    @Upsert
    suspend fun upsert(note: NoteEntity)

    @Upsert
    suspend fun upsertAll(notes: List<NoteEntity>)

    @Query("SELECT * FROM notes WHERE deckId = :deckId AND deletedAt IS NULL ORDER BY createdAt")
    fun observeInDeck(deckId: String): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE deckId = :deckId AND deletedAt IS NULL ORDER BY createdAt")
    suspend fun getInDeck(deckId: String): List<NoteEntity>

    @Query("SELECT * FROM notes WHERE id = :id AND deletedAt IS NULL")
    suspend fun get(id: String): NoteEntity?

    @Query("SELECT COUNT(*) FROM notes WHERE deckId = :deckId AND deletedAt IS NULL")
    suspend fun countInDeck(deckId: String): Int

    @Query("SELECT deckId, COUNT(*) AS cards FROM notes WHERE deletedAt IS NULL GROUP BY deckId")
    fun observeCountsPerDeck(): Flow<List<DeckCardCount>>

    @Query("UPDATE notes SET deletedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)

    @Query("UPDATE notes SET deletedAt = :now, updatedAt = :now WHERE deckId = :deckId AND deletedAt IS NULL")
    suspend fun softDeleteInDeck(deckId: String, now: Long)

    /**
     * For the backup: every card changed at or after [since], deleted ones too. The cards of
     * map decks (the countries) are left out: they come with the app, and their ids can
     * change when the map does.
     */
    @Query(
        """
        SELECT n.* FROM notes n
        LEFT JOIN decks d ON d.id = n.deckId
        WHERE n.updatedAt >= :since AND (d.kind IS NULL OR d.kind != 'GEOGRAPHY')
        ORDER BY n.updatedAt
        """,
    )
    suspend fun changedSince(since: Long): List<NoteEntity>
}

/** How many cards a deck has, for the deck list. */
data class DeckCardCount(val deckId: String, val cards: Int)

@Dao
interface ReviewStateDao {
    /** "Use my backup": this phone's own rows go before the backup's are written. */
    @Query("DELETE FROM review_states")
    suspend fun deleteAll()

    @Upsert
    suspend fun upsert(state: ReviewStateEntity)

    @Upsert
    suspend fun upsertAll(states: List<ReviewStateEntity>)

    @Query("SELECT * FROM review_states WHERE noteId = :noteId AND direction = :direction AND deletedAt IS NULL")
    suspend fun get(noteId: String, direction: String): ReviewStateEntity?

    /** Cards due today or earlier, most overdue first. */
    @Query(
        """
        SELECT rs.* FROM review_states rs
        INNER JOIN notes n ON n.id = rs.noteId
        WHERE n.deckId = :deckId AND n.deletedAt IS NULL AND rs.deletedAt IS NULL
          AND rs.dueEpochDay IS NOT NULL AND rs.dueEpochDay <= :todayEpochDay
        ORDER BY rs.dueEpochDay, rs.step
        """,
    )
    suspend fun dueInDeck(deckId: String, todayEpochDay: Long): List<ReviewStateEntity>

    /** Cards never reviewed, oldest note first. */
    @Query(
        """
        SELECT rs.* FROM review_states rs
        INNER JOIN notes n ON n.id = rs.noteId
        WHERE n.deckId = :deckId AND n.deletedAt IS NULL AND rs.deletedAt IS NULL
          AND rs.dueEpochDay IS NULL
        ORDER BY n.createdAt, rs.direction
        LIMIT :limit
        """,
    )
    suspend fun newInDeck(deckId: String, limit: Int): List<ReviewStateEntity>

    @Query(
        """
        SELECT rs.* FROM review_states rs
        INNER JOIN notes n ON n.id = rs.noteId
        WHERE n.deckId = :deckId AND n.deletedAt IS NULL AND rs.deletedAt IS NULL
        """,
    )
    fun observeInDeck(deckId: String): Flow<List<ReviewStateEntity>>

    /** For the backup: every card's progress changed at or after [since]. */
    @Query("SELECT * FROM review_states WHERE updatedAt >= :since ORDER BY updatedAt")
    suspend fun changedSince(since: Long): List<ReviewStateEntity>
}

@Dao
interface ReviewLogDao {
    /** "Use my backup": this phone's own rows go before the backup's are written. */
    @Query("DELETE FROM review_log")
    suspend fun deleteAll()

    @Insert
    suspend fun insert(entry: ReviewLogEntity)

    /** Restore: the answers from the backup (an answer already here is replaced by the same one). */
    @Upsert
    suspend fun upsertAll(entries: List<ReviewLogEntity>)

    @Query("SELECT * FROM review_log WHERE noteId = :noteId AND deletedAt IS NULL ORDER BY reviewedAt")
    suspend fun forNote(noteId: String): List<ReviewLogEntity>

    @Query("SELECT * FROM review_log WHERE reviewedAt >= :from AND reviewedAt < :until AND deletedAt IS NULL ORDER BY reviewedAt")
    suspend fun between(from: Long, until: Long): List<ReviewLogEntity>

    @Query("SELECT * FROM review_log WHERE deletedAt IS NULL ORDER BY reviewedAt")
    fun observeAll(): Flow<List<ReviewLogEntity>>

    /** For the backup: every answer written at or after [since]. */
    @Query("SELECT * FROM review_log WHERE updatedAt >= :since ORDER BY updatedAt")
    suspend fun changedSince(since: Long): List<ReviewLogEntity>
}

@Dao
interface AlarmDao {
    @Upsert
    suspend fun upsert(alarm: AlarmEntity)

    @Query("SELECT * FROM alarms WHERE deletedAt IS NULL ORDER BY minuteOfDay")
    fun observeAll(): Flow<List<AlarmEntity>>

    @Query("SELECT * FROM alarms WHERE id = :id AND deletedAt IS NULL")
    suspend fun get(id: String): AlarmEntity?

    @Query("UPDATE alarms SET deletedAt = :now, updatedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)

    /** For the backup: every alarm changed at or after [since], deleted ones too. */
    @Query("SELECT * FROM alarms WHERE updatedAt >= :since ORDER BY updatedAt")
    suspend fun changedSince(since: Long): List<AlarmEntity>
}

@Dao
interface WakeSessionDao {
    /** "Use my backup": this phone's own rows go before the backup's are written. */
    @Query("DELETE FROM wake_sessions")
    suspend fun deleteAll()

    @Upsert
    suspend fun upsert(session: WakeSessionEntity)

    @Upsert
    suspend fun upsertAll(sessions: List<WakeSessionEntity>)

    @Query("SELECT * FROM wake_sessions WHERE deletedAt IS NULL ORDER BY rangAt DESC")
    fun observeAll(): Flow<List<WakeSessionEntity>>

    /** For the backup: every morning changed at or after [since]. */
    @Query("SELECT * FROM wake_sessions WHERE updatedAt >= :since ORDER BY updatedAt")
    suspend fun changedSince(since: Long): List<WakeSessionEntity>
}

@Dao
interface DuelDao {
    @Upsert
    suspend fun upsert(duel: DuelEntity)

    @Query("SELECT * FROM duels WHERE id = :id")
    suspend fun get(id: String): DuelEntity?

    /** The duel for that day whose first card wasn't shown yet (and not played: that also counts as started). */
    @Query("SELECT * FROM duels WHERE epochDay = :epochDay AND startedAt IS NULL AND playJson IS NULL AND deletedAt IS NULL ORDER BY id LIMIT 1")
    suspend fun waitingOn(epochDay: Long): DuelEntity?

    @Query("SELECT * FROM duels WHERE playJson IS NOT NULL AND playSent = 0 AND deletedAt IS NULL")
    suspend fun unsentPlays(): List<DuelEntity>

    @Query("SELECT * FROM duels WHERE deletedAt IS NULL ORDER BY epochDay DESC")
    suspend fun all(): List<DuelEntity>
}
