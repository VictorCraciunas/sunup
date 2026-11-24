package dev.victorc.sunup.core.database.duel

import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import dev.victorc.sunup.core.domain.duel.DuelCard
import dev.victorc.sunup.core.domain.duel.DuelPlay
import dev.victorc.sunup.core.domain.duel.LocalDuel
import dev.victorc.sunup.core.domain.learning.CardContent
import dev.victorc.sunup.core.domain.learning.GeoRegion
import kotlin.test.Test
import kotlin.time.Instant
import kotlinx.datetime.LocalDate

class DuelCardJsonTest {

    private val everyType = listOf(
        DuelCard(CardContent.PickMeaning("la almohada", listOf("pillow", "yawn", "bed", "dream"), 0), "Spanish", "n1"),
        DuelCard(CardContent.TrueFalse("Lisbon is the capital of Portugal", true, "Since 1255"), "Trivia", "n2"),
        DuelCard(CardContent.TrueFalse("2 is odd", false, null), "Trivia"),
        DuelCard(CardContent.QuickMath("7 × 8", listOf(54, 56, 58, 64), 1), "Quick math"),
        DuelCard(CardContent.FillTheGap("Me gusta ___ temprano", "I like to get up early", listOf("madrugar", "dormir", "comer", "ir"), 0, "madrugar"), "Spanish", "n3"),
        DuelCard(CardContent.FindOnMap("PT", "Portugal", GeoRegion.EUROPE), "Europe · find it on the map", "n4"),
        DuelCard(
            CardContent.NameOnMap("XK", "Kosovo", GeoRegion.EUROPE, listOf("Kosovo", "Serbia", "Albania", "North Macedonia"), listOf("XK", "RS", "AL", "MK"), 0),
            "Europe · name the country",
        ),
        DuelCard(CardContent.TypeIt("yawn", listOf("el bostezo", "bostezo"), listOf("á", "ñ")), "Spanish", "n5"),
        DuelCard(CardContent.MatchPairs(listOf("uno", "dos"), listOf("one", "two"), listOf(1, 0)), "Spanish", "n6"),
    )

    @Test
    fun everyCardTypeComesBack() {
        assertThat(DuelCardJson.decode(DuelCardJson.encode(everyType, withNotes = true))).isEqualTo(everyType)
    }

    @Test
    fun withoutNotesDropsNoteIds() {
        val back = DuelCardJson.decode(DuelCardJson.encode(everyType, withNotes = false))
        assertThat(back.map { it.noteId }.toSet()).isEqualTo(setOf<String?>(null))
        assertThat(back.map { it.content }).isEqualTo(everyType.map { it.content })
    }

    @Test
    fun badTextThrows() {
        assertFailure { DuelCardJson.decode("not json") }
        assertFailure { DuelCardJson.decode("[{\"game\":\"PICK_MEANING\",\"label\":\"x\"}]") }
    }

    @Test
    fun aCardThatCantBePlayedIsRefused() {
        val broken = listOf(DuelCard(CardContent.PickMeaning("la almohada", listOf("pillow", "yawn"), 7), "Spanish"))
        assertFailure { DuelCardJson.decode(DuelCardJson.encode(broken, withNotes = false)) }
    }

    @Test
    fun aLocalDuelComesBackFromItsRow() {
        val duel = LocalDuel(
            id = "d1",
            day = LocalDate(2026, 11, 26),
            deckName = "Spanish",
            opponentName = "Andrei",
            iChallenged = true,
            cards = everyType.take(3),
            startedAt = Instant.parse("2026-11-26T07:00:05Z"),
            play = DuelPlay(2, 41_000, Instant.parse("2026-11-26T07:00:46Z"), listOf(true, false, true)),
            playSent = false,
        )
        assertThat(duel.toEntity(updatedAt = 5).toDomain()).isEqualTo(duel)
        val fresh = duel.copy(startedAt = null, play = null)
        assertThat(fresh.toEntity(updatedAt = 5).toDomain().play).isNull()
    }
}
