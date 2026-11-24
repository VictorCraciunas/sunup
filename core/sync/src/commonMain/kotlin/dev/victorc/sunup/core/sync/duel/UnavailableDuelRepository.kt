package dev.victorc.sunup.core.sync.duel

import dev.victorc.sunup.core.domain.EmptyResult
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.duel.AnswerOutcome
import dev.victorc.sunup.core.domain.duel.Duel
import dev.victorc.sunup.core.domain.duel.DuelCard
import dev.victorc.sunup.core.domain.duel.DuelPlay
import dev.victorc.sunup.core.domain.duel.DuelRepository
import dev.victorc.sunup.core.domain.duel.SentDuel
import dev.victorc.sunup.core.domain.friends.FriendsError
import kotlinx.datetime.LocalDate

/** For builds without Supabase keys: no duels, no network. */
internal class UnavailableDuelRepository : DuelRepository {
    private val no = Result.Error(FriendsError.NOT_SIGNED_IN)

    override suspend fun send(friendId: String, day: LocalDate, deckName: String, cards: List<DuelCard>): Result<SentDuel, FriendsError> = no
    override suspend fun duels(fromDay: LocalDate): Result<List<Duel>, FriendsError> = no
    override suspend fun answer(duelId: String, accept: Boolean): Result<AnswerOutcome, FriendsError> = no
    override suspend fun cancel(duelId: String): EmptyResult<FriendsError> = no
    override suspend fun setAlwaysAccept(userId: String, on: Boolean): EmptyResult<FriendsError> = no
    override suspend fun recordPlay(duelId: String, play: DuelPlay): EmptyResult<FriendsError> = no
    override suspend fun sendGg(duelId: String): EmptyResult<FriendsError> = no
    override suspend fun report(duelId: String): EmptyResult<FriendsError> = no
    override suspend fun markReceived(duelId: String): EmptyResult<FriendsError> = no
}
