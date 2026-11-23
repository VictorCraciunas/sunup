package dev.victorc.sunup.core.database

import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import dev.victorc.sunup.core.database.entity.DeckEntity
import dev.victorc.sunup.core.database.entity.NoteEntity
import dev.victorc.sunup.core.database.entity.ReviewLogEntity
import dev.victorc.sunup.core.database.entity.ReviewStateEntity
import dev.victorc.sunup.core.database.entity.WakeSessionEntity

/**
 * Writes a restored backup into the phone. Alarms aren't written here: they go through the
 * alarm engine (AlarmService), engine first.
 */
class RestoreWriter(private val database: SunupDatabase) {

    /** All or nothing: if any row fails, none of them are kept. */
    suspend fun write(
        decks: List<DeckEntity>,
        notes: List<NoteEntity>,
        states: List<ReviewStateEntity>,
        log: List<ReviewLogEntity>,
        sessions: List<WakeSessionEntity>,
    ) {
        database.useWriterConnection { connection ->
            connection.immediateTransaction {
                // The DAOs use this coroutine's connection, so they are inside the transaction.
                database.deckDao().upsertAll(decks)
                database.noteDao().upsertAll(notes)
                database.reviewStateDao().upsertAll(states)
                database.reviewLogDao().upsertAll(log)
                database.wakeSessionDao().upsertAll(sessions)
            }
        }
    }

    /** After a map deck was rebuilt from the map file: its own settings (cards per day...) back. */
    suspend fun putBackDecks(decks: List<DeckEntity>) {
        database.deckDao().upsertAll(decks)
    }
}
