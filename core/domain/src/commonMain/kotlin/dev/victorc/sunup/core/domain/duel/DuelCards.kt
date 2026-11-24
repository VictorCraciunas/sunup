package dev.victorc.sunup.core.domain.duel

import dev.victorc.sunup.core.domain.learning.CardContent

/**
 * A friend's duel card comes from another phone. Before it can stop an alarm it must be one the
 * morning screen can show and solve: a right answer among the choices, answers to type, pairs
 * that match. Anything else is refused, and the usual cards stop the alarm.
 */
object DuelCards {

    fun isPlayable(card: CardContent): Boolean = when (card) {
        is CardContent.PickMeaning -> card.prompt.isNotBlank() && choices(card.options, card.correctIndex)
        is CardContent.TrueFalse -> card.statement.isNotBlank()
        is CardContent.QuickMath -> card.question.isNotBlank() && card.options.size >= 2 && card.correctIndex in card.options.indices
        is CardContent.FillTheGap -> card.sentence.isNotBlank() && choices(card.options, card.correctIndex)
        is CardContent.FindOnMap -> card.countryId.isNotBlank() && card.countryName.isNotBlank()
        is CardContent.NameOnMap -> card.countryId.isNotBlank() &&
            choices(card.options, card.correctIndex) && card.optionIds.size == card.options.size
        is CardContent.TypeIt -> card.prompt.isNotBlank() && card.answers.isNotEmpty() && card.answers.all { it.isNotBlank() }
        is CardContent.MatchPairs -> card.prompts.isNotEmpty() &&
            card.prompts.size == card.answers.size &&
            card.answerOrder.sorted() == card.prompts.indices.toList() &&
            (card.prompts + card.answers).all { it.isNotBlank() }
    }

    private fun choices(options: List<String>, correct: Int) =
        options.size >= 2 && correct in options.indices && options.all { it.isNotBlank() }
}
