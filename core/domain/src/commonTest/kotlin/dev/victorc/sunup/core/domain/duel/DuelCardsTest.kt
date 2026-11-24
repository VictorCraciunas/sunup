package dev.victorc.sunup.core.domain.duel

import assertk.assertThat
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import dev.victorc.sunup.core.domain.learning.CardContent
import dev.victorc.sunup.core.domain.learning.GeoRegion
import kotlin.test.Test

/** A friend's card comes from another phone: one that can't be played must never reach the morning. */
class DuelCardsTest {

    @Test
    fun goodCardsArePlayable() {
        listOf(
            CardContent.PickMeaning("la almohada", listOf("pillow", "yawn"), 1),
            CardContent.TrueFalse("2 is even", true, null),
            CardContent.QuickMath("7 × 8", listOf(54, 56), 1),
            CardContent.FillTheGap("Me gusta ___", null, listOf("madrugar", "dormir"), 0, "madrugar"),
            CardContent.FindOnMap("PT", "Portugal", GeoRegion.EUROPE),
            CardContent.NameOnMap("PT", "Portugal", GeoRegion.EUROPE, listOf("Portugal", "Spain"), listOf("PT", "ES"), 0),
            CardContent.TypeIt("yawn", listOf("bostezo"), emptyList()),
            CardContent.MatchPairs(listOf("uno", "dos"), listOf("one", "two"), listOf(1, 0)),
        ).forEach { assertThat(DuelCards.isPlayable(it)).isTrue() }
    }

    @Test
    fun brokenCardsAreNot() {
        listOf(
            CardContent.PickMeaning("la almohada", listOf("pillow", "yawn"), 7),
            CardContent.PickMeaning(" ", listOf("pillow", "yawn"), 0),
            CardContent.TrueFalse("", true, null),
            CardContent.QuickMath("7 × 8", emptyList(), 0),
            CardContent.FillTheGap("Me gusta ___", null, listOf("madrugar"), 3, "madrugar"),
            CardContent.FindOnMap("", "Portugal", GeoRegion.EUROPE),
            CardContent.NameOnMap("PT", "Portugal", GeoRegion.EUROPE, listOf("Portugal", "Spain"), listOf("PT"), 0),
            CardContent.TypeIt("yawn", emptyList(), emptyList()),
            CardContent.MatchPairs(listOf("uno", "dos"), listOf("one"), listOf(0)),
            CardContent.MatchPairs(listOf("uno", "dos"), listOf("one", "two"), listOf(0, 0)),
        ).forEach { assertThat(DuelCards.isPlayable(it)).isFalse() }
    }
}
