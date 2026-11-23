package dev.victorc.sunup.core.sync.backup

import dev.victorc.sunup.core.database.RestoreWriter
import dev.victorc.sunup.core.database.entity.DeckEntity
import dev.victorc.sunup.core.database.entity.NoteEntity
import dev.victorc.sunup.core.database.entity.ReviewLogEntity
import dev.victorc.sunup.core.database.entity.ReviewStateEntity
import dev.victorc.sunup.core.database.entity.WakeSessionEntity

/** Where restore writes: the phone's database, or a pretend one in the tests. */
internal interface RestoreTarget {
    /** All or nothing. */
    suspend fun write(
        decks: List<DeckEntity>,
        notes: List<NoteEntity>,
        states: List<ReviewStateEntity>,
        log: List<ReviewLogEntity>,
        sessions: List<WakeSessionEntity>,
    )

    suspend fun putBackDecks(decks: List<DeckEntity>)
}

internal class RoomRestoreTarget(private val writer: RestoreWriter) : RestoreTarget {
    override suspend fun write(
        decks: List<DeckEntity>,
        notes: List<NoteEntity>,
        states: List<ReviewStateEntity>,
        log: List<ReviewLogEntity>,
        sessions: List<WakeSessionEntity>,
    ) = writer.write(decks, notes, states, log, sessions)

    override suspend fun putBackDecks(decks: List<DeckEntity>) = writer.putBackDecks(decks)
}
