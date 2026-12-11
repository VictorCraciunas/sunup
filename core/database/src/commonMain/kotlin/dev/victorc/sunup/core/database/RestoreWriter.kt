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

    /**
     * All or nothing: if any row fails, none of them are kept. With [replace] ("Use my backup" on
     * a phone already set up), the phone's own decks, cards, progress, answers and mornings are
     * deleted first, in the same transaction, so a failure leaves them as they were.
     */
    suspend fun write(
        decks: List<DeckEntity>,
        notes: List<NoteEntity>,
        states: List<ReviewStateEntity>,
        log: List<ReviewLogEntity>,
        sessions: List<WakeSessionEntity>,
        replace: Boolean = false,
    ) {
        database.useWriterConnection { connection ->
            connection.immediateTransaction {
                // The DAOs use this coroutine's connection, so they are inside the transaction.
                if (replace) {
                    database.reviewLogDao().deleteAll()
                    database.reviewStateDao().deleteAll()
                    database.noteDao().deleteAll()
                    database.deckDao().deleteAll()
                    database.wakeSessionDao().deleteAll()
                }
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
