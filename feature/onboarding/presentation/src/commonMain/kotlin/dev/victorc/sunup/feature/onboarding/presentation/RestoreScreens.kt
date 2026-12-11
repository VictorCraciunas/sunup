package dev.victorc.sunup.feature.onboarding.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.victorc.sunup.core.designsystem.components.Pip
import dev.victorc.sunup.core.designsystem.components.PipMood
import dev.victorc.sunup.core.designsystem.components.SunupButton
import dev.victorc.sunup.core.designsystem.components.SunupButtonStyle
import dev.victorc.sunup.core.designsystem.components.SunupSheet
import dev.victorc.sunup.core.designsystem.components.SunupTextButton
import dev.victorc.sunup.core.designsystem.motion.bob
import dev.victorc.sunup.core.designsystem.motion.riseIn
import dev.victorc.sunup.core.designsystem.theme.SunupTheme
import dev.victorc.sunup.core.domain.backup.BackupSummary
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

// TODO(M4): move user-facing text to string resources once localization is set up.

/**
 * "I already have an account", after signing in: the backup found (mockup L2), restoring, the
 * phone's permissions (the first run's own checklist), then "Welcome back!" (L3).
 *
 * In [RestoreMode.REPLACE] it is "Which one do you want to keep?" instead: signed in later on a
 * phone already set up, to an account whose backup came from another phone.
 *
 * @param onLeft Back before restoring: signed out, back to the welcome screen ("Sign out instead" in REPLACE)
 * @param onKept REPLACE: "Keep this phone's" done, or there was no backup after all
 * @param onLater REPLACE: Back before choosing; nothing changed
 */
// BackHandler is marked experimental and "use NavigationEventHandler instead"; it is the one
// that exists on both Android and iOS in this Compose version.
@Suppress("DEPRECATION")
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun RestoreRoot(
    onFinished: () -> Unit,
    onStartFresh: () -> Unit,
    onSignInAgain: () -> Unit,
    onLeft: () -> Unit,
    mode: RestoreMode = RestoreMode.NEW_PHONE,
    onKept: () -> Unit = {},
    onLater: () -> Unit = {},
) {
    val viewModel = koinViewModel<RestoreViewModel> { parametersOf(mode) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val finished by rememberUpdatedState(onFinished)
    val fresh by rememberUpdatedState(onStartFresh)
    val signInAgain by rememberUpdatedState(onSignInAgain)
    val left by rememberUpdatedState(onLeft)
    val kept by rememberUpdatedState(onKept)
    val later by rememberUpdatedState(onLater)

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                RestoreEvent.Finished -> finished()
                RestoreEvent.StartFresh -> fresh()
                RestoreEvent.SignInAgain -> signInAgain()
                RestoreEvent.Left -> left()
                RestoreEvent.Kept -> kept()
                RestoreEvent.Later -> later()
            }
        }
    }
    // The phone's Back is decided by the step: leaving half-way could lose the alarms.
    BackHandler { viewModel.onAction(RestoreAction.OnBack) }

    if (state.phase == RestorePhase.PERMISSIONS) {
        // The same checklist as the first run, with its test alarm. No Back: the backup is in.
        val onboarding = koinViewModel<OnboardingViewModel>()
        val onboardingState by onboarding.state.collectAsStateWithLifecycle()
        PermissionsScreen(
            state = onboardingState,
            onAction = onboarding::onAction,
            onBack = {},
            onContinue = { viewModel.onAction(RestoreAction.OnPermissionsDone) },
            progress = null,
        )
    } else {
        RestoreScreen(state, viewModel::onAction)
    }
}

