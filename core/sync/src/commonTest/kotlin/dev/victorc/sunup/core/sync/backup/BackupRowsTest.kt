package dev.victorc.sunup.core.sync.backup

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import dev.victorc.sunup.core.database.entity.AlarmEntity
import dev.victorc.sunup.core.database.entity.DeckEntity
import dev.victorc.sunup.core.database.entity.NoteEntity
import dev.victorc.sunup.core.database.entity.ReviewLogEntity
import dev.victorc.sunup.core.database.entity.ReviewStateEntity
import dev.victorc.sunup.core.database.entity.WakeSessionEntity
import kotlin.test.Test
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonObject

class BackupRowsTest {

    private val deck = DeckEntity(
        id = "d1", name = "Spanish", kind = "LANGUAGE", targetLanguage = "es", nativeLanguage = "en",
        bothDirections = true, newCardsPerDay = 5, allowedGames = "PICK_MEANING,TYPE_ANSWER",
        examEpochDay = null, builtInPackId = null, createdAt = 1, updatedAt = 2, deletedAt = 3,
    )

    private val note = NoteEntity(
        id = "n1", deckId = "d1", type = "WORD", front = "hola", back = "hello", acceptedAnswers = "[\"hi\"]",
        example = null, exampleTranslation = null, hint = "greeting", explanation = null, wrongAnswers = "[]",
        game = "MATCH_PAIRS", isTrue = null, pairs = "[[\"a\",\"b\"]]", createdAt = 1, updatedAt = 2, deletedAt = null,
    )

    @Test
    fun aDeckKeepsEveryValue() {
        assertThat(deck.toRow()).isEqualTo(
            DeckRow("d1", "Spanish", "LANGUAGE", "es", "en", true, 5, "PICK_MEANING,TYPE_ANSWER", null, null, 1, 2, 3),
        )
    }

    @Test
    fun aCardKeepsEveryValue() {
        assertThat(note.toRow()).isEqualTo(
            NoteRow("n1", "d1", "WORD", "hola", "hello", "[\"hi\"]", null, null, "greeting", null, "[]", "MATCH_PAIRS", null, "[[\"a\",\"b\"]]", 1, 2, null),
        )
        assertThat(note.copy(isTrue = false).toRow().isTrue).isEqualTo(false)
    }

    @Test
    fun progressKeepsEveryValue() {
        val state = ReviewStateEntity(noteId = "n1", direction = "FORWARD", step = 2, level = "NONE", dueEpochDay = null, reviews = 3, lapses = 1, updatedAt = 9, deletedAt = null)
        assertThat(state.toRow()).isEqualTo(ReviewStateRow("n1", "FORWARD", 2, "NONE", null, 3, 1, 9, null))
    }

    @Test
    fun anAnswerKeepsEveryValue() {
        val entry = ReviewLogEntity(id = "l1", noteId = "n1", direction = "FORWARD", game = "PICK_MEANING", grade = "GOOD", context = "MORNING", reviewedAt = 7, durationMillis = null, updatedAt = 7, deletedAt = null)
        assertThat(entry.toRow()).isEqualTo(ReviewLogRow("l1", "n1", "FORWARD", "PICK_MEANING", "GOOD", "MORNING", 7, null, 7, null))
    }

    @Test
    fun aMorningKeepsEveryValue() {
        val session = WakeSessionEntity(id = "w1", alarmId = "a1", epochDay = 20_000, rangAt = 5, outcome = "UP", upAt = 6, silencingCards = 1, bonusCards = 2, updatedAt = 6, deletedAt = null)
        assertThat(session.toRow()).isEqualTo(WakeSessionRow("w1", "a1", 20_000, 5, "UP", 6, 1, 2, 6, null))
    }

    @Test
    fun anAlarmKeepsEveryValue() {
        val alarm = AlarmEntity(id = "a1", minuteOfDay = 420, repeatDays = 31, enabled = true, label = "Work", deckId = null, mode = "ONE_CARD", preAlarm = false, createdAt = 1, updatedAt = 2, deletedAt = 3)
        assertThat(alarm.toRow()).isEqualTo(AlarmRow("a1", 420, 31, true, "Work", null, "ONE_CARD", false, 1, 2, 3))
    }

    @Test
    fun rowsUseTheServersColumnNames() {
        val json = sent(deck.toRow())
        assertThat(json.keys.toList()).containsExactly(
            "id", "name", "kind", "target_language", "native_language", "both_directions", "new_cards_per_day",
            "allowed_games", "exam_epoch_day", "built_in_pack_id", "created_at", "updated_at", "deleted_at",
        )
    }

    @Test
    fun anEmptyValueIsSentAsNullNotLeftOut() {
        // Every row of one request must carry the same keys, and a value cleared on the phone
        // must be cleared on the server too.
        val json = sent(note.toRow())
        assertThat(json.getValue("example")).isEqualTo(JsonNull)
        assertThat(json.getValue("is_true")).isEqualTo(JsonNull)
        assertThat(json.getValue("deleted_at")).isEqualTo(JsonNull)
        assertThat(json.keys).isEqualTo(sent(note.copy(example = "x", isTrue = true, deletedAt = 5).toRow()).keys)
    }

    @Test
    fun batchesOf500() {
        assertThat((1..1_201).toList().batches().map { it.size }).containsExactly(500, 500, 201)
        assertThat((1..500).toList().batches().map { it.size }).containsExactly(500)
        assertThat(emptyList<Int>().batches()).isEmpty()
    }

    /** As supabase-kt writes it: its default Json only sets ignoreUnknownKeys. */
    private inline fun <reified T> sent(row: T) = Json { ignoreUnknownKeys = true }.encodeToJsonElement(kotlinx.serialization.serializer<T>(), row).jsonObject
}
