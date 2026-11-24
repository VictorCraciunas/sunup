package dev.victorc.sunup.feature.friends.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.victorc.sunup.core.designsystem.components.Pip
import dev.victorc.sunup.core.designsystem.components.PipMood
import dev.victorc.sunup.core.designsystem.components.SunupButton
import dev.victorc.sunup.core.designsystem.components.SunupFieldLabel
import dev.victorc.sunup.core.designsystem.components.SunupTextButton
import dev.victorc.sunup.core.designsystem.components.SunupTopBar
import dev.victorc.sunup.core.designsystem.motion.riseIn
import dev.victorc.sunup.core.designsystem.theme.SunupTheme
import dev.victorc.sunup.core.domain.duel.SendOutcome
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** Challenge a friend for tomorrow (mockup 17, the duel only). [deckName]: Rematch's deck. */
@Composable
fun ChallengeRoot(friendId: String, friendName: String, deckName: String?, onClose: () -> Unit) {
    val viewModel = koinViewModel<ChallengeViewModel>(key = "challenge-$friendId-$deckName") {
        parametersOf(friendId, friendName, deckName)
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val close by rememberUpdatedState(onClose)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                ChallengeEvent.Close -> close()
            }
        }
    }
    ChallengeScreen(state, viewModel::onAction)
}

@Composable
fun ChallengeScreen(state: ChallengeState, onAction: (ChallengeAction) -> Unit) {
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
        SunupTopBar(title = "Challenge ${state.friendName}", onBack = { onAction(ChallengeAction.OnBack) })
        val sent = state.sent
        if (sent != null) {
            Sent(state, sent, onAction)
            return@Column
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .riseIn(0)
                .background(colors.indigo, SunupTheme.shapes.card)
                .padding(spacing.lg),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            Text("Morning duel · tomorrow", style = SunupTheme.typography.title, color = colors.onIndigo)
            Text(
                "Same 3 cards for both of you. Right first time wins; if it's a tie, the faster one.",
                style = SunupTheme.typography.bodySmall,
                color = colors.onNightMuted,
            )
        }

        Column(Modifier.riseIn(1), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            SunupFieldLabel("Pick a deck")
            if (!state.loading && state.decks.isEmpty()) {
                Text("Make a deck first: a duel uses 3 cards from it.", style = SunupTheme.typography.body, color = colors.inkMuted)
            }
            FriendsCard {
                state.decks.forEachIndexed { index, deck ->
                    if (index > 0) FriendsDivider()
                    DeckRow(deck, selected = deck.id == state.deckId, onClick = { onAction(ChallengeAction.OnPickDeck(deck.id)) })
                }
            }
        }

        if (state.questions.isNotEmpty()) {
            Column(Modifier.riseIn(2), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                SunupFieldLabel("The 3 cards")
                FriendsCard {
                    state.questions.forEachIndexed { index, question ->
                        if (index > 0) FriendsDivider()
                        QuestionRow(index + 1, question, trailing = null)
                    }
                }
                SunupTextButton("Other cards", onClick = { onAction(ChallengeAction.OnShuffle) })
            }
        }

        state.message?.let { FriendsMessage(it) }
        Text(
            state.alarmTime?.let { "Plays in your $it wake-up" } ?: "You have no alarm tomorrow",
            style = SunupTheme.typography.body,
            color = if (state.alarmTime == null) colors.wrong else colors.inkMuted,
        )
        SunupButton(
            if (state.sending) "Sending…" else "Challenge ${state.friendName}",
            onClick = { onAction(ChallengeAction.OnSend) },
            enabled = state.canSend,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun Sent(state: ChallengeState, sent: SendOutcome, onAction: (ChallengeAction) -> Unit) {
    val colors = SunupTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .riseIn(0),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(SunupTheme.spacing.md),
    ) {
        Pip(mood = PipMood.HAPPY, size = SunupTheme.sizes.pipHero * 0.7f)
        Text("Challenge sent", style = SunupTheme.typography.headline, color = colors.ink, textAlign = TextAlign.Center)
        Text(
            if (sent == SendOutcome.ACCEPTED) {
                "${state.friendName} accepts challenges automatically"
            } else {
                "Arrives in ${state.friendName}'s wake-up tomorrow · they accept it tonight"
            },
            style = SunupTheme.typography.body,
            color = colors.inkMuted,
            textAlign = TextAlign.Center,
        )
        state.alarmTime?.let {
            Text("Plays in your $it wake-up", style = SunupTheme.typography.body, color = colors.inkMuted, textAlign = TextAlign.Center)
        }
        SunupButton("Done", onClick = { onAction(ChallengeAction.OnBack) }, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun DeckRow(deck: DeckChoiceUi, selected: Boolean, onClick: () -> Unit) {
    val colors = SunupTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { this.selected = selected }
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = SunupTheme.spacing.lg, vertical = SunupTheme.spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SunupTheme.spacing.md),
    ) {
        Text(deck.name, style = SunupTheme.typography.title, color = colors.ink, modifier = Modifier.weight(1f))
        Box(
            Modifier
                .size(SunupTheme.spacing.xl)
                .background(if (selected) colors.indigo else colors.track, SunupTheme.shapes.pill),
        )
    }
}

/** One question in a list: "1  la almohada", with something on the right (a time, ✓ / ✗). */
@Composable
internal fun QuestionRow(number: Int, question: String, trailing: String?) {
    val colors = SunupTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SunupTheme.spacing.lg, vertical = SunupTheme.spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SunupTheme.spacing.md),
    ) {
        Box(
            Modifier
                .size(SunupTheme.spacing.xxl + SunupTheme.spacing.xs)
                .background(colors.sunSoft, SunupTheme.shapes.pill),
            contentAlignment = Alignment.Center,
        ) {
            Text("$number", style = SunupTheme.typography.label, color = colors.onSunSoft)
        }
        Text(question, style = SunupTheme.typography.body, color = colors.ink, modifier = Modifier.weight(1f))
        trailing?.let { Text(it, style = SunupTheme.typography.bodySmall, color = colors.inkMuted) }
    }
}
