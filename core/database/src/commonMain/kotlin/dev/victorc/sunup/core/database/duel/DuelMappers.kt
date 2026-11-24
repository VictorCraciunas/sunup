package dev.victorc.sunup.core.database.duel

import dev.victorc.sunup.core.database.entity.DuelEntity
import dev.victorc.sunup.core.domain.duel.LocalDuel
import kotlin.time.Instant
import kotlinx.datetime.LocalDate

fun LocalDuel.toEntity(updatedAt: Long) = DuelEntity(
    id = id,
    epochDay = day.toEpochDays(),
    deckName = deckName,
    opponentName = opponentName,
    iChallenged = iChallenged,
    cardsJson = DuelCardJson.encode(cards, withNotes = true),
    startedAt = startedAt?.toEpochMilliseconds(),
    playJson = play?.let(DuelCardJson::encodePlay),
    playSent = playSent,
    updatedAt = updatedAt,
)

/** Throws when the stored cards can't be read (callers catch it). */
fun DuelEntity.toDomain() = LocalDuel(
    id = id,
    day = LocalDate.fromEpochDays(epochDay),
    deckName = deckName,
    opponentName = opponentName,
    iChallenged = iChallenged,
    cards = DuelCardJson.decode(cardsJson),
    startedAt = startedAt?.let { Instant.fromEpochMilliseconds(it) },
    play = playJson?.let(DuelCardJson::decodePlay),
    playSent = playSent,
)
