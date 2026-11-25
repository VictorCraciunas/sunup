package dev.victorc.sunup.feature.onboarding.presentation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import dev.victorc.sunup.core.designsystem.components.PipMood
import dev.victorc.sunup.core.designsystem.components.SunupButton
import dev.victorc.sunup.core.designsystem.components.SunupButtonStyle
import dev.victorc.sunup.core.designsystem.components.SunupDayChip
import dev.victorc.sunup.core.designsystem.components.SunupFieldLabel
import dev.victorc.sunup.core.designsystem.components.SunupRaised
import dev.victorc.sunup.core.designsystem.components.SunupStepper
import dev.victorc.sunup.core.designsystem.components.SunupTextButton
import dev.victorc.sunup.core.designsystem.components.SunupTimeSheet
import dev.victorc.sunup.core.designsystem.components.pip.AnimatedPip
import dev.victorc.sunup.core.designsystem.components.pip.PipReaction
import dev.victorc.sunup.core.designsystem.components.pip.rememberPipState
import dev.victorc.sunup.core.designsystem.motion.reduceMotion
import dev.victorc.sunup.core.designsystem.motion.riseIn
import dev.victorc.sunup.core.designsystem.motion.wobbleWhenOn
import dev.victorc.sunup.core.designsystem.theme.SunupTheme
import dev.victorc.sunup.core.domain.learning.GeoRegion
import dev.victorc.sunup.core.domain.wakeup.WakeMode
import kotlinx.coroutines.delay

// TODO(M4): move user-facing text to string resources once localization is set up.

/** How far along each screen is, for the progress bar. */
private const val STEPS = ONBOARDING_STEPS

/**
 * Mockup 1 with motion (mockup Q1), and "I already have an account" (mockup M7) for a new phone:
 * Pip pops up from behind the hill and waves, "Good morning!" types itself, the rest rises in.
 */
@Composable
internal fun WelcomeScreen(onStart: () -> Unit, onHaveAccount: () -> Unit) {
    val colors = SunupTheme.colors
    val spacing = SunupTheme.spacing
    val still = reduceMotion()
    var mood by remember { mutableStateOf(PipMood.AWAKE) }
    /** 1 = hidden behind the hill, 0 = up. */
    val hidden = remember { Animatable(if (still) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (!still) {
            delay(250)
            hidden.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessLow))
        }
        mood = PipMood.HAPPY // a wave, arms up
        delay(1700)
        mood = PipMood.AWAKE
    }
    val pipSize = SunupTheme.sizes.pipHero * 1.15f

    OnboardingFrame(
        progress = null,
        onBack = {},
        bottom = {
            SunupButton(text = "Get started", onClick = onStart, modifier = Modifier.riseIn(3))
            SunupTextButton(text = "I already have an account", onClick = onHaveAccount, modifier = Modifier.riseIn(4))
            Text(
                "Signing in brings back your decks, alarms and streak.",
                style = SunupTheme.typography.bodySmall,
                color = colors.inkMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .riseIn(4),
            )
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.lg),
        ) {
            SkyScene(sky = colors.dawn) {
                TypingBubble("Good morning!", Modifier.align(Alignment.TopCenter).padding(top = spacing.lg), delayMillis = 1000)
                AnimatedPip(
                    mood = mood,
                    size = pipSize,
                    contentDescription = "Pip, a smiling sun",
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = spacing.md)
                        .graphicsLayer { translationY = hidden.value * pipSize.toPx() },
                )
            }
            Text(
                "sunup",
                style = SunupTheme.typography.display,
                color = colors.ink,
                modifier = Modifier.riseIn(1).semantics { heading() },
            )
            Text(
                "Wake up for you. Learn a little something every single morning.",
                style = SunupTheme.typography.title,
                color = colors.inkMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.riseIn(2),
            )
        }
    }
}

/**
 * Mockup 2 with motion (mockup Q2), with the choices the app has today: picking one makes Pip
 * cheer and answer, and Continue wakes up with a squash.
 */
