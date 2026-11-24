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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.victorc.sunup.core.designsystem.components.SunupButton
import dev.victorc.sunup.core.designsystem.components.SunupFieldLabel
import dev.victorc.sunup.core.designsystem.components.SunupTextButton
import dev.victorc.sunup.core.designsystem.components.SunupTextField
import dev.victorc.sunup.core.designsystem.components.SunupTopBar
import dev.victorc.sunup.core.designsystem.motion.riseIn
import dev.victorc.sunup.core.designsystem.theme.SunupTheme
import dev.victorc.sunup.core.domain.friends.Relation
import org.koin.compose.viewmodel.koinViewModel

/** Add a friend (mockup M5): share your invite, or find someone by username. */
@Composable
fun AddFriendRoot(onOpenInvite: (code: String) -> Unit, onBack: () -> Unit) {
    val viewModel = koinViewModel<AddFriendViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val share = rememberShareText()
    val invite by rememberUpdatedState(onOpenInvite)
    val back by rememberUpdatedState(onBack)

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is AddFriendEvent.OpenInvite -> invite(event.code)
                is AddFriendEvent.Share -> share(event.text)
                AddFriendEvent.Back -> back()
            }
        }
    }
    AddFriendScreen(state, viewModel::onAction)
}

@Composable
fun AddFriendScreen(state: AddFriendState, onAction: (AddFriendAction) -> Unit) {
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
        SunupTopBar(title = "Add a friend", onBack = { onAction(AddFriendAction.OnBack) })

        InviteCard(state.code, Modifier.riseIn(0))
        state.codeMessage?.let { message ->
            FriendsMessage(message)
            SunupTextButton("Try again", onClick = { onAction(AddFriendAction.OnRetryCode) })
        }
        SunupButton(
            "Share invite link",
            onClick = { onAction(AddFriendAction.OnShare) },
            enabled = state.code != null,
            modifier = Modifier
                .fillMaxWidth()
                .riseIn(1),
        )

        Column(Modifier.riseIn(2), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            SunupFieldLabel("Or find them by username")
            SunupTextField(
                value = state.query,
                onValueChange = { onAction(AddFriendAction.OnQuery(it)) },
                label = null,
                placeholder = "Username, or an invite code",
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Ascii,
                    imeAction = ImeAction.Search,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            if (state.searching) {
                Text("Looking…", style = SunupTheme.typography.bodySmall, color = colors.inkMuted)
            }
            state.message?.let { FriendsMessage(it) }
            if (state.results.isNotEmpty()) {
                FriendsCard {
                    state.results.forEachIndexed { index, row ->
                        if (index > 0) FriendsDivider()
                        FoundRow(row, onAdd = { onAction(AddFriendAction.OnAdd(row.person.userId)) })
                    }
                }
            } else if (state.searched && !state.searching) {
                Text(
                    "Nobody found. Check the username, or send them your invite link.",
                    style = SunupTheme.typography.bodySmall,
                    color = colors.inkMuted,
                )
            }
        }

        Text(
            "They have to accept before you're friends.",
            style = SunupTheme.typography.bodySmall,
            color = colors.inkMuted,
        )
    }
}

@Composable
private fun InviteCard(code: String?, modifier: Modifier) {
    val colors = SunupTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.indigo, SunupTheme.shapes.card)
            .padding(SunupTheme.spacing.lg),
        verticalArrangement = Arrangement.spacedBy(SunupTheme.spacing.sm),
    ) {
        Text("Invite someone to wake up with you", style = SunupTheme.typography.body, color = colors.onIndigo)
        Text(
            code ?: "SUN-······",
            style = SunupTheme.typography.display,
            color = colors.onIndigo,
            modifier = Modifier.semantics { contentDescription = code?.let { "Your invite code: $it" } ?: "Your invite code is loading" },
        )
        Text("The link opens Sunup and asks them to add you.", style = SunupTheme.typography.bodySmall, color = colors.onNightMuted)
    }
}

@Composable
private fun FoundRow(row: FoundRowUi, onAdd: () -> Unit) {
    val colors = SunupTheme.colors
    val spacing = SunupTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.lg, vertical = spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        FriendAvatar(row.person, size = SunupTheme.sizes.minTouchTarget * 0.8f)
        Column(Modifier.weight(1f)) {
            Text(row.person.name, style = SunupTheme.typography.title, color = colors.ink)
            Text(row.detail, style = SunupTheme.typography.bodySmall, color = colors.inkMuted)
        }
        when {
            row.adding -> PillButton("Adding…", face = colors.track, ink = colors.inkMuted, onClick = null)
            row.relation == Relation.REQUESTED -> PillButton("Requested", face = colors.track, ink = colors.inkMuted, onClick = null)
            row.relation == Relation.FRIEND -> PillButton("Friends", face = colors.correctContainer, ink = colors.onCorrectContainer, onClick = null)
            else -> PillButton("Add", face = colors.sun, ink = colors.onSun, onClick = onAdd, onClickLabel = "Add ${row.person.name}")
        }
    }
}