@Composable
fun RestoreScreen(state: RestoreState, onAction: (RestoreAction) -> Unit) {
    when (state.phase) {
        RestorePhase.FINDING -> Finding(state, onAction)
        RestorePhase.FOUND -> if (state.mode == RestoreMode.REPLACE) Choice(state, onAction) else Found(state, onAction)
        RestorePhase.NONE -> NoBackup(state, onAction)
        RestorePhase.RESTORING -> Working("Restoring…", "Bringing back your decks, cards and mornings.")
        // Shown by RestoreRoot.
        RestorePhase.PERMISSIONS -> Working("One more step", "")
        RestorePhase.SETTING_ALARMS -> Working("Setting your alarms…", "")
        RestorePhase.DONE -> WelcomeBack(state, onAction)
    }
    if (state.confirmingFresh) StartFreshSheet(state, onAction)
    if (state.confirmingKeep) KeepThisPhoneSheet(state, onAction)
}

@Composable
private fun Finding(state: RestoreState, onAction: (RestoreAction) -> Unit) {
    val problem = state.problem
    if (problem == null) {
        Working("Looking for your backup…", "")
        return
    }
    OnboardingFrame(
        progress = null,
        onBack = {},
        centered = true,
        bottom = {
            SunupButton(text = "Try again", onClick = { onAction(RestoreAction.OnTryAgain) }, enabled = !state.busy)
            if (state.mode == RestoreMode.REPLACE) {
                // Nothing changes: the backup stays paused until the choice is made.
                SunupTextButton(text = "Sign out instead", onClick = { onAction(RestoreAction.OnSignOut) })
            } else {
                SunupTextButton(text = "Start fresh instead", onClick = { onAction(RestoreAction.OnStartFresh) })
            }
        },
    ) {
        PipSays("I couldn't reach your backup.", mood = PipMood.SLEEPY)
        Problem(problem)
    }
}

/** Mockup L2, "Found your backup". */
@Composable
private fun Found(state: RestoreState, onAction: (RestoreAction) -> Unit) {
    val summary = state.summary ?: return
    OnboardingFrame(
        progress = null,
        onBack = {},
        bottom = {
            SunupButton(text = "Restore", onClick = { onAction(RestoreAction.OnRestore) }, enabled = !state.busy)
            SunupTextButton(text = "Start fresh instead", onClick = { onAction(RestoreAction.OnStartFresh) })
        },
    ) {
        Title("Found your backup", Modifier.riseIn(0))
        SummaryCard(summary, Modifier.riseIn(1))
        state.problem?.let { Problem(it) }
    }
}

/**
 * "Which one do you want to keep?": the account's backup (from another phone) beside this
 * phone's own, in the look of "Found your backup".
 */
@Composable
private fun Choice(state: RestoreState, onAction: (RestoreAction) -> Unit) {
    val summary = state.summary ?: return
    OnboardingFrame(
        progress = null,
        onBack = {},
        bottom = {
            SunupButton(text = "Use my backup", onClick = { onAction(RestoreAction.OnRestore) }, enabled = !state.busy)
            SunupButton(
                text = "Keep this phone's",
                onClick = { onAction(RestoreAction.OnKeepThisPhone) },
                style = SunupButtonStyle.Secondary,
                enabled = !state.busy,
            )
            SunupTextButton(text = "Sign out instead", onClick = { onAction(RestoreAction.OnSignOut) })
        },
    ) {
        Title("Which one do you want to keep?", Modifier.riseIn(0))
        Row(
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min).riseIn(1),
            horizontalArrangement = Arrangement.spacedBy(SunupTheme.spacing.md),
        ) {
            Side("Your backup", summary, Modifier.weight(1f).fillMaxHeight())
            Side("This phone", state.thisPhone, Modifier.weight(1f).fillMaxHeight())
        }
        state.problem?.let { Problem(it) }
    }
}

/** One side of the choice. [summary] null: this phone's couldn't be read, so no numbers. */
@Composable
private fun Side(title: String, summary: BackupSummary?, modifier: Modifier) {
    val colors = SunupTheme.colors
    Column(
        modifier = modifier
            .background(colors.surface, SunupTheme.shapes.card)
            .border(SunupTheme.sizes.border, colors.border, SunupTheme.shapes.card)
            .padding(SunupTheme.spacing.md)
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(SunupTheme.spacing.xs),
    ) {
        Text(title, style = SunupTheme.typography.title, color = colors.ink)
        if (summary == null) return@Column
        SideFact(summary.decks, if (summary.decks == 1) "deck" else "decks")
        if (summary.cards > 0) SideFact(summary.cards, if (summary.cards == 1) "card" else "cards")
        SideFact(summary.alarms, if (summary.alarms == 1) "alarm" else "alarms")
        SideFact(summary.streak, if (summary.streak == 1) "day streak" else "days streak")
    }
}