@Composable
internal fun GoalScreen(state: OnboardingState, onAction: (OnboardingAction) -> Unit, onBack: () -> Unit, onContinue: () -> Unit) {
    val colors = SunupTheme.colors
    val pip = rememberPipState()
    OnboardingFrame(
        progress = 1 / STEPS,
        onBack = onBack,
        bottom = {
            SunupButton(
                text = "Continue",
                onClick = onContinue,
                enabled = state.goal != null,
                modifier = Modifier.wobbleWhenOn(state.goal != null),
            )
        },
    ) {
        PipSays(state.goal?.cheer() ?: "What should we wake up with?", state = pip)
        LearnGoal.entries.forEachIndexed { index, goal ->
            ChoiceCard(
                title = goal.title(),
                subtitle = goal.subtitle(),
                selected = state.goal == goal,
                onClick = {
                    if (state.goal != goal) pip.react(PipReaction.CORRECT)
                    onAction(OnboardingAction.OnPickGoal(goal))
                },
                modifier = Modifier.riseIn(index + 1),
                icon = {
                    when (goal) {
                        LearnGoal.GEOGRAPHY -> EmojiBadge("🌍", colors.daySky)
                        LearnGoal.OWN_CARDS -> EmojiBadge("🃏", colors.indigoContainer)
                        LearnGoal.MATH -> EmojiBadge("🧮", colors.correctContainer)
                    }
                },
            )
        }
        when (state.goal) {
            LearnGoal.GEOGRAPHY -> Column(verticalArrangement = Arrangement.spacedBy(SunupTheme.spacing.sm)) {
                SunupFieldLabel("Start with")
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(SunupTheme.spacing.sm),
                ) {
                    GeoRegion.entries.forEach { region ->
                        RegionChip(region.title, on = region == state.region) { onAction(OnboardingAction.OnPickRegion(region)) }
                    }
                }
                Hint("You can add more maps later in Decks → Browse packs.")
            }
            LearnGoal.OWN_CARDS -> Hint("After setup the Decks tab opens. Make cards yourself, or let ChatGPT, Claude or any AI make a whole deck for you.")
            LearnGoal.MATH -> Hint("No deck needed. You can add your own cards any time in the Decks tab.")
            null -> Unit
        }
    }
}

/**
 * Mockup 3 with motion (mockup Q3), without "cards each morning" (the wake-up mode decides
 * that): the sky follows the time picked, and Pip rises with it (and wakes up as it gets later).
 */
@Composable
internal fun TimeScreen(state: OnboardingState, onAction: (OnboardingAction) -> Unit, onBack: () -> Unit, onContinue: () -> Unit) {
    val colors = SunupTheme.colors
    val spacing = SunupTheme.spacing
    val still = reduceMotion()
    var pickingTime by rememberSaveable { mutableStateOf(false) }
    val stage = skyStage(state.hour, state.minute)
    val sink by animateFloatAsState(
        targetValue = stage.sink,
        animationSpec = if (still) snap() else spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessLow),
        label = "sink",
    )
    val pipSize = SunupTheme.sizes.pipHero

    OnboardingFrame(
        progress = 2 / STEPS,
        onBack = onBack,
        bottom = { SunupButton(text = "Continue", onClick = onContinue) },
    ) {
        SkyScene(
            sky = when (stage) {
                SkyStage.NIGHT, SkyStage.BEFORE_SUNRISE -> colors.nightBackground
                SkyStage.FIRST_LIGHT -> colors.firstLight
                SkyStage.SUNRISE -> colors.dawn
                SkyStage.BRIGHT -> colors.daySky
            },
            starsAlpha = stage.stars,
            clouds = stage == SkyStage.SUNRISE || stage == SkyStage.BRIGHT,
            height = SunupTheme.sizes.skyScene * 0.8f,
        ) {
            Text(
                stage.label.uppercase(),
                style = SunupTheme.typography.label,
                color = when (stage) {
                    SkyStage.NIGHT, SkyStage.BEFORE_SUNRISE, SkyStage.FIRST_LIGHT -> colors.onNightMuted
                    SkyStage.SUNRISE -> colors.onSunSoft
                    SkyStage.BRIGHT -> colors.indigo
                },
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(spacing.lg),
            )
            AnimatedPip(
                mood = when (stage) {
                    SkyStage.NIGHT, SkyStage.BEFORE_SUNRISE, SkyStage.FIRST_LIGHT -> PipMood.SLEEPY
                    SkyStage.SUNRISE -> PipMood.AWAKE
                    SkyStage.BRIGHT -> PipMood.HAPPY
                },
                size = pipSize,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = spacing.sm)
                    .graphicsLayer { translationY = sink * pipSize.toPx() },
            )
        }
        Text(
            "When should I wake you?",
            style = SunupTheme.typography.headline,
            color = colors.ink,
            modifier = Modifier.semantics { heading() },
        )
        SunupRaised(
            face = colors.surface,
            edge = colors.border,
            outline = colors.border,
            contentPadding = PaddingValues(SunupTheme.spacing.sm),
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .riseIn(1),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SunupTheme.spacing.md)) {
                SunupStepper(
                    value = state.hour.toString().padStart(2, '0'),
                    upLabel = "Later hour",
                    downLabel = "Earlier hour",
                    onUp = { onAction(OnboardingAction.OnHourStep(1)) },
                    onDown = { onAction(OnboardingAction.OnHourStep(-1)) },
                    onTapValue = { pickingTime = true },
                )
                Text(":", style = SunupTheme.typography.clock, color = colors.sunOutline)
                SunupStepper(
                    value = state.minute.toString().padStart(2, '0'),
                    upLabel = "Five minutes later",
                    downLabel = "Five minutes earlier",
                    onUp = { onAction(OnboardingAction.OnMinuteStep(5)) },
                    onDown = { onAction(OnboardingAction.OnMinuteStep(-5)) },
                    onTapValue = { pickingTime = true },
                )
            }
        }
        Hint("Tap the time to pick any minute")
        Column(Modifier.riseIn(2), verticalArrangement = Arrangement.spacedBy(SunupTheme.spacing.sm)) {
            SunupFieldLabel("Repeat on")
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                WEEK.forEach { day ->
                    SunupDayChip(day = day.letter(), name = day.fullName(), on = day in state.days) {
                        onAction(OnboardingAction.OnToggleDay(day))
                    }
                }
            }
            Hint(daysText(state.days))
        }
        Hint("You can add more alarms, and change this one, on the Alarms screen.")
    }

    if (pickingTime) {
        SunupTimeSheet(
            hour = state.hour,
            minute = state.minute,
            onDone = { hour, minute ->
                pickingTime = false
                onAction(OnboardingAction.OnTimePicked(hour, minute))
            },
            onDismiss = { pickingTime = false },
        )
    }
}

