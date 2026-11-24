package dev.victorc.sunup.core.sync.friends

import dev.victorc.sunup.core.domain.EmptyResult
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.account.AccountError
import dev.victorc.sunup.core.domain.friends.FoundPerson
import dev.victorc.sunup.core.domain.friends.FriendsError
import dev.victorc.sunup.core.domain.friends.FriendsOverview
import dev.victorc.sunup.core.domain.friends.FriendsRepository
import dev.victorc.sunup.core.domain.friends.Relation
import dev.victorc.sunup.core.sync.account.toAccountError
import dev.victorc.sunup.core.sync.backup.ServerReady
import dev.victorc.sunup.core.sync.backup.SupabaseBackupServer
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.postgrest
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Friends on Supabase: every call is one SQL function (supabase/migrations/20261123000002_friends.sql),
 * which checks friendship, blocks and each person's privacy choices on the server.
 */
internal class SupabaseFriendsRepository(private val client: SupabaseClient) : FriendsRepository {

    /** Waits (briefly) until requests carry the sign-in, as the backup does. */
    private val session = SupabaseBackupServer(client)

    override suspend fun overview(today: LocalDate): Result<FriendsOverview, FriendsError> = attempt {
        val friends = call("friends_this_morning", buildJsonObject { put("on_day", today.toString()) })
            .decodeList<FriendMorningRow>()
            .map { it.toDomain() }
        val requests = call("friend_requests_for_me").decodeList<RequestRow>().map { it.toDomain() }
        FriendsOverview(friends, requests)
    }

    override suspend fun find(query: String): Result<List<FoundPerson>, FriendsError> = attempt {
        call("find_people", buildJsonObject { put("query", query.trim()) }).decodeList<PersonRow>().map { it.toDomain() }
    }

    override suspend fun personForInvite(code: String): Result<FoundPerson, FriendsError> {
        val found = attempt {
            call("person_for_invite", buildJsonObject { put("code", code) }).decodeList<PersonRow>().firstOrNull()?.toDomain()
        }
        return when (found) {
            is Result.Success -> found.data?.let { Result.Success(it) } ?: Result.Error(FriendsError.NOT_FOUND)
            is Result.Error -> found
        }
    }

    override suspend fun sendRequest(userId: String): Result<Relation, FriendsError> = attempt {
        relationOf(call("send_friend_request", other(userId)).decodeAs<String>())
    }

    override suspend fun accept(userId: String): EmptyResult<FriendsError> = attempt { call("accept_friend_request", other(userId)); Unit }

    override suspend fun forgetRequest(userId: String): EmptyResult<FriendsError> = attempt { call("forget_friend_request", other(userId)); Unit }

    override suspend fun remove(userId: String): EmptyResult<FriendsError> = attempt { call("remove_friend", other(userId)); Unit }

    override suspend fun block(userId: String): EmptyResult<FriendsError> = attempt { call("block_person", other(userId)); Unit }

    override suspend fun myInviteCode(): Result<String, FriendsError> {
        val code = attempt { call("my_invite_code").decodeAs<String?>() }
        return when (code) {
            // No profile yet, so no code yet.
            is Result.Success -> code.data?.let { Result.Success(it) } ?: Result.Error(FriendsError.NOT_SIGNED_IN)
            is Result.Error -> code
        }
    }

    private fun other(userId: String) = buildJsonObject { put("other", userId) }

    private suspend fun call(function: String, parameters: JsonObject? = null) =
        if (parameters == null) client.postgrest.rpc(function) else client.postgrest.rpc(function, parameters)

    private suspend fun <T> attempt(block: suspend () -> T): Result<T, FriendsError> = try {
        when (session.ready()) {
            ServerReady.YES -> Result.Success(block())
            // In front of the person: a sign-in still loading after the wait means no connection.
            ServerReady.LATER, ServerReady.NO_INTERNET -> Result.Error(FriendsError.NO_INTERNET)
            ServerReady.SIGNED_OUT -> Result.Error(FriendsError.NOT_SIGNED_IN)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.Error(
            when (e.toAccountError()) {
                AccountError.NO_INTERNET -> FriendsError.NO_INTERNET
                AccountError.NOT_SIGNED_IN -> FriendsError.NOT_SIGNED_IN
                else -> FriendsError.UNKNOWN
            },
        )
    }
}
