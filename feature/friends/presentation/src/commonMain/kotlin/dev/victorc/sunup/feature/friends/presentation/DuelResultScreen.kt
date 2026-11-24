package dev.victorc.sunup.feature.friends.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.victorc.sunup.core.designsystem.components.SunupAvatar
import dev.victorc.sunup.core.designsystem.components.SunupButton
import dev.victorc.sunup.core.designsystem.components.SunupButtonStyle
import dev.victorc.sunup.core.designsystem.components.SunupFieldLabel
import dev.victorc.sunup.core.designsystem.components.SunupTopBar
import dev.victorc.sunup.core.designsystem.motion.riseIn
import dev.victorc.sunup.core.designsystem.theme.SunupTheme
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** The morning duel's result (mockup 19, without Share). */
@Composable
fun DuelResultRoot(duelId: String, onRematch: (friendId: String, name: String, deckName: String) -> Unit, onClose: () -> Unit) {
    val viewModel = koinViewModel<DuelResultViewModel>(key = "result-$duelId") { parametersOf(duelId) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val rematch by rememberUpdatedState(onRematch)
    val close by rememberUpdatedState(onClose)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is DuelResultEvent.OpenChallenge -> rematch(event.friendId, event.name, event.deckName)
                DuelResultEvent.Close -> close()
            }
        }
    }
    DuelResultScreen(state, viewModel::onAction)
}

@Composable
fun DuelResultScreen(state: DuelResultState, onAction: (DuelResultAction) -> Unit) {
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
        SunupTopBar(title = "Morning duel", onBack = { onAction(DuelResultAction.OnBack) })
        when (state.phase) {
            DuelResultPhase.LOADING -> Text("Looking up the duel…", style = SunupTheme.typography.body, color = colors.inkMuted)
            DuelResultPhase.GONE -> Text("This duel isn't there anymore.", style = SunupTheme.typography.body, color = colors.inkMuted)
            DuelResultPhase.PROBLEM -> {
                state.message?.let { FriendsMessage(it) }
                SunupButton("Try again", onClick = { onAction(DuelResultAction.OnRetry) }, modifier = Modifier.fillMaxWidth())
            }
            DuelResultPhase.SHOWN -> Shown(state, onAction)
        }
    }
}

@Composable
private fun Shown(state: DuelResultState, onAction: (DuelResultAction) -> Unit) {
    val colors = SunupTheme.colors
    val spacing = SunupTheme.spacing
    Column(Modifier.riseIn(0), verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        Text(state.header, style = SunupTheme.typography.bodySmall, color = colors.inkMuted)
        Text(state.headline, style = SunupTheme.typography.headline, color = colors.ink, modifier = Modifier.semantics { heading() })
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .riseIn(1),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Side(state.me, face = colors.sunSoft, ink = colors.onSunSoft)
        Text("VS", style = SunupTheme.typography.label, color = colors.inkMuted)
        Side(state.them, face = colors.daySky, ink = colors.indigo)
    }
    state.lead?.let {
        Text(
            it,
            style = SunupTheme.typography.label,
            color = colors.indigo,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .riseIn(2)
                .background(colors.indigoContainer, SunupTheme.shapes.pill)
                .padding(vertical = spacing.sm),
        )
    }
    Column(Modifier.riseIn(3), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        SunupFieldLabel("The 3 cards")
        FriendsCard {
            state.cards.forEachIndexed { index, card ->
                if (index > 0) FriendsDivider()
                CardRow(index + 1, card, state.them.name)
            }
        }
    }
    state.ggFromThem?.let { Text(it, style = SunupTheme.typography.body, color = colors.onCorrectContainer) }
    state.message?.let { FriendsMessage(it) }
    if (state.decided) {
        SunupButton("Rematch tomorrow", onClick = { onAction(DuelResultAction.OnRematch) }, modifier = Modifier.fillMaxWidth())
        SunupButton(
            if (state.ggSent) "GG sent!" else "Send GG",
            onClick = { onAction(DuelResultAction.OnSendGg) },
            style = SunupButtonStyle.Secondary,
            enabled = !state.ggSent,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun RowScope.Side(side: DuelSideUi, face: androidx.compose.ui.graphics.Color, ink: androidx.compose.ui.graphics.Color) {
    val person = side.person
    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .background(face, SunupTheme.shapes.card)
            .padding(SunupTheme.spacing.md)
            .clearAndSetSemantics { contentDescription = "${side.name}: ${side.score}, ${side.detail}" },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(SunupTheme.spacing.xs),
    ) {
        if (person != null) {
            FriendAvatar(person, size = SunupTheme.sizes.minTouchTarget)
        } else {
            SunupAvatar(letter = "Y", face = SunupTheme.colors.sun, ink = SunupTheme.colors.onSun, size = SunupTheme.sizes.minTouchTarget)
        }
        Text(side.name, style = SunupTheme.typography.title, color = ink)
        Text(side.score, style = SunupTheme.typography.headline, color = ink)
        Text(side.detail, style = SunupTheme.typography.bodySmall, color = ink, textAlign = TextAlign.Center)
    }
}

@Composable
private fun CardRow(number: Int, card: DuelCardRowUi, theirName: String) {
    val colors = SunupTheme.colors
    fun mark(right: Boolean?) = when (right) {
        true -> "✓"
        false -> "✗"
        null -> "·"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SunupTheme.spacing.lg, vertical = SunupTheme.spacing.md)
            .clearAndSetSemantics {
                contentDescription = buildString {
                    append("Card $number: ${card.question}")
                    card.answer?.let { append(", answer $it") }
                    card.mine?.let { append(if (it) ", you right" else ", you wrong") }
                    card.theirs?.let { append(if (it) ", $theirName right" else ", $theirName wrong") }
                }
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SunupTheme.spacing.md),
    ) {
        Column(Modifier.weight(1f)) {
            Text(card.question, style = SunupTheme.typography.body, color = colors.ink)
            card.answer?.let { Text(it, style = SunupTheme.typography.bodySmall, color = colors.inkMuted) }
        }
        Text(mark(card.mine), style = SunupTheme.typography.title, color = if (card.mine == false) colors.wrong else colors.correct)
        Text(mark(card.theirs), style = SunupTheme.typography.title, color = if (card.theirs == false) colors.wrong else colors.correct)
    }
}
