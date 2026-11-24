package dev.victorc.sunup.feature.friends.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.victorc.sunup.core.designsystem.components.Pip
import dev.victorc.sunup.core.designsystem.components.PipMood
import dev.victorc.sunup.core.designsystem.components.SunupButton
import dev.victorc.sunup.core.designsystem.components.SunupButtonStyle
import dev.victorc.sunup.core.designsystem.components.SunupFieldLabel
import dev.victorc.sunup.core.designsystem.components.SunupSheet
import dev.victorc.sunup.core.designsystem.components.SunupTextButton
import dev.victorc.sunup.core.designsystem.motion.riseIn
import dev.victorc.sunup.core.designsystem.theme.SunupTheme
import dev.victorc.sunup.core.domain.account.AccountState
import dev.victorc.sunup.core.domain.account.AvatarColor
import dev.victorc.sunup.core.domain.friends.Person
import org.koin.compose.viewmodel.koinViewModel

/** The Friends tab (mockups 12, M8, M9, without what part 2 adds: duels). */
@Composable
fun FriendsRoot(onAddFriend: () -> Unit, onOpenAccount: (AccountState) -> Unit) {
    val viewModel = koinViewModel<FriendsViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val add by rememberUpdatedState(onAddFriend)
    val openAccount by rememberUpdatedState(onOpenAccount)

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                FriendsEvent.OpenAddFriend -> add()
                is FriendsEvent.OpenAccount -> openAccount(event.account)
            }
        }
    }
    // Coming back to the tab reads again (when the last look is more than a minute old).
    LifecycleEventEffect(Lifecycle.Event.ON_START) { viewModel.onAction(FriendsAction.OnShown) }
    FriendsScreen(state, viewModel::onAction)
}

@Composable
fun FriendsScreen(state: FriendsState, onAction: (FriendsAction) -> Unit) {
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
        TitleRow(
            refreshing = state.loading,
            showRefresh = state.view == FriendsView.LIST || state.view == FriendsView.NO_FRIENDS,
            onRefresh = { onAction(FriendsAction.OnRefresh) },
        )
        when (state.view) {
            FriendsView.LOADING -> LoadingBody(state, onAction)
            FriendsView.SIGNED_OUT -> SignedOutBody(onAction)
            FriendsView.NEEDS_PROFILE -> NeedsProfileBody(onAction)
            FriendsView.NO_FRIENDS -> {
                Requests(state, onAction)
                state.message?.let { FriendsMessage(it) }
                NoFriendsBody(onAction)
            }
            FriendsView.LIST -> ListBody(state, onAction)
        }
    }

    state.menuFor?.let { FriendMenu(it, state.confirmingBlock, onAction) }
}

@Composable
private fun TitleRow(refreshing: Boolean, showRefresh: Boolean, onRefresh: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "Friends",
            style = SunupTheme.typography.headline,
            color = SunupTheme.colors.ink,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
        if (showRefresh) {
            Box(
                modifier = Modifier
                    .heightIn(min = SunupTheme.sizes.minTouchTarget)
                    .clip(SunupTheme.shapes.button)
                    .clickable(enabled = !refreshing, role = Role.Button, onClick = onRefresh)
                    .padding(horizontal = SunupTheme.spacing.sm),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (refreshing) "Refreshing…" else "Refresh",
                    style = SunupTheme.typography.body,
                    color = if (refreshing) SunupTheme.colors.inkMuted else SunupTheme.colors.indigo,
                )
            }
        }
    }
}

@Composable
private fun LoadingBody(state: FriendsState, onAction: (FriendsAction) -> Unit) {
    val message = state.message
    if (message == null) {
        Text("Looking for your friends…", style = SunupTheme.typography.body, color = SunupTheme.colors.inkMuted)
    } else {
        FriendsMessage(message)
        SunupButton("Try again", onClick = { onAction(FriendsAction.OnRefresh) }, modifier = Modifier.fillMaxWidth())
    }
}

