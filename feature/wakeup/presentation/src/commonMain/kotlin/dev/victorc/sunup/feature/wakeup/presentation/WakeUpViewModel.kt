package dev.victorc.sunup.feature.wakeup.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.victorc.sunup.core.alarm.AlarmScheduler
import dev.victorc.sunup.core.domain.duel.DuelSync
import dev.victorc.sunup.core.domain.duel.LocalDuelRepository
import dev.victorc.sunup.core.domain.learning.AnswerCheck
import dev.victorc.sunup.core.domain.learning.AnswerMatcher
import dev.victorc.sunup.core.domain.learning.CardContent
import dev.victorc.sunup.core.domain.learning.CloseReason
import dev.victorc.sunup.core.domain.learning.Grade
import dev.victorc.sunup.core.domain.learning.ReviewContext
import dev.victorc.sunup.core.domain.learning.ReviewRecord
import dev.victorc.sunup.core.domain.learning.ReviewRepository
import dev.victorc.sunup.core.domain.learning.SpacedRepetition
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.geo.GeoAtlasSource
import dev.victorc.sunup.core.domain.morning.CalendarSource
import dev.victorc.sunup.core.domain.morning.MorningInfoSettings
import dev.victorc.sunup.core.domain.morning.WeatherCondition
import dev.victorc.sunup.core.domain.morning.WeatherSource
import dev.victorc.sunup.core.domain.morning.WeatherToday
import dev.victorc.sunup.core.domain.settings.AppSettingsRepository
import dev.victorc.sunup.core.domain.wakeup.Streaks
import dev.victorc.sunup.core.domain.wakeup.TEST_ALARM_ID
import dev.victorc.sunup.core.domain.wakeup.WakeAlarm
import dev.victorc.sunup.core.domain.wakeup.WakeAlarmRepository
import dev.victorc.sunup.core.domain.wakeup.WakeMode
import dev.victorc.sunup.core.domain.wakeup.WakeOutcome
import dev.victorc.sunup.core.domain.wakeup.WakeSession
import dev.victorc.sunup.core.domain.wakeup.WakeSessionRepository
import dev.victorc.sunup.core.domain.friends.SunriseSharing
import dev.victorc.sunup.feature.wakeup.domain.DuelPlayTracker
import dev.victorc.sunup.feature.wakeup.domain.MorningCard
import dev.victorc.sunup.feature.wakeup.domain.WakePlan
import dev.victorc.sunup.feature.wakeup.domain.WakeSessionPlanner
import dev.victorc.sunup.feature.wakeup.domain.gradeFor
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

