package dev.victorc.sunup.feature.friends.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.victorc.sunup.core.designsystem.components.Pip
import dev.victorc.sunup.core.designsystem.components.PipMood
import dev.victorc.sunup.core.designsystem.components.SunupButton
import dev.victorc.sunup.core.designsystem.components.SunupButtonStyle
import dev.victorc.sunup.core.designsystem.components.SunupSheet
import dev.victorc.sunup.core.designsystem.components.SunupTextButton
import dev.victorc.sunup.core.designsystem.components.SunupTopBar
import dev.victorc.sunup.core.designsystem.motion.riseIn
import dev.victorc.sunup.core.designsystem.theme.SunupTheme
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** A challenge from a friend (mockup 18). */
@Composable
fun IncomingDuelRoot(duelId: String, onClose: () -> Unit) {
    val viewModel = koinViewModel<IncomingDuelViewModel>(key = "incoming-$duelId") { parametersOf(duelId) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val close by rememberUpdatedState(onClose)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                IncomingEvent.Close -> close()
            }
        }
    }
    IncomingDuelScreen(state, viewModel::onAction)
}

@Composable
fun IncomingDuelScreen(state: IncomingState, onAction: (IncomingAction) -> Unit) {
    val colors = SunupTheme.colors
    val spacing = SunupTheme.spacing
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.screen, vertical = spacing.lg),
        verticalArrangement = Arrangement.spacedBy(spacing.lg),
    ) {
        SunupTopBar(title = "Morning duel", onBack = { onAction(IncomingAction.OnClose) })
        when (state.phase) {
            IncomingPhase.LOADING -> Text("Looking up the challenge…", style = SunupTheme.typography.body, color = colors.inkMuted)
            IncomingPhase.ASK -> Ask(state, onAction)
            IncomingPhase.ACCEPTED -> Done(
                title = state.alarmTime?.let { "Added to your $it wake-up" } ?: "Accepted",
                detail = "${state.name}'s 3 cards replace your usual ones ${state.dayWord}. ${state.name} sees your score when you're up.",
                mood = PipMood.SLEEPY,
                button = "Good night",
                onButton = { onAction(IncomingAction.OnClose) },
            )
            IncomingPhase.DECLINED -> {
                Done(
                    title = "No problem",
                    detail = "${state.name} won't be told. Your usual cards stay on for ${state.dayWord}.",
                    mood = PipMood.AWAKE,
                    button = "Good night",
                    onButton = { onAction(IncomingAction.OnClose) },
                )
                SunupTextButton("Undo", onClick = { onAction(IncomingAction.OnAccept) })
            }
            IncomingPhase.GONE -> Done(
                title = "This challenge isn't there anymore",
                detail = "It was taken back, or its morning is over.",
                mood = PipMood.AWAKE,
                button = "OK",
                onButton = { onAction(IncomingAction.OnClose) },
            )
            IncomingPhase.PROBLEM -> {
                state.message?.let { FriendsMessage(it) }
                SunupButton("Try again", onClick = { onAction(IncomingAction.OnRetry) }, modifier = Modifier.fillMaxWidth())
            }
        }
        if (state.phase != IncomingPhase.PROBLEM) state.message?.let { FriendsMessage(it) }
    }

    if (state.confirmingBlock) {
        SunupSheet(title = "Block ${state.name}?", onDismiss = { onAction(IncomingAction.OnCancelBlock) }) {
            Text(
                "They won't be able to find you, add you or challenge you, and won't be told.",
                style = SunupTheme.typography.body,
                color = colors.ink,
            )
            SunupButton(
                "Block",
                onClick = { close { onAction(IncomingAction.OnConfirmBlock) } },
                style = SunupButtonStyle.Danger,
                modifier = Modifier.fillMaxWidth(),
            )
            SunupTextButton("Cancel", onClick = { close { onAction(IncomingAction.OnCancelBlock) } })
        }
    }
}

@Composable
private fun Ask(state: IncomingState, onAction: (IncomingAction) -> Unit) {
    val colors = SunupTheme.colors
    val spacing = SunupTheme.spacing
    Text(state.title, style = SunupTheme.typography.title, color = colors.ink, modifier = Modifier.riseIn(0))
    FriendsCard(Modifier.riseIn(1)) {
        state.questions.forEachIndexed { index, question ->
            if (index > 0) FriendsDivider()
            QuestionRow(index + 1, question, trailing = state.alarmTime?.let { "answer at $it" })
        }
    }
    FriendsCard(Modifier.riseIn(2)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.lg, vertical = spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Always accept from ${state.name}", style = SunupTheme.typography.body, color = colors.ink, modifier = Modifier.weight(1f))
            Switch(
                checked = state.alwaysAccept,
                onCheckedChange = { onAction(IncomingAction.OnAlwaysAccept(it)) },
                colors = SwitchDefaults.colors(
                    checkedTrackColor = colors.sun,
                    checkedThumbColor = colors.surface,
                    checkedBorderColor = colors.sun,
                    uncheckedTrackColor = colors.track,
                    uncheckedThumbColor = colors.surface,
                    uncheckedBorderColor = colors.border,
                ),
                modifier = Modifier.semantics { contentDescription = "Always accept from ${state.name}" },
            )
        }
    }
    if (state.alarmTime == null) {
        FriendsMessage("You have no alarm ${state.dayWord}")
    }
    SunupButton(
        "Accept for ${state.dayWord}",
        onClick = { onAction(IncomingAction.OnAccept) },
        enabled = state.canAccept,
        modifier = Modifier.fillMaxWidth(),
    )
    SunupButton(
        "Not ${state.dayWord}",
        onClick = { onAction(IncomingAction.OnDecline) },
        style = SunupButtonStyle.Secondary,
        enabled = !state.busy,
        modifier = Modifier.fillMaxWidth(),
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
        SunupTextButton("Block ${state.name}", onClick = { onAction(IncomingAction.OnBlock) }, modifier = Modifier.weight(1f), color = colors.wrong)
        SunupTextButton(
            if (state.reported) "Reported. Thanks" else "Report",
            onClick = { onAction(IncomingAction.OnReport) },
            modifier = Modifier.weight(1f),
            color = colors.inkMuted,
        )
    }
}

@Composable
private fun Done(title: String, detail: String, mood: PipMood, button: String, onButton: () -> Unit) {
    val colors = SunupTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .riseIn(0),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(SunupTheme.spacing.md),
    ) {
        Pip(mood = mood, size = SunupTheme.sizes.pipHero * 0.7f)
        Text(title, style = SunupTheme.typography.headline, color = colors.ink, textAlign = TextAlign.Center)
        Text(detail, style = SunupTheme.typography.body, color = colors.inkMuted, textAlign = TextAlign.Center)
        SunupButton(button, onClick = onButton, modifier = Modifier.fillMaxWidth())
    }
}
