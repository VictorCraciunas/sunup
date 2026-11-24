package dev.victorc.sunup.core.sync.duel

import dev.victorc.sunup.core.database.duel.DuelCardJson
import dev.victorc.sunup.core.domain.EmptyResult
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.account.AccountError
import dev.victorc.sunup.core.domain.duel.AnswerOutcome
import dev.victorc.sunup.core.domain.duel.Duel
import dev.victorc.sunup.core.domain.duel.DuelCard
import dev.victorc.sunup.core.domain.duel.DuelPlay
import dev.victorc.sunup.core.domain.duel.DuelRepository
import dev.victorc.sunup.core.domain.duel.SendOutcome
import dev.victorc.sunup.core.domain.duel.SentDuel
import dev.victorc.sunup.core.domain.friends.FriendsError
import dev.victorc.sunup.core.sync.account.toAccountError
import dev.victorc.sunup.core.sync.backup.ServerReady
import dev.victorc.sunup.core.sync.backup.SupabaseBackupServer
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.postgrest
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * Duels on Supabase: every call is one SQL function (supabase/migrations/20261124000001_duels.sql),
 * which checks friendship, blocks, one duel per morning and what each side may see.
 */
internal class SupabaseDuelRepository(private val client: SupabaseClient) : DuelRepository {

    /** Waits (briefly) until requests carry the sign-in, as the backup does. */
    private val session = SupabaseBackupServer(client)

    override suspend fun send(friendId: String, day: LocalDate, deckName: String, cards: List<DuelCard>): Result<SentDuel, FriendsError> =
        attempt {
            val parameters = buildJsonObject {
                put("to_friend", friendId)
                put("on_day", day.toString())
                put("deck", deckName)
                // The server's copy: what each card shows, never which of the challenger's cards it is.
                put("chosen_cards", Json.parseToJsonElement(DuelCardJson.encode(cards, withNotes = false)))
            }
            val row = call("send_duel", parameters).decodeList<SentRow>().single()
            SentDuel(
                duelId = row.newDuel,
                outcome = when (row.outcome) {
                    "ACCEPTED" -> SendOutcome.ACCEPTED
                    "BUSY" -> SendOutcome.BUSY
                    else -> SendOutcome.SENT
                },
            )
        }

    override suspend fun duels(fromDay: LocalDate): Result<List<Duel>, FriendsError> = attempt {
        call("my_duels", buildJsonObject { put("from_day", fromDay.toString()) }).decodeList<DuelRow>().mapNotNull { it.toDomain() }
    }

    override suspend fun answer(duelId: String, accept: Boolean): Result<AnswerOutcome, FriendsError> = attempt {
        val text = call(
            "answer_duel",
            buildJsonObject {
                put("the_duel", duelId)
                put("accept", accept)
            },
        ).decodeAs<String>()
        AnswerOutcome.entries.firstOrNull { it.name == text } ?: AnswerOutcome.GONE
    }

    override suspend fun cancel(duelId: String): EmptyResult<FriendsError> = attempt { call("cancel_duel", duel(duelId)); Unit }

    override suspend fun setAlwaysAccept(userId: String, on: Boolean): EmptyResult<FriendsError> = attempt {
        call(
            "set_always_accept",
            buildJsonObject {
                put("other", userId)
                put("turn_on", on)
            },
        )
        Unit
    }

    override suspend fun recordPlay(duelId: String, play: DuelPlay): EmptyResult<FriendsError> = attempt {
        call(
            "record_duel_play",
            buildJsonObject {
                put("the_duel", duelId)
                put("right_answers", play.right)
                // The server keeps an hour at most (the alarm rings for 15 minutes).
                put("took_millis", play.millis.coerceIn(0, MAX_MILLIS))
                put("woke_at", play.upAt?.toString())
                putJsonArray("each_card") { play.perCard.forEach { add(it) } }
            },
        )
        Unit
    }

    override suspend fun sendGg(duelId: String): EmptyResult<FriendsError> = attempt { call("send_gg", duel(duelId)); Unit }

    override suspend fun report(duelId: String): EmptyResult<FriendsError> = attempt { call("report_duel", duel(duelId)); Unit }

    override suspend fun markReceived(duelId: String): EmptyResult<FriendsError> = attempt { call("duel_received", duel(duelId)); Unit }

    private fun duel(duelId: String) = buildJsonObject { put("the_duel", duelId) }

    private companion object {
        const val MAX_MILLIS = 3_600_000L
    }

    private suspend fun call(function: String, parameters: JsonObject) = client.postgrest.rpc(function, parameters)

    private suspend fun <T> attempt(block: suspend () -> T): Result<T, FriendsError> = try {
        when (session.ready()) {
            ServerReady.YES -> Result.Success(block())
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