@Composable
private fun SideFact(number: Int, words: String) {
    Text("$number $words", style = SunupTheme.typography.bodySmall, color = SunupTheme.colors.inkMuted)
}

@Composable
private fun SummaryCard(summary: BackupSummary, modifier: Modifier) {
    val colors = SunupTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surface, SunupTheme.shapes.card)
            .border(SunupTheme.sizes.border, colors.border, SunupTheme.shapes.card)
            .padding(SunupTheme.spacing.lg),
        verticalArrangement = Arrangement.spacedBy(SunupTheme.spacing.md),
    ) {
        Fact(summary.decks, decksText(summary))
        Fact(summary.alarms, if (summary.alarms == 1) "alarm, set again on this phone" else "alarms, set again on this phone")
        Fact(summary.streak, if (summary.streak == 1) "day streak, and your progress" else "days streak, and your progress")
        Fact(summary.sunrises, if (summary.sunrises == 1) "sunrise in your history" else "sunrises in your history")
    }
}

/** "4 decks, with 312 cards". Map decks' countries come with the app, so they aren't counted as cards. */
private fun decksText(summary: BackupSummary): String {
    val decks = if (summary.decks == 1) "deck" else "decks"
    return when (summary.cards) {
        0 -> decks
        1 -> "$decks, with 1 card"
        else -> "$decks, with ${summary.cards} cards"
    }
}

@Composable
private fun Fact(number: Int, words: String) {
    val colors = SunupTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SunupTheme.spacing.md),
        modifier = Modifier.semantics(mergeDescendants = true) {},
    ) {
        Text("$number", style = SunupTheme.typography.headline, color = colors.indigo)
        Text(words, style = SunupTheme.typography.body, color = colors.ink)
    }
}

/** Mockup L2's other state. */
@Composable
private fun NoBackup(state: RestoreState, onAction: (RestoreAction) -> Unit) {
    OnboardingFrame(
        progress = null,
        onBack = {},
        centered = true,
        bottom = {
            SunupButton(text = "Start fresh", onClick = { onAction(RestoreAction.OnStartFresh) })
            SunupButton(
                text = "Try another email",
                onClick = { onAction(RestoreAction.OnTryAnotherEmail) },
                style = SunupButtonStyle.Secondary,
            )
        },
    ) {
        PipSays("No backup yet", mood = PipMood.SLEEPY)
        Text(
            "There's nothing backed up for ${state.email.ifBlank { "this account" }}. " +
                "If you used another email on your old phone, sign in with that one.",
            style = SunupTheme.typography.body,
            color = SunupTheme.colors.inkMuted,
        )
    }
}

/** Mockup L3, "Welcome back!": the alarms, set again. */
@Composable
private fun WelcomeBack(state: RestoreState, onAction: (RestoreAction) -> Unit) {
    val colors = SunupTheme.colors
    OnboardingFrame(
        progress = null,
        onBack = {},
        bottom = { SunupButton(text = "Done", onClick = { onAction(RestoreAction.OnFinish) }) },
    ) {
        Title("Welcome back!", Modifier.riseIn(0))
        Text(
            "Your decks, streak and progress are back.",
            style = SunupTheme.typography.body,
            color = colors.inkMuted,
            modifier = Modifier.riseIn(1),
        )
        if (state.alarms.isEmpty()) {
            Text("There were no alarms in your backup. Add one on Home.", style = SunupTheme.typography.body, color = colors.ink)
        } else {
            Text("Your alarms, set again", style = SunupTheme.typography.title, color = colors.ink, modifier = Modifier.riseIn(2))
            state.alarms.forEachIndexed { index, alarm -> AlarmLine(alarm, Modifier.riseIn(index + 3)) }
            if (state.alarms.any { it.refused }) {
                Text(
                    "An alarm marked \"not set yet\" couldn't be set on this phone: switch it on in Alarms once Sunup is allowed to ring.",
                    style = SunupTheme.typography.bodySmall,
                    color = colors.inkMuted,
                )
            }
        }
    }
}

