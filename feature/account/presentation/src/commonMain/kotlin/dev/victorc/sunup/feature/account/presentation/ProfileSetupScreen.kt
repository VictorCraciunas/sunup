package dev.victorc.sunup.feature.account.presentation

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.victorc.sunup.core.designsystem.components.SunupAvatar
import dev.victorc.sunup.core.designsystem.components.SunupButton
import dev.victorc.sunup.core.designsystem.components.SunupFieldLabel
import dev.victorc.sunup.core.designsystem.components.SunupTextButton
import dev.victorc.sunup.core.designsystem.components.SunupTextField
import dev.victorc.sunup.core.designsystem.components.SunupTopBar
import dev.victorc.sunup.core.designsystem.motion.riseIn
import dev.victorc.sunup.core.designsystem.theme.SunupTheme
import dev.victorc.sunup.core.domain.account.AvatarColor
import org.koin.compose.viewmodel.koinViewModel

/**
 * Name, @username and avatar colour (mockup M3): the first profile after signing in, or
 * "Edit profile" from You.
 *
 * @param onDone saved; `wasEdit` tells an edit (go back to You) from the first setup (open You)
 */
@Composable
fun ProfileSetupRoot(onDone: (wasEdit: Boolean) -> Unit, onClose: () -> Unit) {
    val viewModel = koinViewModel<ProfileSetupViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val done by rememberUpdatedState(onDone)
    val close by rememberUpdatedState(onClose)

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is ProfileSetupEvent.Done -> done(event.wasEdit)
                ProfileSetupEvent.Close -> close()
            }
        }
    }
    ProfileSetupScreen(state, viewModel::onAction)
}

@Composable
fun ProfileSetupScreen(state: ProfileSetupState, onAction: (ProfileSetupAction) -> Unit) {
    val colors = SunupTheme.colors
    val spacing = SunupTheme.spacing
    AccountFrame(
        bottom = {
            SunupButton(
                text = if (state.saving) "Saving…" else "Done",
                onClick = { onAction(ProfileSetupAction.OnSave) },
                enabled = state.canSave,
            )
            // The first profile can wait: Home's account button comes back here.
            if (!state.isEdit) {
                SunupTextButton(text = "Not now", onClick = { onAction(ProfileSetupAction.OnBack) })
            }
        },
    ) {
        if (state.isEdit) {
            SunupTopBar(title = "Edit profile", onBack = { onAction(ProfileSetupAction.OnBack) })
        } else {
            Text(
                "Hi! Who's waking up?",
                style = SunupTheme.typography.headline,
                color = colors.ink,
                modifier = Modifier.semantics { heading() },
            )
        }
        Text("Friends see this. You can change it any time.", style = SunupTheme.typography.body, color = colors.inkMuted)
        state.message?.let { AccountMessage(it) }

        val (face, ink) = state.color.faceAndInk()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .riseIn(0),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            SunupAvatar(
                letter = state.letter,
                face = face,
                ink = ink,
                size = SunupTheme.sizes.pipHero * 0.7f,
                textStyle = SunupTheme.typography.display,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.md)) {
                AvatarColor.entries.forEach { color ->
                    ColorChoice(color, letter = state.letter, picked = color == state.color) {
                        onAction(ProfileSetupAction.OnColor(color))
                    }
                }
            }
        }

        SunupTextField(
            value = state.name,
            onValueChange = { onAction(ProfileSetupAction.OnName(it)) },
            label = "Your name",
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
            modifier = Modifier
                .fillMaxWidth()
                .riseIn(1),
        )

        Column(Modifier.riseIn(2), verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            SunupFieldLabel("Username")
            SunupTextField(
                value = state.username,
                onValueChange = { onAction(ProfileSetupAction.OnUsername(it)) },
                label = null,
                placeholder = "alex.sunrise",
                accent = when (state.usernameStatus) {
                    UsernameStatus.Free -> colors.correct
                    UsernameStatus.Taken, is UsernameStatus.Invalid -> colors.wrong
                    else -> null
                },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Ascii,
                    imeAction = ImeAction.Done,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            UsernameLine(state)
        }
    }
}

/** What the username check found, under the field. */
@Composable
private fun UsernameLine(state: ProfileSetupState) {
    val colors = SunupTheme.colors
    val (text, color) = when (val status = state.usernameStatus) {
        UsernameStatus.Empty -> "Friends find you by it: 3 to 20 letters, numbers, . or _" to colors.inkMuted
        UsernameStatus.Checking -> "Checking…" to colors.inkMuted
        UsernameStatus.Free -> "✓ @${state.username} is free. Friends can find you with it." to colors.onCorrectContainer
        UsernameStatus.Taken -> "@${state.username} is taken. Try another." to colors.wrong
        is UsernameStatus.Invalid -> status.problem.message() to colors.wrong
        UsernameStatus.Offline -> "No internet, so this can't be checked. Type it again when you're online." to colors.wrong
        UsernameStatus.CheckFailed -> "Couldn't check that right now. Type it again to retry." to colors.wrong
    }
    Text(text, style = SunupTheme.typography.bodySmall, color = color)
}

@Composable
private fun ColorChoice(color: AvatarColor, letter: String, picked: Boolean, onPick: () -> Unit) {
    val colors = SunupTheme.colors
    val (face, ink) = color.faceAndInk()
    Box(
        modifier = Modifier
            .clip(SunupTheme.shapes.pill)
            .then(if (picked) Modifier.border(SunupTheme.sizes.border, colors.indigo, SunupTheme.shapes.pill) else Modifier)
            .clickable(role = Role.RadioButton, onClick = onPick)
            .semantics {
                contentDescription = color.title()
                selected = picked
            }
            .padding(SunupTheme.spacing.xs),
    ) {
        SunupAvatar(letter = letter, face = face, ink = ink, size = SunupTheme.sizes.pipBadge)
    }
}
