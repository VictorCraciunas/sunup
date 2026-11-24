package dev.victorc.sunup.core.domain.duel

import dev.victorc.sunup.core.domain.friends.Person
import dev.victorc.sunup.core.domain.learning.CardContent
import kotlin.time.Instant
import kotlinx.datetime.LocalDate

/**
 * One of a duel's 3 cards, frozen when the challenge is sent: exactly what it shows (question,
 * choices, right answer, map and game). [noteId] only on the challenger's own copy, so their
 * progress on that card moves; the friend's copy has none (the card isn't theirs).
 */
data class DuelCard(val content: CardContent, val label: String, val noteId: String? = null)

/**
 * How someone played a duel: cards right on the first try, the time from the first card shown
 * to the last answer, when they were up (null after Emergency stop) and which cards were right.
 */
data class DuelPlay(val right: Int, val millis: Long, val upAt: Instant?, val perCard: List<Boolean>)

/** As the caller may see it: a challenge declined by the friend reads WAITING to the challenger until the day is over. */
enum class DuelStatus { WAITING, ACCEPTED, DECLINED }

/** A duel from the server, from the caller's side. */
data class Duel(
    val id: String,
    val opponent: Person,
    val iChallenged: Boolean,
    /** The morning, as a calendar date: each plays it on their own clock. */
    val day: LocalDate,
    val deckName: String,
    val cards: List<DuelCard>,
    val status: DuelStatus,
    val mine: DuelPlay?,
    /** Only once I've played, or the day is over. */
    val theirs: DuelPlay?,
    val ggFromThem: Boolean,
    val ggSent: Boolean,
    /** Whether I accept challenges from them by myself. */
    val alwaysAccept: Boolean,
    /** The friend's phone has the cards (accepted on it, or fetched when it opened). Without them, nothing counts. */
    val friendHasCards: Boolean = true,
)

/** The phone's copy of a duel it will play. [startedAt]: its first card was shown, so it's used up. */
data class LocalDuel(
    val id: String,
    val day: LocalDate,
    val deckName: String,
    val opponentName: String,
    val iChallenged: Boolean,
    val cards: List<DuelCard>,
    val startedAt: Instant? = null,
    val play: DuelPlay? = null,
    val playSent: Boolean = false,
)

enum class SendOutcome {
    SENT,

    /** The friend accepts by themselves ("Ask me the night before" off, or "Always accept"). */
    ACCEPTED,

    /** Your morning is already taken by another duel: nothing was sent. */
    BUSY,
}

data class SentDuel(val duelId: String?, val outcome: SendOutcome)

enum class AnswerOutcome {
    ACCEPTED,
    DECLINED,

    /** Already dueling that morning. */
    BUSY,

    /** Cancelled, over, or not there anymore. */
    GONE,
}

enum class DuelOutcome {
    /** Not decided yet: someone can still play. */
    WAITING,
    WON,
    LOST,
    DRAW,

    /** The friend never accepted: nothing counts. */
    NOT_ACCEPTED,
    NOBODY_PLAYED,
}