/**
 * Mockup 4 with motion (mockup Q4), with promises the app keeps today: press and hold to
 * promise. A ring fills while it's held and Pip stretches up with it; when it's full he
 * celebrates, with confetti, and "Let's go" appears.
 */
@Composable
internal fun PromiseScreen(state: OnboardingState, onAction: (OnboardingAction) -> Unit, onBack: () -> Unit, onContinue: () -> Unit) {
    val colors = SunupTheme.colors
    val pip = rememberPipState()
    var hold by remember { mutableFloatStateOf(0f) }
    OnboardingFrame(
        progress = 3 / STEPS,
        onBack = onBack,
        bottom = {
            if (state.promised) {
                Pill(
                    "✓  Promise made. See you at sunrise!",
                    face = colors.correctContainer,
                    ink = colors.onCorrectContainer,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .riseIn(0)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                )
                SunupButton(text = "Let's go", onClick = onContinue, modifier = Modifier.riseIn(1))
            } else {
                HoldButton(
                    label = "Hold to promise",
                    doneLabel = "Promised!",
                    done = false,
                    onProgress = { hold = it },
                    onDone = {
                        pip.react(PipReaction.CELEBRATE)
                        onAction(OnboardingAction.OnPromise)
                    },
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
                Hint("Press and hold: I'm doing this for me.")
            }
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(SunupTheme.spacing.md),
        ) {
            Bubble("Mornings are for you, not for the snooze button.")
            AnimatedPip(
                mood = if (state.promised) PipMood.HAPPY else PipMood.AWAKE,
                state = pip,
                size = SunupTheme.sizes.pipHero * 1.15f,
                modifier = Modifier.graphicsLayer {
                    // Stretching up while the promise is held; back to normal once it's made.
                    val stretch = if (state.promised) 0f else hold
                    scaleX = 1f - stretch * 0.06f
                    scaleY = 1f + stretch * 0.12f
                    transformOrigin = TransformOrigin(0.5f, 0.9f)
                },
            )
            Text(
                "This is for you",
                style = SunupTheme.typography.headline,
                color = colors.ink,
                modifier = Modifier.semantics { heading() },
            )
        }
        TickLine("No ads while you wake up. Ever.", Modifier.riseIn(1))
        TickLine("Answer one card and the alarm stops.", Modifier.riseIn(2))
        TickLine("A gentle check makes sure you stay up.", Modifier.riseIn(3))
    }
}

/** Mockup C1. */
@Composable
internal fun PermissionsScreen(
    state: OnboardingState,
    onAction: (OnboardingAction) -> Unit,
    onBack: () -> Unit,
    onContinue: () -> Unit,
    /** Null: no progress bar and no Back (after a restore). */
    progress: Float? = 4 / STEPS,
) {
    val colors = SunupTheme.colors
    val spacing = SunupTheme.spacing
    val phone = rememberPhonePermissions()
    val ready = phone.needed.count { it in phone.granted }
    val allReady = ready == phone.needed.size
    // Mockup Q5: Pip cheers each time one more row is done.
    val pip = rememberPipState()
    var lastReady by remember { mutableIntStateOf(ready) }
    LaunchedEffect(ready) {
        if (ready > lastReady) pip.react(PipReaction.CORRECT)
        lastReady = ready
    }

    OnboardingFrame(
        progress = progress,
        onBack = onBack,
        bottom = {
            SunupButton(
                text = when (state.testAlarm) {
                    TestAlarmState.IDLE -> "Try a test alarm"
                    TestAlarmState.SET -> "Test alarm rings in 10 s"
                    TestAlarmState.NEEDS_EXACT_ALARMS -> "Allow Exact alarms first"
                    TestAlarmState.FAILED -> "Couldn't set it. Try again"
                },
                onClick = { onAction(OnboardingAction.OnTestAlarm) },
                style = SunupButtonStyle.Secondary,
                enabled = state.testAlarm != TestAlarmState.SET,
            )
            SunupButton(text = "Continue", onClick = onContinue)
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.md)) {
            AnimatedPip(
                mood = if (allReady) PipMood.HAPPY else PipMood.AWAKE,
                state = pip,
                size = SunupTheme.sizes.pipHero / 1.5f,
            )
            Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                Text(
                    "Let's make sure I can wake you",
                    style = SunupTheme.typography.headline,
                    color = colors.ink,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = when {
                        phone.needed.isEmpty() -> "Nothing to set up on this phone."
                        ready == phone.needed.size -> "All set. I won't miss a morning."
                        else -> "$ready of ${phone.needed.size} ready"
                    },
                    style = SunupTheme.typography.body,
                    color = colors.inkMuted,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                if (phone.needed.isNotEmpty()) {
                    ProgressBar(
                        progress = ready.toFloat() / phone.needed.size,
                        modifier = Modifier.fillMaxWidth(),
                        fill = colors.correct,
                    )
                }
            }
        }

        phone.needed.forEachIndexed { index, permission ->
            PermissionRow(
                permission = permission,
                subtitle = permission.subtitle(state, phone.autostartHint),
                done = permission in phone.granted,
                onAllow = { phone.request(permission) },
                modifier = Modifier.riseIn(index + 1),
            )
        }

        Text(
            "Some phones put apps to sleep to save battery. These keep your alarm on time, even after a restart or in silent mode.",
            style = SunupTheme.typography.bodySmall,
            color = colors.indigo,
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.indigoContainer, SunupTheme.shapes.card)
                .padding(spacing.md),
        )
        Hint("The test alarm rings quietly in 10 seconds. Answer one card to stop it.")
    }
}

