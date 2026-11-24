package dev.victorc.sunup.feature.friends.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.victorc.sunup.core.designsystem.components.Pip
import dev.victorc.sunup.core.designsystem.components.PipMood
import dev.victorc.sunup.core.designsystem.components.SunupButton
import dev.victorc.sunup.core.designsystem.components.SunupTextButton
import dev.victorc.sunup.core.designsystem.components.SunupTopBar
import dev.victorc.sunup.core.designsystem.motion.riseIn
import dev.victorc.sunup.core.designsystem.theme.SunupTheme
import dev.victorc.sunup.core.domain.account.AccountState
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** An invite code (from a link or typed): whose it is, and Add / Not now. */
@Composable
fun InviteRoot(code: String, onClose: () -> Unit, onOpenAccount: (AccountState) -> Unit) {
    val viewModel = koinViewModel<InviteViewModel>(key = "invite-$code") { parametersOf(code) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val close by rememberUpdatedState(onClose)
    val openAccount by rememberUpdatedState(onOpenAccount)

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                InviteEvent.Close -> close()
                is InviteEvent.OpenAccount -> openAccount(event.account)
            }
        }
    }
    InviteScreen(state, viewModel::onAction)
}

@Composable
fun InviteScreen(state: InviteState, onAction: (InviteAction) -> Unit) {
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
        SunupTopBar(title = "Invite", onBack = { onAction(InviteAction.OnNotNow) })
        Column(
            Modifier
                .fillMaxWidth()
                .riseIn(0),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.lg),
        ) {
            InviteBody(state, onAction)
        }
    }
}

@Composable
private fun InviteBody(state: InviteState, onAction: (InviteAction) -> Unit) {
    val notNow = { onAction(InviteAction.OnNotNow) }
    val person = state.person
    when (state.phase) {
        InvitePhase.LOADING -> Body("Looking up the invite…")
        InvitePhase.SIGNED_OUT -> {
            Pip(mood = PipMood.AWAKE, size = SunupTheme.sizes.pipHero * 0.7f)
            Title("Make an account to add a friend")
            Body("Friends need a free Sunup account. The invite waits here while you make one.")
            SunupButton("Make an account", onClick = { onAction(InviteAction.OnOpenAccount) }, modifier = Modifier.fillMaxWidth())
            SunupTextButton("Not now", onClick = notNow)
        }
        InvitePhase.NEEDS_PROFILE -> {
            Title("Finish your profile to add a friend")
            SunupButton("Set up my profile", onClick = { onAction(InviteAction.OnOpenAccount) }, modifier = Modifier.fillMaxWidth())
            SunupTextButton("Not now", onClick = notNow)
        }
        InvitePhase.FOUND -> if (person != null) {
            FriendAvatar(person, size = SunupTheme.sizes.pipHero * 0.5f)
            Title("Add ${person.name} (@${person.username}) as a friend?")
            Body("They have to accept before you're friends.")
            state.message?.let { FriendsMessage(it) }
            SunupButton(
                if (state.adding) "Adding…" else "Add",
                onClick = { onAction(InviteAction.OnAdd) },
                enabled = !state.adding,
                modifier = Modifier.fillMaxWidth(),
            )
            SunupTextButton("Not now", onClick = notNow)
        }
        InvitePhase.OWN -> {
            Title("That's your own code")
            Body("Send it to a friend so they can add you.")
            SunupButton("OK", onClick = notNow, modifier = Modifier.fillMaxWidth())
        }
        InvitePhase.NOT_FOUND -> {
            Title("No one has that code. Check it and try again.")
            SunupButton("OK", onClick = notNow, modifier = Modifier.fillMaxWidth())
        }
        InvitePhase.ALREADY_FRIENDS -> {
            if (person != null) FriendAvatar(person, size = SunupTheme.sizes.pipHero * 0.5f)
            Title("You're already friends")
            person?.let { Body("You and ${it.name} wake up together on Sunup.") }
            SunupButton("OK", onClick = notNow, modifier = Modifier.fillMaxWidth())
        }
        InvitePhase.PROBLEM -> {
            state.message?.let { FriendsMessage(it) }
            SunupButton("Try again", onClick = { onAction(InviteAction.OnRetry) }, modifier = Modifier.fillMaxWidth())
            SunupTextButton("Not now", onClick = notNow)
        }
    }
}

@Composable
private fun Title(text: String) {
    Text(text, style = SunupTheme.typography.title, color = SunupTheme.colors.ink, textAlign = TextAlign.Center)
}

@Composable
private fun Body(text: String) {
    Text(text, style = SunupTheme.typography.body, color = SunupTheme.colors.inkMuted, textAlign = TextAlign.Center)
}
