package dev.victorc.sunup.core.data

import dev.victorc.sunup.core.database.dao.DuelDao
import dev.victorc.sunup.core.database.duel.DuelCardJson
import dev.victorc.sunup.core.database.duel.toDomain
import dev.victorc.sunup.core.database.duel.toEntity
import dev.victorc.sunup.core.database.entity.DuelEntity
import dev.victorc.sunup.core.domain.DataError
import dev.victorc.sunup.core.domain.EmptyResult
import dev.victorc.sunup.core.domain.duel.DuelPlay
import dev.victorc.sunup.core.domain.duel.LocalDuel
import dev.victorc.sunup.core.domain.duel.LocalDuelRepository
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.datetime.LocalDate

/** The duels this phone will play, in Room. Reads throw when the database can't be read (callers catch). */
class RoomLocalDuelRepository(
    private val dao: DuelDao,
    private val clock: Clock,
) : LocalDuelRepository {

    override suspend fun save(duel: LocalDuel): EmptyResult<DataError.Local> = safeLocal {
        val fresh = duel.toEntity(updatedAt = now())
        val old = dao.get(duel.id)
        dao.upsert(
            if (old == null) {
                fresh
            } else {
                // What happened on this phone (started, played, sent) is kept; a removed duel comes back.
                fresh.copy(
                    startedAt = old.startedAt ?: fresh.startedAt,
                    playJson = old.playJson ?: fresh.playJson,
                    playSent = old.playSent || fresh.playSent,
                )
            },
        )
    }

    /** A duel whose cards can't be read (or played) is as good as none: the usual cards then. */
    override suspend fun waitingOn(day: LocalDate): LocalDuel? =
        dao.waitingOn(day.toEpochDays())?.let { runCatching { it.toDomain() }.getOrNull() }

    override suspend fun markStarted(id: String, at: Instant): EmptyResult<DataError.Local> = change(id) {
        it.copy(startedAt = it.startedAt ?: at.toEpochMilliseconds())
    }

    override suspend fun savePlay(id: String, play: DuelPlay): EmptyResult<DataError.Local> = change(id) {
        it.copy(playJson = DuelCardJson.encodePlay(play), playSent = false, startedAt = it.startedAt ?: now())
    }

    override suspend fun unsentPlays(): List<LocalDuel> = dao.unsentPlays().mapNotNull { runCatching { it.toDomain() }.getOrNull() }

    override suspend fun markPlaySent(id: String): EmptyResult<DataError.Local> = change(id) { it.copy(playSent = true) }

    override suspend fun all(): List<LocalDuel> = dao.all().mapNotNull { runCatching { it.toDomain() }.getOrNull() }

    /** A duel already started on this phone stays: its play must still go out. */
    override suspend fun remove(id: String): EmptyResult<DataError.Local> = change(id) {
        if (it.startedAt != null || it.playJson != null) it else it.copy(deletedAt = now())
    }

    private suspend fun change(id: String, edit: (DuelEntity) -> DuelEntity) =
        safeLocal {
            val row = dao.get(id) ?: return@safeLocal
            dao.upsert(edit(row).copy(updatedAt = now()))
        }

    private fun now() = clock.now().toEpochMilliseconds()
}