@Composable
private fun AlarmLine(alarm: RestoredAlarmUi, modifier: Modifier) {
    val colors = SunupTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surface, SunupTheme.shapes.card)
            .border(SunupTheme.sizes.border, colors.border, SunupTheme.shapes.card)
            .padding(SunupTheme.spacing.md)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SunupTheme.spacing.md),
    ) {
        if (alarm.on) Tick(size = SunupTheme.spacing.xxl) else Text("–", style = SunupTheme.typography.title, color = colors.inkMuted)
        Column(Modifier.weight(1f)) {
            Text(alarm.time, style = SunupTheme.typography.title, color = if (alarm.on) colors.ink else colors.inkMuted)
            Text(
                when {
                    alarm.on -> alarm.days
                    alarm.refused -> "${alarm.days} · not set yet"
                    else -> "${alarm.days} · off"
                },
                style = SunupTheme.typography.bodySmall,
                color = colors.inkMuted,
            )
        }
    }
}

@Composable
private fun Working(title: String, detail: String) {
    OnboardingFrame(progress = null, onBack = {}, centered = true, bottom = {}) {
        Pip(mood = PipMood.AWAKE, size = SunupTheme.sizes.pipHero, modifier = Modifier.bob().align(Alignment.CenterHorizontally))
        Text(
            title,
            style = SunupTheme.typography.headline,
            color = SunupTheme.colors.ink,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (detail.isNotEmpty()) {
            Text(detail, style = SunupTheme.typography.body, color = SunupTheme.colors.inkMuted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun Title(text: String, modifier: Modifier) {
    Text(text, style = SunupTheme.typography.headline, color = SunupTheme.colors.ink, modifier = modifier.semantics { heading() })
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

/** "Keep this phone's" deletes the backup from the old phone, so it asks first. */
@Composable
private fun KeepThisPhoneSheet(state: RestoreState, onAction: (RestoreAction) -> Unit) {
    val colors = SunupTheme.colors
    SunupSheet(title = "Keep this phone's?", onDismiss = { onAction(RestoreAction.OnCancelKeep) }) {
        Text(
            "This deletes the backup from your old phone: its decks, alarms and streak. This phone's are backed up instead. This can't be undone.",
            style = SunupTheme.typography.body,
            color = colors.inkMuted,
        )
        SunupButton(
            text = if (state.busy) "Deleting…" else "Delete the backup",
            onClick = { onAction(RestoreAction.OnConfirmKeep) },
            style = SunupButtonStyle.Danger,
            enabled = !state.busy,
        )
        SunupTextButton(text = "Cancel", onClick = { close { onAction(RestoreAction.OnCancelKeep) } })
    }
}

/** Start fresh deletes the old phone's backup, so it asks first. */
@Composable
private fun StartFreshSheet(state: RestoreState, onAction: (RestoreAction) -> Unit) {
    val colors = SunupTheme.colors
    SunupSheet(title = "Start fresh?", onDismiss = { onAction(RestoreAction.OnCancelStartFresh) }) {
        Text(
            "This deletes the backup from your old phone: its decks, alarms and streak. This can't be undone.",
            style = SunupTheme.typography.body,
            color = colors.inkMuted,
        )
        SunupButton(
            text = if (state.busy) "Deleting…" else "Delete it and start fresh",
            onClick = { onAction(RestoreAction.OnConfirmStartFresh) },
            style = SunupButtonStyle.Danger,
            enabled = !state.busy,
        )
        SunupTextButton(text = "Keep my backup", onClick = { close { onAction(RestoreAction.OnCancelStartFresh) } })
    }
}