class WakeUpViewModel(
    private val alarmId: String,
    private val planner: WakeSessionPlanner,
    private val alarms: WakeAlarmRepository,
    private val reviews: ReviewRepository,
    private val sessions: WakeSessionRepository,
    private val settings: AppSettingsRepository,
    private val weather: WeatherSource,
    private val calendar: CalendarSource,
    private val scheduler: AlarmScheduler,
    private val atlasSource: GeoAtlasSource,
    private val clock: Clock,
    /**
     * Friends' "Up at 06:41" note. Lazy: nothing of the account is touched while the alarm rings,
     * only once the morning ended with the person up.
     */
    private val sunrises: Lazy<SunriseSharing>,
    /** The duels this phone will play (the database, like the cards). */
    private val duels: LocalDuelRepository,
    /** Sends the duel's play once the alarm is off. Lazy, like [sunrises]. */
    private val duelSync: Lazy<DuelSync>,
    private val timeZone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) : ViewModel() {

    private val _state = MutableStateFlow(WakeUpState())
    val state: StateFlow<WakeUpState> = _state.asStateFlow()

    private val _events = Channel<WakeUpEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    private var plan: WakePlan? = null
    private var cards: List<MorningCard> = emptyList()
    private var shownAt: Instant = clock.now()

    /** Trying the games (test bench) or an alarm's morning (Home): no alarm, no wake-up check, nothing saved. */
    private val isPreview = alarmId == PREVIEW_ALARM_ID || alarmId.startsWith(PREVIEW_ALARM_PREFIX)

    /** Home's preview: the alarm whose morning to play. */
    private val previewedAlarmId = if (alarmId.startsWith(PREVIEW_ALARM_PREFIX)) alarmId.removePrefix(PREVIEW_ALARM_PREFIX) else null

    // Wake-up check: after the alarm stops, a soft re-ring is always scheduled 60 s ahead.
    // Every touch on this screen pushes it back. If the user leaves Sunup, the alarm engine
    // decides when it fires: busy in another app means awake for now (look again in a minute,
    // until checkUntil); screen off or locked means maybe asleep again, so it rings.
    private val isFollowUpRing = alarmId.endsWith(WAKE_CHECK_SUFFIX)
    private val followUpId = if (isFollowUpRing) alarmId else "$alarmId$WAKE_CHECK_SUFFIX"
    private var checkActive = false
    private var checkUntil: Instant? = null
    private var checkDeadline: Instant? = null
    private var lastScheduledAt: Instant? = null
    private var tickerJob: Job? = null

    // This morning, for streaks and Home. Only real alarms make one.
    private val countsForStreak get() = !isPreview && !isFollowUpRing && alarmId != TEST_ALARM_ID
    private var session: WakeSession? = null
    private val sessionWrites = Mutex()

    // "You're up!" extras: fetched once, after the alarm has stopped (Rule #1).
    private var morningInfoStarted = false

    // This morning's duel, while its cards are being played.
    private var duelTracker: DuelPlayTracker? = null

    init {
        if (isFollowUpRing) {
            // Opened by the wake-up check's soft re-ring after Sunup was closed (e.g. swiped
            // away): no new card, just "Still with me?", then "You're up!".
            _state.update { it.copy(phase = WakePhase.DONE, alarmStopped = true, ringingAgain = true) }
            activateWakeCheck()
        } else {
            loadPlan()
        }
    }

    private fun loadPlan() {
        viewModelScope.launch {
            // Only a real alarm plays (and uses up) a duel.
            val alarm = if (alarmId == PREVIEW_ALARM_ID) null else loadAlarm()
            val loaded = if (alarmId == PREVIEW_ALARM_ID) planner.preview() else planner.plan(alarm, withDuel = countsForStreak)
            var playable = withMapLoaded(loaded)
            // A duel map card this phone can't draw: both must play the same cards, so no duel
            // this morning (it stays waiting for a later ring today).
            if (loaded.duel != null && playable.silencing.map { it.content } != loaded.silencing.map { it.content }) {
                playable = withMapLoaded(planner.plan(alarm, withDuel = false))
            }
            plan = playable
            if (countsForStreak) startSession()
            // The ringing screen first; its button shows the first card.
            _state.update {
                it.copy(
                    phase = WakePhase.RINGING,
                    silencingCount = playable.silencing.size,
                    isPreview = isPreview,
                    duelWith = playable.duel?.opponentName,
                )
            }
        }
    }

    /** The alarm's settings live in the database, which can be locked right after a reboot: null then. */
    private suspend fun loadAlarm(): WakeAlarm? {
        // Onboarding's test ring: one card, no wake-up check.
        if (alarmId == TEST_ALARM_ID) {
            return WakeAlarm(id = TEST_ALARM_ID, time = LocalTime(0, 0), label = "Test alarm", mode = WakeMode.GENTLE)
        }
        return try {
            alarms.get(previewedAlarmId ?: alarmId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Geography cards need the map. If it can't be read, or a country isn't on it, those cards
     * are swapped out so the alarm can still be stopped.
     */
    private suspend fun withMapLoaded(plan: WakePlan): WakePlan {
        val hasMap = (plan.silencing + plan.bonus).any { it.content is CardContent.OnMap }
        if (!hasMap) return plan
        val atlas = when (val result = atlasSource.load()) {
            is Result.Success -> result.data
            is Result.Error -> null
        }
        _state.update { it.copy(atlas = atlas) }
        return planner.withoutUnplayableMaps(plan) { atlas?.shape(it.countryId) != null }
    }

    fun onAction(action: WakeUpAction) {
        when (action) {
            is WakeUpAction.OnPick -> pick(action.index)
            is WakeUpAction.OnTypingChange -> {
                updateCard<CardUi.Typing> { if (it.solved) it else it.copy(text = action.text) }
                // Typing on the keyboard doesn't count as a screen touch, so count it here.
                onAction(WakeUpAction.OnUserActive)
            }
            WakeUpAction.OnCheckTyping -> checkTyping()
            WakeUpAction.OnRevealTyping -> revealTyping()
            is WakeUpAction.OnMatchPrompt -> updateCard<CardUi.Match> {
                if (action.index in it.matched) it else it.copy(selectedPrompt = action.index)
            }
            is WakeUpAction.OnMatchAnswer -> matchAnswer(action.slot)
            is WakeUpAction.OnMapTap -> mapTap(action.countryId, action.countryName)

            WakeUpAction.OnContinue -> continueOn()
            WakeUpAction.OnWakeUp -> if (_state.value.phase == WakePhase.RINGING) {
                // Used up before its first card shows, so a card that failed to show can't loop.
                startDuel()
                startPhase(WakePhase.SILENCING, plan?.silencing.orEmpty())
            }
            WakeUpAction.OnStartBonus -> startPhase(WakePhase.BONUS, plan?.bonus.orEmpty())
            WakeUpAction.OnSkipBonus -> _state.update { it.copy(phase = WakePhase.DONE) }
            WakeUpAction.OnEmergencyStop -> {
                val duringDuel = _state.value.phase == WakePhase.SILENCING
                _state.update { it.copy(alarmStopped = true, stoppedWithoutCard = true, phase = WakePhase.DONE) }
                viewModelScope.launch { _events.send(WakeUpEvent.StopAlarm) }
                // A duel stopped halfway counts as played, with the cards answered so far.
                if (duringDuel) finishDuel(upAt = null)
                loadMorningInfo()
                updateSession { if (it.outcome == WakeOutcome.UP) it else it.copy(outcome = WakeOutcome.STOPPED_WITHOUT_CARD) }
            }
            WakeUpAction.OnFinish -> viewModelScope.launch {
                // Cancel first: the screen (and this scope) goes away right after Close.
                endWakeCheck(reason = "start my day")
                _events.send(WakeUpEvent.Close)
            }
            WakeUpAction.OnUserActive -> if (checkActive && !_state.value.ringingAgain) pushWakeCheck(force = false)
            is WakeUpAction.OnRingingChanged -> if (checkActive) _state.update { it.copy(ringingAgain = action.ringing) }
            WakeUpAction.OnStillAwake -> {
                _state.update { it.copy(ringingAgain = false) }
                viewModelScope.launch { _events.send(WakeUpEvent.StopAlarm) }
                checkUntil = clock.now() + CHECK_WINDOW
                pushWakeCheck(force = true)
            }
        }
    }

    // Games

    private fun pick(index: Int) {
        val card = _state.value.card as? CardUi.Choice ?: return
        if (card.solved || index in card.wrongPicks) return

        if (index != card.correctIndex) {
            setCard(card.copy(wrongPicks = card.wrongPicks + index))
            return
        }
        solve(card.copy(solved = true), grades = listOf(gradeFor(card.wrongPicks.size)), learned = listOfNotNull(card.learned))
    }

    private fun checkTyping() {
        val card = _state.value.card as? CardUi.Typing ?: return
        if (card.solved || card.text.isBlank()) return

        val result = when (val check = AnswerMatcher.check(card.text, card.answers)) {
            AnswerCheck.Correct -> TypingResult.CORRECT
            is AnswerCheck.Close ->
                if (check.reason == CloseReason.ACCENTS) TypingResult.CLOSE_ACCENTS else TypingResult.CLOSE_TYPO
            AnswerCheck.Wrong -> null
        }
        if (result == null) {
            setCard(card.copy(wrongAttempts = card.wrongAttempts + 1))
            return
        }
        // Right first time is GOOD; close (accents, a typo) is HARD; needing another go is AGAIN.
        val grade = when {
            card.wrongAttempts > 0 -> Grade.AGAIN
            result == TypingResult.CORRECT -> Grade.GOOD
            else -> Grade.HARD
        }
        solve(card.copy(result = result), grades = listOf(grade), learned = listOf(LearnedItem(card.prompt, card.answers.first())))
    }

    private fun revealTyping() {
        val card = _state.value.card as? CardUi.Typing ?: return
        if (card.solved) return
        solve(
            card.copy(result = TypingResult.REVEALED),
            grades = listOf(Grade.AGAIN),
            learned = listOf(LearnedItem(card.prompt, card.answers.first())),
        )
    }

    private fun matchAnswer(slot: Int) {
        val card = _state.value.card as? CardUi.Match ?: return
        val prompt = card.selectedPrompt ?: return
        if (card.solved || prompt in card.matched) return

        val answerIndex = card.answerOrder[slot]
        if (answerIndex in card.matched) return

        if (answerIndex != prompt) {
            val mistakes = card.mistakes + (prompt to (card.mistakes[prompt] ?: 0) + 1)
            val wrong = prompt to slot
            setCard(card.copy(selectedPrompt = null, wrongPair = wrong, mistakes = mistakes))
            viewModelScope.launch {
                delay(WRONG_PAIR_FLASH_MILLIS)
                updateCard<CardUi.Match> { if (it.wrongPair == wrong) it.copy(wrongPair = null) else it }
            }
            return
        }

        val matched = card.copy(matched = card.matched + prompt, selectedPrompt = null, wrongPair = null)
        if (!matched.solved) {
            setCard(matched)
            return
        }
        // One card, one review: right first time if no pair was wrong.
        solve(
            matched,
            grades = listOf(gradeFor(card.mistakes.values.sum())),
            learned = card.prompts.indices.map { LearnedItem(card.prompts[it], card.answers[it]) },
        )
    }

    private fun mapTap(countryId: String, countryName: String) {
        val card = _state.value.card as? CardUi.FindOnMap ?: return
        if (card.solved) return

        if (countryId != card.countryId) {
            // Tapping the same wrong country twice in a row is one mistake, not two.
            val repeat = countryId == card.lastWrongId
            setCard(
                card.copy(
                    wrongAttempts = if (repeat) card.wrongAttempts else card.wrongAttempts + 1,
                    lastWrongId = countryId,
                    lastWrongName = countryName,
                ),
            )
            return
        }
        // Found first time is GOOD, after one miss HARD, after more AGAIN so it comes back soon.
        val grade = when (card.wrongAttempts) {
            0 -> Grade.GOOD
            1 -> Grade.HARD
            else -> Grade.AGAIN
        }
        solve(
            card.copy(solved = true, lastWrongId = null, lastWrongName = null),
            grades = listOf(grade),
            learned = listOf(LearnedItem(card.countryName, card.region.title)),
        )
    }

    /** A card is done: show it as solved, save the reviews, and stop the alarm if it was the last silencing card. */
    private fun solve(solved: CardUi, grades: List<Grade>, learned: List<LearnedItem>) {
        val current = _state.value
        val stopsAlarm = current.phase == WakePhase.SILENCING && current.position == cards.lastIndex
        _state.update {
            it.copy(
                card = solved,
                alarmStopped = it.alarmStopped || stopsAlarm,
                learned = it.learned + learned,
                alarmOffAt = if (stopsAlarm) clockText(clock.now()) else it.alarmOffAt,
                answeredCards = it.answeredCards + 1,
                rightFirstTime = it.rightFirstTime + if (solved.struggled) 0 else 1,
            )
        }
        record(cards[current.position], grades, current.phase)
        if (current.phase == WakePhase.BONUS) updateSession { it.copy(bonusCards = it.bonusCards + 1) }
        if (current.phase == WakePhase.SILENCING) duelTracker?.answered(current.position, rightFirstTry = !solved.struggled)
        if (stopsAlarm) {
            viewModelScope.launch { _events.send(WakeUpEvent.StopAlarm) }
            startWakeCheck()
            loadMorningInfo()
            markUp(silencingCards = cards.size)
            finishDuel(upAt = clock.now())
        }
    }

    private fun setCard(card: CardUi) {
        _state.update { it.copy(card = card) }
    }

    private inline fun <reified T : CardUi> updateCard(change: (T) -> CardUi) {
        _state.update { current ->
            val card = current.card as? T ?: return@update current
            current.copy(card = change(card))
        }
    }

    // Flow between cards and phases

    private fun continueOn() {
        val current = _state.value
        if (current.card?.solved != true) return

        val next = current.position + 1
        if (next < cards.size) {
            show(current.phase, next)
            return
        }
        val bonusCount = if (plan?.mode == WakeMode.NORMAL) plan?.bonus.orEmpty().size else 0
        val nextPhase = when (current.phase) {
            // The wake-up check keeps running as a chip on the next screens.
            WakePhase.SILENCING -> if (bonusCount > 0) WakePhase.BONUS_OFFER else WakePhase.DONE
            else -> WakePhase.DONE
        }
        val bonusItems = if (bonusCount > 0) plan?.bonus.orEmpty().map { it.toBonusItem() } else emptyList()
        _state.update { it.copy(phase = nextPhase, card = null, bonusItems = bonusItems) }
        loadMorningInfo()
    }

    /**
     * The duel's first card is on screen: the duel is used up (a later alarm today gets the
     * usual cards) and its clock starts.
     */
    private fun startDuel() {
        val duel = plan?.duel ?: return
        if (!countsForStreak || duelTracker != null) return
        val now = clock.now()
        duelTracker = DuelPlayTracker(cardCount = duel.cards.size, startedAt = now)
        viewModelScope.launch { duels.markStarted(duel.id, now) }
    }

    /** The duel is over (the alarm stopped, or Emergency stop): keep the play, then send it. */
    private fun finishDuel(upAt: Instant?) {
        val duel = plan?.duel ?: return
        val tracker = duelTracker ?: return
        duelTracker = null
        val play = tracker.finish(at = clock.now(), upAt = upAt)
        viewModelScope.launch {
            duels.savePlay(duel.id, play)
            runCatching { duelSync.value.afterMorning() }
        }
    }

    private fun startPhase(phase: WakePhase, phaseCards: List<MorningCard>) {
        cards = phaseCards
        if (phaseCards.isEmpty()) {
            _state.update { it.copy(phase = WakePhase.DONE, card = null) }
        } else {
            show(phase, 0)
        }
    }

    private fun show(phase: WakePhase, index: Int) {
        shownAt = clock.now()
        _state.update {
            it.copy(phase = phase, card = cards[index].toUi(), position = index, total = cards.size)
        }
    }

    @OptIn(ExperimentalUuidApi::class)
    private fun record(card: MorningCard, grades: List<Grade>, phase: WakePhase) {
        if (isPreview) return
        val now = clock.now()
        val today = now.toLocalDateTime(timeZone()).date
        card.items.zip(grades).forEach { (item, grade) ->
            val nextState = SpacedRepetition.review(item.state, grade, today, plan?.deck?.examDate)
            val record = ReviewRecord(
                id = Uuid.random().toString(),
                noteId = item.note.id,
                direction = item.state.direction,
                game = card.content.game,
                grade = grade,
                context = if (phase == WakePhase.SILENCING) ReviewContext.SILENCING else ReviewContext.BONUS,
                reviewedAt = now,
                duration = now - shownAt,
            )
            // A failed write only loses one review; it must never interrupt waking up.
            viewModelScope.launch { reviews.recordReview(record, nextState) }
        }
    }

    // This morning's record

    @OptIn(ExperimentalUuidApi::class)
    private fun startSession() {
        val now = clock.now()
        val started = WakeSession(
            id = Uuid.random().toString(),
            alarmId = alarmId,
            date = now.toLocalDateTime(timeZone()).date,
            rangAt = now,
        )
        session = started
        viewModelScope.launch { sessionWrites.withLock { sessions.save(started) } }
    }

    /** A failed write only loses this morning from the streak; it must never interrupt waking up. */
    private fun updateSession(change: (WakeSession) -> WakeSession) {
        val updated = session?.let(change) ?: return
        session = updated
        viewModelScope.launch { sessionWrites.withLock { sessions.save(updated) } }
    }

    /** Stopped by answering: a sunrise. Then "Up at 07:03 · 13 sunrises in a row". */
    private fun markUp(silencingCards: Int) {
        if (!countsForStreak) return
        val now = clock.now()
        updateSession { it.copy(outcome = WakeOutcome.UP, upAt = now, silencingCards = silencingCards) }
        val mine = session ?: return
        viewModelScope.launch {
            val saved = try {
                sessionWrites.withLock { sessions.observeAll().first() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
            val local = now.toLocalDateTime(timeZone())
            val streak = Streaks.current(saved.filter { it.id != mine.id } + mine, local.date)
            _state.update { it.copy(streakDays = streak.coerceAtLeast(1)) }
            // The alarm is off: tell friends (best effort; never throws, never waits). Guarded
            // anyway, so a wiring mistake can't crash the morning screen during the wake-up check.
            runCatching { sunrises.value.shareMorning(mine.date, now, streak.coerceAtLeast(1)) }
        }
    }

    /** Weather and the next event for "You're up!", if the user switched them on. Never blocks anything. */
    private fun loadMorningInfo() {
        if (morningInfoStarted) return
        morningInfoStarted = true
        viewModelScope.launch {
            val wanted = try {
                settings.observeMorningInfo().first()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                MorningInfoSettings()
            }
            if (wanted.calendar) {
                launch {
                    val event = try {
                        calendar.nextEventToday()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        null
                    }
                    if (event != null) {
                        val time = "${event.start.hour.toString().padStart(2, '0')}:${event.start.minute.toString().padStart(2, '0')}"
                        _state.update { it.copy(nextEvent = EventUi(time = time, title = event.title)) }
                    }
                }
            }
            if (wanted.weather) {
                launch {
                    val result = try {
                        withTimeoutOrNull(WEATHER_TIMEOUT) { weather.today() }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        null
                    }
                    if (result is Result.Success) _state.update { it.copy(weather = result.data.toUi()) }
                }
            }
        }
    }

    /** "07:01" in the phone's time zone. */
    private fun clockText(at: Instant): String {
        val local = at.toLocalDateTime(timeZone())
        return "${local.hour.toString().padStart(2, '0')}:${local.minute.toString().padStart(2, '0')}"
    }

    // Wake-up check

    private fun startWakeCheck() {
        if (isPreview || checkActive || plan?.mode == WakeMode.GENTLE) return
        activateWakeCheck()
        pushWakeCheck(force = true)
    }

    private fun activateWakeCheck() {
        checkActive = true
        checkUntil = clock.now() + CHECK_WINDOW
        tickerJob?.cancel()
        tickerJob = viewModelScope.launch {
            while (checkActive) {
                val left = checkDeadline?.let { (it - clock.now()).inWholeSeconds.coerceAtLeast(0).toInt() }
                _state.update { it.copy(wakeCheckSecondsLeft = left) }
                delay(1_000)
            }
        }
    }

    private fun pushWakeCheck(force: Boolean) {
        if (!checkActive) return
        val now = clock.now()
        val last = lastScheduledAt
        // Touches come in bursts; rescheduling every few seconds is plenty.
        if (!force && last != null && now - last < RESCHEDULE_EVERY) return
        lastScheduledAt = now
        val at = now + WAKE_CHECK
        checkDeadline = at
        val until = maxOf(checkUntil ?: at, at)
        viewModelScope.launch { scheduler.scheduleFollowUp(followUpId, at, recheckWhileInUseUntil = until) }
    }

    private suspend fun endWakeCheck(reason: String) {
        if (!checkActive) return
        checkActive = false
        tickerJob?.cancel()
        _state.update { it.copy(wakeCheckSecondsLeft = null, ringingAgain = false) }
        scheduler.cancelFollowUp(followUpId, reason)
    }
}

private val WAKE_CHECK = 60.seconds
private val WEATHER_TIMEOUT = 15.seconds
private val RESCHEDULE_EVERY = 5.seconds

/** How long the wake-up check keeps watching once the user is busy in another app. */
private val CHECK_WINDOW = 5.minutes
/** Ends the id of the wake-up check's soft re-ring: that ring shows "Still with me?", not a card. */
const val WAKE_CHECK_SUFFIX = ":check"
private const val WRONG_PAIR_FLASH_MILLIS = 700L

// TODO(M4): move user-facing text to string resources once localization is set up.
private fun MorningCard.toUi(): CardUi = when (val c = content) {
    is CardContent.PickMeaning -> CardUi.Choice(
        kind = ChoiceKind.MEANING,
        label = label,
        prompt = c.prompt,
        options = c.options,
        correctIndex = c.correctIndex,
        learned = LearnedItem(c.prompt, c.options[c.correctIndex]),
    )
    is CardContent.TrueFalse -> CardUi.Choice(
        kind = ChoiceKind.TRUE_FALSE,
        label = label,
        prompt = c.statement,
        options = listOf("True", "False"),
        correctIndex = if (c.isTrue) 0 else 1,
        explanation = c.explanation ?: if (c.isTrue) "It's true." else "It's false.",
        learned = LearnedItem(c.statement, if (c.isTrue) "True" else "False"),
    )
    is CardContent.FillTheGap -> CardUi.Choice(
        kind = ChoiceKind.GAP,
        label = label,
        prompt = c.sentence,
        statement = c.translation,
        options = c.options,
        correctIndex = c.correctIndex,
        learned = LearnedItem(c.word, c.translation.orEmpty()),
    )
    is CardContent.QuickMath -> CardUi.Choice(
        kind = ChoiceKind.MATH,
        label = label,
        prompt = c.question,
        options = c.options.map { it.toString() },
        correctIndex = c.correctIndex,
    )
    is CardContent.TypeIt -> CardUi.Typing(
        label = label,
        prompt = c.prompt,
        answers = c.answers,
        letters = c.letters,
    )
    is CardContent.NameOnMap -> CardUi.Choice(
        kind = ChoiceKind.MAP,
        label = label,
        prompt = "Which country is this?",
        options = c.options,
        correctIndex = c.correctIndex,
        learned = LearnedItem(c.countryName, c.region.title),
        map = MapHighlight(countryId = c.countryId, region = c.region, optionIds = c.optionIds),
    )
    is CardContent.FindOnMap -> CardUi.FindOnMap(
        label = label,
        countryId = c.countryId,
        countryName = c.countryName,
        region = c.region,
    )
    is CardContent.MatchPairs -> CardUi.Match(
        label = label,
        prompts = c.prompts,
        answers = c.answers,
        answerOrder = c.answerOrder,
    )
}

// TODO(M4): move user-facing text to string resources once localization is set up.
private fun MorningCard.toBonusItem(): BonusItemUi {
    val c = content
    val game = when (c) {
        is CardContent.MatchPairs -> "Match pairs · ${c.prompts.size}"
        is CardContent.PickMeaning -> "Pick from 4"
        is CardContent.TrueFalse -> "True or false"
        is CardContent.FillTheGap -> "Fill the gap"
        is CardContent.TypeIt -> "Type it"
        is CardContent.QuickMath -> "Quick math"
        is CardContent.FindOnMap -> "Find on the map"
        is CardContent.NameOnMap -> "Name the country"
    }
    val hint = when (c) {
        is CardContent.MatchPairs -> c.prompts.take(3).joinToString(", ") + if (c.prompts.size > 3) "…" else ""
        is CardContent.QuickMath -> "Keep your brain sharp"
        is CardContent.NameOnMap -> "Which country is this?"
        else -> note?.front.orEmpty()
    }
    return BonusItemUi(game = game, isNew = state?.isNew ?: false, hint = hint)
}

private fun WeatherToday.toUi(): WeatherUi {
    val sky = when (condition) {
        WeatherCondition.CLEAR -> "Sunny"
        WeatherCondition.FAIR -> "Mostly sunny"
        WeatherCondition.PARTLY_CLOUDY -> "Partly cloudy"
        WeatherCondition.CLOUDY -> "Cloudy"
        WeatherCondition.FOG -> "Foggy"
        WeatherCondition.RAIN -> "Rain"
        WeatherCondition.SLEET -> "Sleet"
        WeatherCondition.SNOW -> "Snow"
        WeatherCondition.THUNDER -> "Thunder"
    }
    val wetWord = when (wetKind) {
        WeatherCondition.SNOW -> "snow"
        WeatherCondition.SLEET -> "sleet"
        WeatherCondition.THUNDER -> "storms"
        else -> "rain"
    }
    val later = when {
        wetNow -> "take an umbrella"
        wetFromHour != null -> "$wetWord after ${wetFromHour.toString().padStart(2, '0')}:00"
        else -> "dry all day"
    }
    val icon = when (condition) {
        WeatherCondition.CLEAR -> "☀️"
        WeatherCondition.FAIR -> "🌤️"
        WeatherCondition.PARTLY_CLOUDY -> "⛅"
        WeatherCondition.CLOUDY -> "☁️"
        WeatherCondition.FOG -> "🌫️"
        WeatherCondition.RAIN -> "🌧️"
        WeatherCondition.SLEET -> "🌨️"
        WeatherCondition.SNOW -> "❄️"
        WeatherCondition.THUNDER -> "⛈️"
    }
    return WeatherUi(icon = icon, temperature = "$temperatureC°", summary = "$sky · $later")
}