/** Mockup C2. Finishing saves the alarm. */
@Composable
internal fun ModeScreen(state: OnboardingState, onAction: (OnboardingAction) -> Unit, onBack: () -> Unit) {
    val colors = SunupTheme.colors
    val spacing = SunupTheme.spacing
    val time = "${state.hour.toString().padStart(2, '0')}:${state.minute.toString().padStart(2, '0')}"

    OnboardingFrame(
        progress = 5 / STEPS,
        onBack = onBack,
        bottom = {
            state.problem?.let { Problem(it) }
            SunupButton(
                text = if (state.finishing) "Setting your alarm…" else "Set my $time alarm",
                onClick = { onAction(OnboardingAction.OnFinish) },
                enabled = !state.finishing,
            )
        },
    ) {
        PipSays("How hard is it to get you up?")
        WakeMode.entries.forEachIndexed { index, mode ->
            ChoiceCard(
                title = mode.title(),
                subtitle = mode.hint(),
                selected = state.mode == mode,
                onClick = { onAction(OnboardingAction.OnPickMode(mode)) },
                badge = if (mode == WakeMode.NORMAL) "Recommended" else null,
                modifier = Modifier.riseIn(index + 1),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            SunupFieldLabel("Your morning")
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.surface, SunupTheme.shapes.card)
                    .padding(spacing.md),
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                state.mode.steps().forEachIndexed { index, step ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.md)) {
                        Pill("${index + 1}", face = colors.indigo, ink = colors.onIndigo)
                        Text(step, style = SunupTheme.typography.body, color = colors.ink)
                    }
                }
            }
            Hint("You can change this for each alarm.")
        }
    }
}

