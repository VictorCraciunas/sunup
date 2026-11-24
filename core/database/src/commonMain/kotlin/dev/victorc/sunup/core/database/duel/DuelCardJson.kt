package dev.victorc.sunup.core.database.duel

import dev.victorc.sunup.core.domain.duel.DuelCard
import dev.victorc.sunup.core.domain.duel.DuelCards
import dev.victorc.sunup.core.domain.duel.DuelPlay
import dev.victorc.sunup.core.domain.learning.CardContent
import dev.victorc.sunup.core.domain.learning.Game
import dev.victorc.sunup.core.domain.learning.GeoRegion
import kotlin.time.Instant
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * A duel's frozen cards as JSON: on the phone (the duels table) and on the server (`duels.cards`).
 * One flat object per card, tagged by its game; only the fields that game uses are written.
 * [decode] throws on anything it can't read, or a card that can't be played (callers catch it).
 */
object DuelCardJson {
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    fun encode(cards: List<DuelCard>, withNotes: Boolean): String =
        json.encodeToString(ListSerializer(CardJson.serializer()), cards.map { it.toJson(withNotes) })

    fun decode(text: String): List<DuelCard> =
        json.decodeFromString(ListSerializer(CardJson.serializer()), text).map { it.toCard() }

    fun encodePlay(play: DuelPlay): String = json.encodeToString(
        PlayJson.serializer(),
        PlayJson(play.right, play.millis, play.upAt?.toEpochMilliseconds(), play.perCard),
    )

    fun decodePlay(text: String): DuelPlay = json.decodeFromString(PlayJson.serializer(), text).let {
        DuelPlay(it.right, it.millis, it.upAt?.let(Instant::fromEpochMilliseconds), it.perCard)
    }

    @Serializable
    private data class PlayJson(val right: Int, val millis: Long, val upAt: Long? = null, val perCard: List<Boolean>)

    @Serializable
    private data class CardJson(
        val game: String,
        val label: String,
        val noteId: String? = null,
        val prompt: String? = null,
        val options: List<String>? = null,
        val numbers: List<Int>? = null,
        val correctIndex: Int? = null,
        val statement: String? = null,
        val isTrue: Boolean? = null,
        val explanation: String? = null,
        val question: String? = null,
        val sentence: String? = null,
        val translation: String? = null,
        val word: String? = null,
        val countryId: String? = null,
        val countryName: String? = null,
        val region: String? = null,
        val optionIds: List<String>? = null,
        val answers: List<String>? = null,
        val letters: List<String>? = null,
        val prompts: List<String>? = null,
        val answerOrder: List<Int>? = null,
    )

    private fun DuelCard.toJson(withNotes: Boolean): CardJson {
        val base = CardJson(game = content.game.name, label = label, noteId = if (withNotes) noteId else null)
        return when (val c = content) {
            is CardContent.PickMeaning -> base.copy(prompt = c.prompt, options = c.options, correctIndex = c.correctIndex)
            is CardContent.TrueFalse -> base.copy(statement = c.statement, isTrue = c.isTrue, explanation = c.explanation)
            is CardContent.QuickMath -> base.copy(question = c.question, numbers = c.options, correctIndex = c.correctIndex)
            is CardContent.FillTheGap -> base.copy(
                sentence = c.sentence, translation = c.translation, options = c.options, correctIndex = c.correctIndex, word = c.word,
            )
            is CardContent.FindOnMap -> base.copy(countryId = c.countryId, countryName = c.countryName, region = c.region.name)
            is CardContent.NameOnMap -> base.copy(
                countryId = c.countryId,
                countryName = c.countryName,
                region = c.region.name,
                options = c.options,
                optionIds = c.optionIds,
                correctIndex = c.correctIndex,
            )
            is CardContent.TypeIt -> base.copy(prompt = c.prompt, answers = c.answers, letters = c.letters)
            is CardContent.MatchPairs -> base.copy(prompts = c.prompts, answers = c.answers, answerOrder = c.answerOrder)
        }
    }

    private fun CardJson.toCard(): DuelCard {
        val content: CardContent = when (Game.valueOf(game)) {
            Game.PICK_MEANING -> CardContent.PickMeaning(need(prompt), need(options), need(correctIndex))
            Game.TRUE_FALSE -> CardContent.TrueFalse(need(statement), need(isTrue), explanation)
            Game.QUICK_MATH -> CardContent.QuickMath(need(question), need(numbers), need(correctIndex))
            Game.FILL_THE_GAP -> CardContent.FillTheGap(need(sentence), translation, need(options), need(correctIndex), need(word))
            Game.FIND_ON_MAP -> CardContent.FindOnMap(need(countryId), need(countryName), GeoRegion.valueOf(need(region)))
            Game.NAME_ON_MAP -> CardContent.NameOnMap(
                need(countryId), need(countryName), GeoRegion.valueOf(need(region)), need(options), need(optionIds), need(correctIndex),
            )
            Game.TYPE_IT -> CardContent.TypeIt(need(prompt), need(answers), letters.orEmpty())
            Game.MATCH_PAIRS -> CardContent.MatchPairs(need(prompts), need(answers), need(answerOrder))
            else -> throw IllegalArgumentException("A duel can't hold a $game card")
        }
        require(DuelCards.isPlayable(content)) { "A duel card that can't be played" }
        return DuelCard(content, label, noteId)
    }

    private fun <T : Any> need(value: T?): T = requireNotNull(value) { "A duel card is missing a field" }
}
