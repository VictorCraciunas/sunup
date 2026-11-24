package dev.victorc.sunup.feature.friends.presentation

import dev.victorc.sunup.core.domain.DataError
import dev.victorc.sunup.core.domain.EmptyResult
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.duel.AnswerOutcome
import dev.victorc.sunup.core.domain.duel.Duel
import dev.victorc.sunup.core.domain.duel.DuelCard
import dev.victorc.sunup.core.domain.duel.DuelPlay
import dev.victorc.sunup.core.domain.duel.DuelRepository
import dev.victorc.sunup.core.domain.duel.DuelStatus
import dev.victorc.sunup.core.domain.duel.LocalDuel
import dev.victorc.sunup.core.domain.duel.LocalDuelRepository
import dev.victorc.sunup.core.domain.duel.SendOutcome
import dev.victorc.sunup.core.domain.duel.SentDuel
import dev.victorc.sunup.core.domain.friends.FriendsError
import dev.victorc.sunup.core.domain.friends.Person
import dev.victorc.sunup.core.domain.learning.CardContent
import dev.victorc.sunup.core.domain.learning.Deck
import dev.victorc.sunup.core.domain.learning.DeckKind
import dev.victorc.sunup.core.domain.learning.DeckRepository
import dev.victorc.sunup.core.domain.wakeup.WakeAlarm
import dev.victorc.sunup.core.domain.wakeup.WakeAlarmRepository
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/** Wednesday 2026-11-25, 21:00 UTC: tomorrow is Thursday the 26th. */
internal val eveningClock = object : Clock {
    override fun now(): Instant = Instant.parse("2026-11-25T21:00:00Z")
}
internal val wednesday = LocalDate(2026, 11, 25)
internal val thursday = LocalDate(2026, 11, 26)

internal val spanish = Deck(id = "es", name = "Spanish", kind = DeckKind.LANGUAGE)
internal val biology = Deck(id = "bio", name = "Biology", kind = DeckKind.STUDY)

internal fun threeCards(prefix: String = "q") = List(3) {
    DuelCard(CardContent.PickMeaning("$prefix$it", listOf("a", "b", "c", "d"), 0), "Spanish", noteId = "n$it")
}

internal val weekdaysAt7 = WakeAlarm(
    id = "a1",
    time = LocalTime(7, 0),
    repeatDays = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY),
)

class FakeDecks(var list: List<Deck> = listOf(spanish, biology)) : DeckRepository {
    override fun observeDecks(): Flow<List<Deck>> = flowOf(list)
    override suspend fun getDeck(id: String): Deck? = list.firstOrNull { it.id == id }
    override suspend fun saveDeck(deck: Deck): EmptyResult<DataError.Local> = Result.Success(Unit)
    override suspend fun deleteDeck(id: String): EmptyResult<DataError.Local> = Result.Success(Unit)
}

class FakeAlarms(list: List<WakeAlarm> = listOf(weekdaysAt7)) : WakeAlarmRepository {
    val all = MutableStateFlow(list)
    override fun observeAll(): Flow<List<WakeAlarm>> = all
    override suspend fun get(id: String): WakeAlarm? = all.value.firstOrNull { it.id == id }
    override suspend fun save(alarm: WakeAlarm): EmptyResult<DataError.Local> = Result.Success(Unit)
    override suspend fun delete(id: String): EmptyResult<DataError.Local> = Result.Success(Unit)
}

class FakeDuels : DuelRepository {
    var sendOutcome = SendOutcome.SENT
    var answerOutcome = AnswerOutcome.ACCEPTED
    var list: List<Duel> = emptyList()
    var failing: FriendsError? = null
    val calls = mutableListOf<String>()
    val sent = mutableListOf<List<DuelCard>>()

    private fun <T> answer(value: T): Result<T, FriendsError> = failing?.let { Result.Error(it) } ?: Result.Success(value)

    override suspend fun send(friendId: String, day: LocalDate, deckName: String, cards: List<DuelCard>): Result<SentDuel, FriendsError> {
        calls += "send $friendId $day $deckName"
        sent += cards
        return answer(SentDuel(if (sendOutcome == SendOutcome.BUSY) null else "d-new", sendOutcome))
    }

    override suspend fun duels(fromDay: LocalDate): Result<List<Duel>, FriendsError> = answer(list.filter { it.day >= fromDay })

    override suspend fun answer(duelId: String, accept: Boolean): Result<AnswerOutcome, FriendsError> {
        calls += "answer $duelId $accept"
        return answer(if (accept) answerOutcome else AnswerOutcome.DECLINED)
    }

    override suspend fun cancel(duelId: String): EmptyResult<FriendsError> = call("cancel $duelId")
    override suspend fun setAlwaysAccept(userId: String, on: Boolean): EmptyResult<FriendsError> = call("always $userId $on")
    override suspend fun recordPlay(duelId: String, play: DuelPlay): EmptyResult<FriendsError> = call("play $duelId")
    override suspend fun sendGg(duelId: String): EmptyResult<FriendsError> = call("gg $duelId")
    override suspend fun report(duelId: String): EmptyResult<FriendsError> = call("report $duelId")
    override suspend fun markReceived(duelId: String): EmptyResult<FriendsError> = call("received $duelId")

    private fun call(text: String): EmptyResult<FriendsError> {
        calls += text
        return answer(Unit)
    }
}

class FakeLocalDuels : LocalDuelRepository {
    val rows = mutableMapOf<String, LocalDuel>()
    val removed = mutableListOf<String>()

    override suspend fun save(duel: LocalDuel): EmptyResult<DataError.Local> {
        rows[duel.id] = duel
        return Result.Success(Unit)
    }

    override suspend fun waitingOn(day: LocalDate): LocalDuel? = rows.values.firstOrNull { it.day == day && it.startedAt == null }
    override suspend fun markStarted(id: String, at: Instant): EmptyResult<DataError.Local> = Result.Success(Unit)
    override suspend fun savePlay(id: String, play: DuelPlay): EmptyResult<DataError.Local> = Result.Success(Unit)
    override suspend fun unsentPlays(): List<LocalDuel> = emptyList()
    override suspend fun markPlaySent(id: String): EmptyResult<DataError.Local> = Result.Success(Unit)
    override suspend fun all(): List<LocalDuel> = rows.values.toList()

    override suspend fun remove(id: String): EmptyResult<DataError.Local> {
        removed += id
        rows.remove(id)
        return Result.Success(Unit)
    }
}

internal fun aDuel(
    id: String = "d1",
    opponent: Person = person("u2", "Andrei"),
    iChallenged: Boolean = false,
    day: LocalDate = thursday,
    status: DuelStatus = DuelStatus.WAITING,
    mine: DuelPlay? = null,
    theirs: DuelPlay? = null,
    cards: List<DuelCard> = threeCards(),
    ggFromThem: Boolean = false,
    alwaysAccept: Boolean = false,
) = Duel(
    id = id, opponent = opponent, iChallenged = iChallenged, day = day, deckName = "Spanish", cards = cards,
    status = status, mine = mine, theirs = theirs, ggFromThem = ggFromThem, ggSent = false, alwaysAccept = alwaysAccept,
)