/**
 * Mockup Q6, after the first alarm is saved: Pip celebrates, the alarm card flies into place
 * and switches on. Its button (or Back: the alarm is already saved) ends onboarding.
 */
@Suppress("DEPRECATION") // BackHandler: the one that exists on Android and iOS in this Compose version.
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun AllSetScreen(state: OnboardingState, onAction: (OnboardingAction) -> Unit) {
    val colors = SunupTheme.colors
    val spacing = SunupTheme.spacing
    val still = reduceMotion()
    val time = "${state.hour.toString().padStart(2, '0')}:${state.minute.toString().padStart(2, '0')}"
    val pip = rememberPipState(PipMood.HAPPY)
    /** 0 = far away up and to the right, 1 = landed. */
    val landed = remember { Animatable(if (still) 1f else 0f) }
    var switchedOn by remember { mutableStateOf(still) }
    LaunchedEffect(Unit) {
        delay(350)
        pip.react(PipReaction.CELEBRATE)
        if (!still) {
            delay(150)
            landed.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessLow))
        }
        delay(250)
        switchedOn = true
    }
    BackHandler { onAction(OnboardingAction.OnDone) }

    OnboardingFrame(
        progress = null,
        onBack = {},
        centered = true,
        bottom = {
            SunupButton(
                text = if (state.goal == LearnGoal.OWN_CARDS) "Make my first cards" else "Go to Home",
                onClick = { onAction(OnboardingAction.OnDone) },
                modifier = Modifier.riseIn(4),
            )
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            AnimatedPip(mood = PipMood.HAPPY, state = pip, size = SunupTheme.sizes.pipHero * 1.3f, contentDescription = "Pip, celebrating")
            Text(
                "You're all set!",
                style = SunupTheme.typography.headline,
                color = colors.ink,
                modifier = Modifier.riseIn(1).semantics { heading() },
            )
            Text(
                "See you at $time. I'll bring your first card.",
                style = SunupTheme.typography.title,
                color = colors.inkMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.riseIn(2),
            )
        }
        SunupRaised(
            face = colors.surface,
            edge = colors.border,
            outline = colors.border,
            contentPadding = PaddingValues(spacing.lg),
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val away = 1f - landed.value
                    translationX = away * size.width * 0.35f
                    translationY = -away * size.height * 3f
                    rotationZ = away * 18f
                    val scale = 0.4f + 0.6f * landed.value
                    scaleX = scale
                    scaleY = scale
                    alpha = (landed.value * 1.6f).coerceIn(0f, 1f)
                },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.md)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    Text("YOUR FIRST ALARM", style = SunupTheme.typography.label, color = colors.onSunSoft)
                    Text(time, style = SunupTheme.typography.clock, color = colors.ink)
                    Text("${daysText(state.days)} · ${state.mode.title()}", style = SunupTheme.typography.bodySmall, color = colors.inkMuted)
                }
                Switch(
                    checked = switchedOn,
                    onCheckedChange = null,
                    modifier = Modifier.semantics { contentDescription = "Alarm on" },
                )
            }
        }
    }
}

