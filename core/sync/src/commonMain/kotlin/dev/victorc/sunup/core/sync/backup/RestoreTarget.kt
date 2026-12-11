package dev.victorc.sunup.core.sync.backup

import dev.victorc.sunup.core.database.RestoreWriter
import dev.victorc.sunup.core.database.entity.DeckEntity
import dev.victorc.sunup.core.database.entity.NoteEntity
import dev.victorc.sunup.core.database.entity.ReviewLogEntity
import dev.victorc.sunup.core.database.entity.ReviewStateEntity
import dev.victorc.sunup.core.database.entity.WakeSessionEntity

/** Where restore writes: the phone's database, or a pretend one in the tests. */
internal interface RestoreTarget {
    /** All or nothing. With [replace], the phone's own rows are deleted first, in the same go. */
    suspend fun write(
        decks: List<DeckEntity>,
        notes: List<NoteEntity>,
        states: List<ReviewStateEntity>,
        log: List<ReviewLogEntity>,
        sessions: List<WakeSessionEntity>,
        replace: Boolean,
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
        replace: Boolean,
    ) = writer.write(decks, notes, states, log, sessions, replace)

    override suspend fun putBackDecks(decks: List<DeckEntity>) = writer.putBackDecks(decks)
}
