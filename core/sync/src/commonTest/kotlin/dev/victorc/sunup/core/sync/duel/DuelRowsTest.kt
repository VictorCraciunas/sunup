package dev.victorc.sunup.core.sync.duel

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import dev.victorc.sunup.core.domain.account.AvatarColor
import dev.victorc.sunup.core.domain.duel.DuelPlay
import dev.victorc.sunup.core.domain.duel.DuelStatus
import dev.victorc.sunup.core.domain.learning.CardContent
import kotlin.test.Test
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** my_duels' answer, read the way the app reads it. */
class DuelRowsTest {

    private val json = Json { ignoreUnknownKeys = true }

    private val cards = (1..3).joinToString(",", "[", "]") {
        """{"game":"QUICK_MATH","label":"Duel","question":"$it + 1","numbers":[1,2,3,4],"correctIndex":0}"""
    }

    private fun row(status: String = "ACCEPTED", cards: String = this.cards) = """
        [{"duel_id":"d1","opponent_id":"u2","opponent_name":"Andrei","opponent_username":"andrei","opponent_color":"SKY",
          "i_challenged":true,"day":"2026-11-26","deck_name":"Spanish","cards":$cards,"status":"$status",
          "my_play":{"right":3,"millis":41000,"up_at":"2026-11-26T07:00:41.5+00:00","per_card":[true,true,true]},
          "their_play":null,"gg_from_them":false,"gg_sent":true,"always_accept":false,"friend_has_cards":false}]
    """.trimIndent()

    private fun decode(text: String) = json.decodeFromString(ListSerializer(DuelRow.serializer()), text).single().toDomain()

    @Test
    fun aDuelDecodes() {
        val duel = decode(row())
        assertThat(duel).isNotNull()
        duel!!
        assertThat(duel.opponent.name).isEqualTo("Andrei")
        assertThat(duel.opponent.color).isEqualTo(AvatarColor.SKY)
        assertThat(duel.day).isEqualTo(LocalDate(2026, 11, 26))
        assertThat(duel.cards.size).isEqualTo(3)
        assertThat(duel.cards.first().content).isEqualTo(CardContent.QuickMath("1 + 1", listOf(1, 2, 3, 4), 0))
        assertThat(duel.status).isEqualTo(DuelStatus.ACCEPTED)
        assertThat(duel.mine).isEqualTo(DuelPlay(3, 41_000, Instant.parse("2026-11-26T07:00:41.5Z"), listOf(true, true, true)))
        assertThat(duel.theirs).isNull()
        assertThat(duel.ggSent).isEqualTo(true)
        assertThat(duel.friendHasCards).isEqualTo(false)
    }

    @Test
    fun sentReadsAsWaiting() {
        assertThat(decode(row(status = "SENT"))?.status).isEqualTo(DuelStatus.WAITING)
        assertThat(decode(row(status = "DECLINED"))?.status).isEqualTo(DuelStatus.DECLINED)
    }

    @Test
    fun badCardsGiveNull() {
        assertThat(decode(row(cards = """[{"game":"PICK_MEANING","label":"x"}]"""))).isNull()
    }
}