/** Mockup M8: what the tab will show, as an example, and the way to an account. */
@Composable
private fun SignedOutBody(onAction: (FriendsAction) -> Unit) {
    val colors = SunupTheme.colors
    val spacing = SunupTheme.spacing
    Box(Modifier.riseIn(0)) {
        FriendsCard(Modifier.clearAndSetSemantics { contentDescription = "Example: Mia is up at 06:52, Jonas is not up yet, Sara is up at 07:10." }) {
            ExampleRow(Person("mia", "Mia", "mia", AvatarColor.LEAF), "Mia · Up at 06:52", up = true)
            FriendsDivider()
            ExampleRow(Person("jonas", "Jonas", "jonas", AvatarColor.SKY), "Jonas · Not up yet", up = false)
            FriendsDivider()
            ExampleRow(Person("sara", "Sara", "sara", AvatarColor.PEACH), "Sara · Up at 07:10", up = true)
        }
        Text(
            "Example",
            style = SunupTheme.typography.label,
            color = colors.surface,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(spacing.md)
                .background(colors.ink, SunupTheme.shapes.pill)
                .padding(horizontal = spacing.sm, vertical = spacing.xs),
        )
    }
    Column(Modifier.riseIn(1), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        Text("Wake up together", style = SunupTheme.typography.headline, color = colors.ink)
        Text(
            "See who's up this morning and race a friend in a morning duel. Friends need a free Sunup account.",
            style = SunupTheme.typography.body,
            color = colors.inkMuted,
        )
    }
    Column(Modifier.riseIn(2), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        SunupButton("Make an account", onClick = { onAction(FriendsAction.OnOpenAccount) }, modifier = Modifier.fillMaxWidth())
        SunupTextButton("I already have one · Sign in", onClick = { onAction(FriendsAction.OnOpenAccount) })
    }
}

@Composable
private fun ExampleRow(person: Person, text: String, up: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SunupTheme.spacing.lg, vertical = SunupTheme.spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SunupTheme.spacing.md),
    ) {
        FriendAvatar(person, size = SunupTheme.sizes.minTouchTarget * 0.8f, up = up)
        Text(text, style = SunupTheme.typography.body, color = SunupTheme.colors.ink)
    }
}

@Composable
private fun NeedsProfileBody(onAction: (FriendsAction) -> Unit) {
    val spacing = SunupTheme.spacing
    Column(
        Modifier
            .fillMaxWidth()
            .riseIn(0),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.lg),
    ) {
        Pip(mood = PipMood.AWAKE, size = SunupTheme.sizes.pipHero * 0.7f)
        Text(
            "Finish your profile so friends can find you",
            style = SunupTheme.typography.title,
            color = SunupTheme.colors.ink,
            textAlign = TextAlign.Center,
        )
        SunupButton("Set up my profile", onClick = { onAction(FriendsAction.OnOpenAccount) }, modifier = Modifier.fillMaxWidth())
    }
}

/** Mockup M9. */
@Composable
private fun NoFriendsBody(onAction: (FriendsAction) -> Unit) {
    val colors = SunupTheme.colors
    val spacing = SunupTheme.spacing
    Column(
        Modifier
            .fillMaxWidth()
            .riseIn(0),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        Pip(mood = PipMood.HAPPY, size = SunupTheme.sizes.pipHero * 0.7f)
        Text("No friends yet", style = SunupTheme.typography.headline, color = colors.ink, textAlign = TextAlign.Center)
        Text(
            "Waking up is easier together. Invite someone who's learning too.",
            style = SunupTheme.typography.body,
            color = colors.inkMuted,
            textAlign = TextAlign.Center,
        )
    }
    FriendsCard(Modifier.riseIn(1)) {
        Step(1, "Send them your invite link")
        FriendsDivider()
        Step(2, "They open it and make an account")
        FriendsDivider()
        Step(3, "Each morning you see who woke up")
    }
    Column(Modifier.riseIn(2), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        SunupButton("Share invite link", onClick = { onAction(FriendsAction.OnAddFriend) }, modifier = Modifier.fillMaxWidth())
        SunupTextButton("Find by username", onClick = { onAction(FriendsAction.OnAddFriend) })
    }
}

@Composable
private fun Step(number: Int, text: String) {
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
        Text(text, style = SunupTheme.typography.body, color = colors.ink)
    }
}

