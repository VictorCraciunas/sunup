package dev.victorc.sunup.core.sync.duel

import dev.victorc.sunup.core.database.duel.DuelCardJson
import dev.victorc.sunup.core.domain.account.AvatarColor
import dev.victorc.sunup.core.domain.duel.Duel
import dev.victorc.sunup.core.domain.duel.DuelPlay
import dev.victorc.sunup.core.domain.duel.DuelStatus
import dev.victorc.sunup.core.domain.friends.Person
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

// What the SQL functions in supabase/migrations/20261124000001_duels.sql answer.

/** my_duels. */
@Serializable
internal data class DuelRow(
    @SerialName("duel_id") val duelId: String,
    @SerialName("opponent_id") val opponentId: String,
    @SerialName("opponent_name") val opponentName: String,
    @SerialName("opponent_username") val opponentUsername: String,
    @SerialName("opponent_color") val opponentColor: String,
    @SerialName("i_challenged") val iChallenged: Boolean,
    val day: String,
    @SerialName("deck_name") val deckName: String,
    val cards: JsonElement,
    val status: String,
    @SerialName("my_play") val myPlay: PlayRow? = null,
    @SerialName("their_play") val theirPlay: PlayRow? = null,
    @SerialName("gg_from_them") val ggFromThem: Boolean = false,
    @SerialName("gg_sent") val ggSent: Boolean = false,
    @SerialName("always_accept") val alwaysAccept: Boolean = false,
    @SerialName("friend_has_cards") val friendHasCards: Boolean = true,
)

@Serializable
internal data class PlayRow(
    val right: Int,
    val millis: Long,
    @SerialName("up_at") val upAt: String? = null,
    @SerialName("per_card") val perCard: List<Boolean>,
)

/** send_duel. */
@Serializable
internal data class SentRow(
    @SerialName("new_duel") val newDuel: String? = null,
    val outcome: String,
)

/** Null when the cards can't be read (a newer app's card, say): that duel is left out. */
internal fun DuelRow.toDomain(): Duel? {
    val frozen = runCatching { DuelCardJson.decode(cards.toString()) }.getOrNull() ?: return null
    return Duel(
        id = duelId,
        opponent = Person(
            opponentId,
            opponentName,
            opponentUsername,
            AvatarColor.entries.firstOrNull { it.name == opponentColor } ?: AvatarColor.SUN,
        ),
        iChallenged = iChallenged,
        day = LocalDate.parse(day),
        deckName = deckName,
        cards = frozen,
        status = when (status) {
            "ACCEPTED" -> DuelStatus.ACCEPTED
            "DECLINED" -> DuelStatus.DECLINED
            else -> DuelStatus.WAITING
        },
        mine = myPlay?.toDomain(),
        theirs = theirPlay?.toDomain(),
        ggFromThem = ggFromThem,
        ggSent = ggSent,
        alwaysAccept = alwaysAccept,
        friendHasCards = friendHasCards,
    )
}

private fun PlayRow.toDomain() = DuelPlay(
    right = right,
    millis = millis,
    upAt = upAt?.let { runCatching { Instant.parse(it) }.getOrNull() },
    perCard = perCard,
)
