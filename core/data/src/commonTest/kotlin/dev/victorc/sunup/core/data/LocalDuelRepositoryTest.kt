package dev.victorc.sunup.core.data

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import dev.victorc.sunup.core.database.dao.DuelDao
import dev.victorc.sunup.core.database.entity.DuelEntity
import dev.victorc.sunup.core.domain.duel.DuelCard
import dev.victorc.sunup.core.domain.duel.DuelPlay
import dev.victorc.sunup.core.domain.duel.LocalDuel
import dev.victorc.sunup.core.domain.learning.CardContent
import kotlin.test.Test
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate

class LocalDuelRepositoryTest {

    private val dao = PretendDuelDao()
    private val clock = object : Clock {
        override fun now(): Instant = Instant.parse("2026-11-25T21:00:00Z")
    }
    private val repository = RoomLocalDuelRepository(dao, clock)
    private val thursday = LocalDate(2026, 11, 26)
    private val cards = List(3) { DuelCard(CardContent.QuickMath("1 + $it", listOf(1, 2, 3, 4), 0), "Duel") }

    private fun duel(id: String = "d1", day: LocalDate = thursday) =
        LocalDuel(id, day, "Spanish", "Andrei", iChallenged = false, cards = cards)

    @Test
    fun saveKeepsStartedAndPlay() = runTest {
        repository.save(duel())
        repository.markStarted("d1", Instant.parse("2026-11-26T07:00:00Z"))
        repository.savePlay("d1", DuelPlay(3, 30_000, null, listOf(true, true, true)))
        // Saved again from the server (the app opened): what happened on the phone stays.
        repository.save(duel())
        val back = repository.all().single()
        assertThat(back.startedAt).isNotNull()
        assertThat(back.play?.right).isEqualTo(3)
    }

    @Test
    fun waitingOnSkipsStartedAndRemoved() = runTest {
        repository.save(duel("d1"))
        repository.save(duel("d2"))
        repository.markStarted("d1", Instant.parse("2026-11-26T07:00:00Z"))
        repository.remove("d2")
        assertThat(repository.waitingOn(thursday)).isNull()
        repository.save(duel("d3"))
        assertThat(repository.waitingOn(thursday)?.id).isEqualTo("d3")
        assertThat(repository.waitingOn(LocalDate(2026, 11, 27))).isNull()
    }

    @Test
    fun aStartedDuelIsNeverRemoved() = runTest {
        // The morning started it while the app was fetching: its play must still go out.
        repository.save(duel())
        repository.markStarted("d1", Instant.parse("2026-11-26T07:00:00Z"))
        repository.remove("d1")
        assertThat(repository.all().map { it.id }).containsExactly("d1")
    }

    @Test
    fun aPlayedDuelIsNeverWaitingAgain() = runTest {
        // Even if marking it started failed, a duel with a play isn't replayed.
        repository.save(duel())
        repository.savePlay("d1", DuelPlay(1, 30_000, null, listOf(true, false, false)))
        assertThat(repository.waitingOn(thursday)).isNull()
    }

    @Test
    fun unsentPlaysUntilMarked() = runTest {
        repository.save(duel())
        repository.savePlay("d1", DuelPlay(1, 30_000, null, listOf(true, false, false)))
        assertThat(repository.unsentPlays().map { it.id }).containsExactly("d1")
        repository.markPlaySent("d1")
        assertThat(repository.unsentPlays()).isEqualTo(emptyList())
    }
}

/** A DAO answering like the SQL in DuelDao. */
private class PretendDuelDao : DuelDao {
    private val rows = linkedMapOf<String, DuelEntity>()

    override suspend fun upsert(duel: DuelEntity) {
        rows[duel.id] = duel
    }

    override suspend fun get(id: String): DuelEntity? = rows[id]

    override suspend fun waitingOn(epochDay: Long): DuelEntity? =
        rows.values.filter { it.epochDay == epochDay && it.startedAt == null && it.playJson == null && it.deletedAt == null }.minByOrNull { it.id }

    override suspend fun unsentPlays(): List<DuelEntity> =
        rows.values.filter { it.playJson != null && !it.playSent && it.deletedAt == null }

    override suspend fun all(): List<DuelEntity> = rows.values.filter { it.deletedAt == null }.sortedByDescending { it.epochDay }
}