/** Mockup 12: requests on top, then this morning. */
@Composable
private fun ListBody(state: FriendsState, onAction: (FriendsAction) -> Unit) {
    val spacing = SunupTheme.spacing
    Requests(state, onAction)
    state.message?.let { FriendsMessage(it) }
    Column(Modifier.riseIn(1), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        SunupFieldLabel("This morning")
        state.friends.forEach { row -> FriendRow(row, onClick = { onAction(FriendsAction.OnFriendMenu(row.person)) }) }
    }
    SunupButton(
        "Add a friend",
        onClick = { onAction(FriendsAction.OnAddFriend) },
        modifier = Modifier
            .fillMaxWidth()
            .riseIn(2),
    )
}

@Composable
private fun Requests(state: FriendsState, onAction: (FriendsAction) -> Unit) {
    if (state.requests.isEmpty()) return
    val colors = SunupTheme.colors
    val spacing = SunupTheme.spacing
    Column(Modifier.riseIn(0), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        SunupFieldLabel("Requests")
        state.requests.forEach { request ->
            FriendsCard {
                Column(
                    Modifier.padding(horizontal = spacing.lg, vertical = spacing.md),
                    verticalArrangement = Arrangement.spacedBy(spacing.md),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.md),
                    ) {
                        FriendAvatar(request.person, size = SunupTheme.sizes.minTouchTarget * 0.8f)
                        Text(
                            request.text,
                            style = SunupTheme.typography.body,
                            color = colors.ink,
                            modifier = Modifier.weight(1f),
                        )
                        if (!request.incoming) {
                            PillButton(
                                "Cancel",
                                face = colors.indigoContainer,
                                ink = colors.indigo,
                                onClick = if (state.busy) null else ({ onAction(FriendsAction.OnCancelRequest(request.person.userId)) }),
                                onClickLabel = "Cancel the request to ${request.person.name}",
                            )
                        }
                    }
                    if (request.incoming) {
                        Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                            SunupButton(
                                "Accept",
                                onClick = { onAction(FriendsAction.OnAccept(request.person.userId)) },
                                enabled = !state.busy,
                                modifier = Modifier.weight(1f),
                            )
                            SunupButton(
                                "Decline",
                                onClick = { onAction(FriendsAction.OnDecline(request.person.userId)) },
                                style = SunupButtonStyle.Secondary,
                                enabled = !state.busy,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FriendRow(row: FriendRowUi, onClick: () -> Unit) {
    val colors = SunupTheme.colors
    val spacing = SunupTheme.spacing
    FriendsCard(onClick = onClick, onClickLabel = "Options for ${row.person.name}") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.lg, vertical = spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            FriendAvatar(row.person, size = SunupTheme.sizes.minTouchTarget, up = row.up)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    Text(row.person.name, style = SunupTheme.typography.title, color = colors.ink)
                    if (row.crown) Crown(size = spacing.xl)
                }
                if (row.line.isNotEmpty()) {
                    Text(row.line, style = SunupTheme.typography.bodySmall, color = colors.inkMuted)
                }
            }
            Text("···", style = SunupTheme.typography.title, color = colors.inkMuted)
        }
    }
}

/** Remove friend, or Block (asked first). */
@Composable
private fun FriendMenu(person: Person, confirmingBlock: Boolean, onAction: (FriendsAction) -> Unit) {
    val colors = SunupTheme.colors
    SunupSheet(title = person.name, onDismiss = { onAction(FriendsAction.OnCloseMenu) }) {
        if (!confirmingBlock) {
            Text("@${person.username}", style = SunupTheme.typography.body, color = colors.inkMuted)
            SunupButton(
                "Remove friend",
                onClick = { close { onAction(FriendsAction.OnRemove) } },
                style = SunupButtonStyle.Secondary,
                modifier = Modifier.fillMaxWidth(),
            )
            SunupTextButton("Block", onClick = { onAction(FriendsAction.OnBlock) }, color = colors.wrong)
            SunupTextButton("Cancel", onClick = { close { onAction(FriendsAction.OnCloseMenu) } })
        } else {
            Text(
                "Block ${person.name}? They won't be able to find you or add you, and won't be told.",
                style = SunupTheme.typography.body,
                color = colors.ink,
            )
            SunupButton(
                "Block",
                onClick = { close { onAction(FriendsAction.OnConfirmBlock) } },
                style = SunupButtonStyle.Danger,
                modifier = Modifier.fillMaxWidth(),
            )
            SunupTextButton("Cancel", onClick = { close { onAction(FriendsAction.OnCloseMenu) } })
        }
    }
}
