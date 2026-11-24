package dev.victorc.sunup.core.sync.friends

import dev.victorc.sunup.core.domain.EmptyResult
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.friends.FoundPerson
import dev.victorc.sunup.core.domain.friends.FriendsError
import dev.victorc.sunup.core.domain.friends.FriendsOverview
import dev.victorc.sunup.core.domain.friends.FriendsRepository
import dev.victorc.sunup.core.domain.friends.Relation
import kotlinx.datetime.LocalDate

/** For a build without a Supabase project: no friends, and nothing touches the network. */
internal class UnavailableFriendsRepository : FriendsRepository {
    private val no = Result.Error(FriendsError.NOT_SIGNED_IN)

    override suspend fun overview(today: LocalDate): Result<FriendsOverview, FriendsError> = no
    override suspend fun find(query: String): Result<List<FoundPerson>, FriendsError> = no
    override suspend fun personForInvite(code: String): Result<FoundPerson, FriendsError> = no
    override suspend fun sendRequest(userId: String): Result<Relation, FriendsError> = no
    override suspend fun accept(userId: String): EmptyResult<FriendsError> = no
    override suspend fun forgetRequest(userId: String): EmptyResult<FriendsError> = no
    override suspend fun remove(userId: String): EmptyResult<FriendsError> = no
    override suspend fun block(userId: String): EmptyResult<FriendsError> = no
    override suspend fun myInviteCode(): Result<String, FriendsError> = no
}