@Composable
private fun PermissionRow(permission: PhonePermission, subtitle: String, done: Boolean, onAllow: () -> Unit, modifier: Modifier) {
    val colors = SunupTheme.colors
    val spacing = SunupTheme.spacing
    SunupRaised(
        face = colors.surface,
        edge = colors.border,
        outline = colors.border,
        contentPadding = PaddingValues(horizontal = spacing.md, vertical = spacing.md),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.md)) {
            when (permission) {
                PhonePermission.NOTIFICATIONS -> EmojiBadge("🔔", colors.sunSoft)
                PhonePermission.EXACT_ALARMS -> EmojiBadge("⏰", colors.indigoContainer)
                PhonePermission.LOCK_SCREEN -> EmojiBadge("🔒", colors.daySky)
                PhonePermission.BATTERY -> EmojiBadge("🔋", colors.correctContainer)
                PhonePermission.AUTOSTART -> EmojiBadge("⚡", colors.wrongContainer)
                PhonePermission.ALARMS -> EmojiBadge("⏰", colors.sunSoft)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                Text(permission.title(), style = SunupTheme.typography.title, color = colors.ink)
                Text(subtitle, style = SunupTheme.typography.bodySmall, color = colors.inkMuted)
            }
            if (done) {
                Pill("✓ Done", face = colors.correctContainer, ink = colors.onCorrectContainer, modifier = Modifier.wobbleWhenOn(true))
            } else {
                SmallButton(
                    text = if (permission == PhonePermission.AUTOSTART) "Show me" else "Allow",
                    onClick = onAllow,
                )
            }
        }
    }
}

private fun PhonePermission.title(): String = when (this) {
    PhonePermission.NOTIFICATIONS -> "Notifications"
    PhonePermission.EXACT_ALARMS -> "Exact alarms"
    PhonePermission.LOCK_SCREEN -> "Show over lock screen"
    PhonePermission.BATTERY -> "Battery: no limits"
    PhonePermission.AUTOSTART -> "Autostart"
    PhonePermission.ALARMS -> "Alarms"
}

private fun PhonePermission.subtitle(state: OnboardingState, autostartHint: String): String = when (this) {
    PhonePermission.NOTIFICATIONS -> "So the alarm can appear on screen"
    PhonePermission.EXACT_ALARMS -> {
        val late = (state.hour * 60 + state.minute + 4).mod(24 * 60)
        fun hhmm(minutes: Int) = "${(minutes / 60).toString().padStart(2, '0')}:${(minutes % 60).toString().padStart(2, '0')}"
        "Rings at ${hhmm(state.hour * 60 + state.minute)}, not ${hhmm(late)}"
    }
    PhonePermission.LOCK_SCREEN -> "So your card opens the moment it rings"
    PhonePermission.BATTERY -> "Stops the phone from putting Sunup to sleep"
    PhonePermission.AUTOSTART -> autostartHint
    PhonePermission.ALARMS -> "So Sunup rings like the Clock app, even in silent mode"
}

@Composable
private fun RegionChip(title: String, on: Boolean, onClick: () -> Unit) {
    val colors = SunupTheme.colors
    SunupRaised(
        face = if (on) colors.indigo else colors.surface,
        edge = if (on) colors.indigoShadow else colors.border,
        outline = if (on) null else colors.border,
        shape = SunupTheme.shapes.pill,
        onClick = onClick,
        role = Role.RadioButton,
        contentAlignment = Alignment.Center,
        contentPadding = PaddingValues(horizontal = SunupTheme.spacing.lg),
        modifier = Modifier
            .heightIn(min = SunupTheme.sizes.minTouchTarget)
            .wobbleWhenOn(on)
            .semantics { selected = on },
    ) {
        Text(title, style = SunupTheme.typography.body, color = if (on) colors.onIndigo else colors.ink)
    }
}

@Composable
private fun SmallButton(text: String, onClick: () -> Unit) {
    val colors = SunupTheme.colors
    SunupRaised(
        face = colors.indigo,
        edge = colors.indigoShadow,
        shape = SunupTheme.shapes.button,
        onClick = onClick,
        contentAlignment = Alignment.Center,
        contentPadding = PaddingValues(horizontal = SunupTheme.spacing.md),
        modifier = Modifier.heightIn(min = SunupTheme.sizes.minTouchTarget),
    ) {
        Text(text, style = SunupTheme.typography.label, color = colors.onIndigo)
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = SunupTheme.typography.bodySmall, color = SunupTheme.colors.inkMuted)
}

@Composable
private fun Problem(text: String) {
    val colors = SunupTheme.colors
    Text(
        text,
        style = SunupTheme.typography.bodySmall,
        color = colors.onWrongContainer,
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.wrongContainer, SunupTheme.shapes.card)
            .padding(SunupTheme.spacing.md)
            .semantics { liveRegion = LiveRegionMode.Polite },
    )
}

