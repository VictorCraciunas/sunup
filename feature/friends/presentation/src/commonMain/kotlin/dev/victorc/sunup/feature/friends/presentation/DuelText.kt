package dev.victorc.sunup.feature.friends.presentation

import dev.victorc.sunup.core.domain.duel.DuelOutcome
import dev.victorc.sunup.core.domain.learning.CardContent
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate

/** What a duel card asks, shown without its answer (the Incoming challenge screen, the result). */
internal fun CardContent.question(): String = when (this) {
    is CardContent.PickMeaning -> prompt
    is CardContent.TrueFalse -> statement
    is CardContent.QuickMath -> question
    is CardContent.FillTheGap -> sentence
    is CardContent.TypeIt -> prompt
    is CardContent.MatchPairs -> "Match ${prompts.size} pairs"
    is CardContent.FindOnMap -> "Find $countryName on the map"
    is CardContent.NameOnMap -> "Which country is this? (${region.title})"
}

/** The right answer, for the result once both have played. */
internal fun CardContent.answer(): String = when (this) {
    is CardContent.PickMeaning -> options.getOrElse(correctIndex) { "" }
    is CardContent.TrueFalse -> if (isTrue) "True" else "False"
    is CardContent.QuickMath -> options.getOrNull(correctIndex)?.toString().orEmpty()
    is CardContent.FillTheGap -> word
    is CardContent.TypeIt -> answers.firstOrNull().orEmpty()
    is CardContent.MatchPairs -> prompts.zip(answers).joinToString(", ") { (p, a) -> "$p = $a" }
    is CardContent.FindOnMap -> countryName
    is CardContent.NameOnMap -> countryName
}

/** "You won", "Andrei won", "A draw"… for the result's headline. */
internal fun DuelOutcome.headline(name: String, iChallenged: Boolean, theyPlayed: Boolean): String = when (this) {
    DuelOutcome.WON -> if (theyPlayed) "You won" else "You won · $name didn't play"
    DuelOutcome.LOST -> if (theyPlayed) "$name won" else "$name won · you didn't play"
    DuelOutcome.DRAW -> "A draw"
    DuelOutcome.NOT_ACCEPTED -> if (iChallenged) "$name didn't accept" else "You didn't accept"
    DuelOutcome.NOBODY_PLAYED -> "Nobody played"
    DuelOutcome.WAITING -> "Waiting for $name"
}

internal fun LocalDate.weekdayName(): String = when (dayOfWeek) {
    DayOfWeek.MONDAY -> "Monday"
    DayOfWeek.TUESDAY -> "Tuesday"
    DayOfWeek.WEDNESDAY -> "Wednesday"
    DayOfWeek.THURSDAY -> "Thursday"
    DayOfWeek.FRIDAY -> "Friday"
    DayOfWeek.SATURDAY -> "Saturday"
    else -> "Sunday"
}

/** "07:00". */
internal fun kotlinx.datetime.LocalTime.text(): String =
    "${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}"
