package dev.victorc.sunup.core.domain.duel

import dev.victorc.sunup.core.domain.DataError
import dev.victorc.sunup.core.domain.EmptyResult
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.friends.FriendsError
import kotlin.time.Instant
import kotlinx.datetime.LocalDate

/** Duels on the Sunup account (Supabase, in :core:sync). Never on the alarm's path (Rule #1). */
interface DuelRepository {
    suspend fun send(friendId: String, day: LocalDate, deckName: String, cards: List<DuelCard>): Result<SentDuel, FriendsError>

    /** My duels from [fromDay] on, newest first. */
    suspend fun duels(fromDay: LocalDate): Result<List<Duel>, FriendsError>

    suspend fun answer(duelId: String, accept: Boolean): Result<AnswerOutcome, FriendsError>

    /** Takes back a challenge not accepted yet. */
    suspend fun cancel(duelId: String): EmptyResult<FriendsError>

    suspend fun setAlwaysAccept(userId: String, on: Boolean): EmptyResult<FriendsError>

    suspend fun recordPlay(duelId: String, play: DuelPlay): EmptyResult<FriendsError>

    suspend fun sendGg(duelId: String): EmptyResult<FriendsError>

    suspend fun report(duelId: String): EmptyResult<FriendsError>

    /** The friend's phone has the duel's cards: only then does the duel count (spec "Who wins"). */
    suspend fun markReceived(duelId: String): EmptyResult<FriendsError>
}

/**
 * The duels this phone will play (Room, in :core:data). Read by the morning planner, so it
 * never needs the network; like everything in the database, unreadable before the first unlock
 * after a restart (Android), and then the usual cards are used.
 */
interface LocalDuelRepository {
    /** Adds or updates a duel; one already here keeps its startedAt, play and playSent. */
    suspend fun save(duel: LocalDuel): EmptyResult<DataError.Local>

    /** The duel for [day] whose first card wasn't shown yet, if any. */
    suspend fun waitingOn(day: LocalDate): LocalDuel?

    suspend fun markStarted(id: String, at: Instant): EmptyResult<DataError.Local>

    suspend fun savePlay(id: String, play: DuelPlay): EmptyResult<DataError.Local>

    /** Duels played here whose play hasn't reached the server yet. */
    suspend fun unsentPlays(): List<LocalDuel>

    suspend fun markPlaySent(id: String): EmptyResult<DataError.Local>

    suspend fun all(): List<LocalDuel>

    suspend fun remove(id: String): EmptyResult<DataError.Local>
}

/**
 * Keeps the phone and the server in step. Never suspends and never throws; does nothing
 * before the first unlock, or while signed out.
 */
interface DuelSync {
    /** A morning just played a duel: send the play. */
    fun afterMorning()

    /** The app came to the front: send plays not sent, and fetch accepted duels for today and tomorrow. */
    fun whenOpened()
}

/** 3 cards from a deck, picked like morning cards (by the morning planner); null when the deck can't give 3. */
fun interface DuelCardSource {
    suspend fun pick(deckId: String): List<DuelCard>?
}
