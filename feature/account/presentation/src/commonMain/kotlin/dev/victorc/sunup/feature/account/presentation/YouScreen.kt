package dev.victorc.sunup.feature.account.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.victorc.sunup.core.designsystem.components.SunupAvatar
import dev.victorc.sunup.core.designsystem.components.SunupButton
import dev.victorc.sunup.core.designsystem.components.SunupButtonStyle
import dev.victorc.sunup.core.designsystem.components.SunupFieldLabel
import dev.victorc.sunup.core.designsystem.components.SunupSheet
import dev.victorc.sunup.core.designsystem.components.SunupTextButton
import dev.victorc.sunup.core.designsystem.components.SunupTopBar
import dev.victorc.sunup.core.designsystem.motion.riseIn
import dev.victorc.sunup.core.designsystem.theme.SunupTheme
import dev.victorc.sunup.core.domain.account.FindableBy
import dev.victorc.sunup.core.domain.account.Profile
import org.koin.compose.viewmodel.koinViewModel

/** "You" (mockup M4, without the Friends section, which comes with friends). */
@Composable
fun YouRoot(onEditProfile: () -> Unit, onOpenPrivacy: () -> Unit, onClose: () -> Unit, onChooseBackup: () -> Unit = {}) {
    val viewModel = koinViewModel<YouViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val edit by rememberUpdatedState(onEditProfile)
    val privacy by rememberUpdatedState(onOpenPrivacy)
    val close by rememberUpdatedState(onClose)
    val chooseBackup by rememberUpdatedState(onChooseBackup)

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                YouEvent.EditProfile -> edit()
                YouEvent.OpenPrivacy -> privacy()
                YouEvent.Close -> close()
                YouEvent.OpenBackupChoice -> chooseBackup()
            }
        }
    }
    YouScreen(state, viewModel::onAction)
}

@Composable
fun YouScreen(state: YouState, onAction: (YouAction) -> Unit) {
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
        SunupTopBar(title = "You", onBack = { onAction(YouAction.OnBack) })
        state.profile?.let { profile -> YouBody(profile, state, onAction) }
    }

    if (state.confirmingDelete) DeleteAccountSheet(state, onAction)
}

/** Everything under the top bar, once there is a profile to show. */
@Composable
private fun YouBody(profile: Profile, state: YouState, onAction: (YouAction) -> Unit) {
    val colors = SunupTheme.colors
    val spacing = SunupTheme.spacing
    ProfileHeader(profile, onEdit = { onAction(YouAction.OnEdit) }, modifier = Modifier.riseIn(0))

    Row(
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        modifier = Modifier
            .height(IntrinsicSize.Min)
            .riseIn(1),
    ) {
        Stat("${state.streak}", if (state.streak == 1) "day streak" else "days streak", colors.sunSoft, colors.onSunSoft)
        Stat("${state.sunrises}", if (state.sunrises == 1) "sunrise" else "sunrises", colors.daySky, colors.indigo)
    }

    state.backup?.let { backup ->
        Column(Modifier.riseIn(2), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            SunupFieldLabel("Backup")
            RowsCard {
                InfoRow(
                    title = backup.title,
                    detail = backup.detail,
                    titleColor = when (backup.tone) {
                        BackupTone.GOOD -> colors.onCorrectContainer
                        BackupTone.BUSY -> colors.indigo
                        BackupTone.WAITING -> colors.onSunSoft
                    },
                )
                backup.button?.let { label ->
                    Divider()
                    InfoRow(title = label, titleColor = colors.indigo, onClick = { onAction(YouAction.OnBackUpNow) })
                }
            }
        }
    }

    Column(Modifier.riseIn(3), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        SunupFieldLabel("Account")
        RowsCard {
            InfoRow(
                title = "Who can find me and send cards",
                detail = profile.privacy.findableBy.title(),
                trailing = "›",
                onClick = { onAction(YouAction.OnPrivacy) },
            )
            Divider()
            InfoRow(title = "Signed in as", detail = state.email)
            Divider()
            InfoRow(
                title = if (state.signingOut) "Signing out…" else "Sign out",
                detail = "Everything stays on this phone",
                onClick = if (state.signingOut) null else ({ onAction(YouAction.OnSignOut) }),
            )
            Divider()
            InfoRow(title = "Delete my account", titleColor = colors.wrong, onClick = { onAction(YouAction.OnDelete) })
        }
    }
    if (!state.confirmingDelete) state.message?.let { AccountMessage(it) }
}

@Composable
private fun ProfileHeader(profile: Profile, onEdit: () -> Unit, modifier: Modifier) {
    val colors = SunupTheme.colors
    val (face, ink) = profile.color.faceAndInk()
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SunupTheme.spacing.lg),
    ) {
        SunupAvatar(
            letter = profile.name.trim().firstOrNull()?.uppercase() ?: "?",
            face = face,
            ink = ink,
            size = SunupTheme.sizes.pipHero * 0.5f,
            textStyle = SunupTheme.typography.headline,
        )
        Column(Modifier.weight(1f)) {
            Text(profile.name, style = SunupTheme.typography.headline, color = colors.ink)
            Text("@${profile.username}", style = SunupTheme.typography.body, color = colors.inkMuted)
        }
        Box(
            modifier = Modifier
                .heightIn(min = SunupTheme.sizes.minTouchTarget)
                .clip(SunupTheme.shapes.button)
                .border(SunupTheme.sizes.border, colors.border, SunupTheme.shapes.button)
                .background(colors.surface)
                .clickable(role = Role.Button, onClickLabel = "Edit profile", onClick = onEdit)
                .padding(horizontal = SunupTheme.spacing.md),
            contentAlignment = Alignment.Center,
        ) {
            Text("Edit", style = SunupTheme.typography.body, color = colors.indigo)
        }
    }
}

@Composable
private fun RowScope.Stat(value: String, label: String, face: Color, ink: Color) {
    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .background(face, SunupTheme.shapes.card)
            .padding(horizontal = SunupTheme.spacing.lg, vertical = SunupTheme.spacing.md)
            .clearAndSetSemantics { contentDescription = "$value $label" },
    ) {
        Text(value, style = SunupTheme.typography.headline, color = ink)
        Text(label, style = SunupTheme.typography.bodySmall, color = ink)
    }
}

/** A white card holding rows, as in the mockups' lists. */
@Composable
internal fun RowsCard(content: @Composable () -> Unit) {
    val colors = SunupTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .clip(SunupTheme.shapes.card)
            .background(colors.surface)
            .border(SunupTheme.sizes.border, colors.border, SunupTheme.shapes.card),
    ) {
        content()
    }
}

@Composable
internal fun Divider() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(SunupTheme.sizes.border)
            .background(SunupTheme.colors.track),
    )
}

@Composable
private fun InfoRow(
    title: String,
    detail: String? = null,
    trailing: String? = null,
    titleColor: Color = SunupTheme.colors.ink,
    onClick: (() -> Unit)? = null,
) {
    val colors = SunupTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = SunupTheme.sizes.minTouchTarget + SunupTheme.spacing.sm)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = SunupTheme.spacing.lg, vertical = SunupTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SunupTheme.spacing.md),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = SunupTheme.typography.body, color = titleColor)
            detail?.let { Text(it, style = SunupTheme.typography.bodySmall, color = colors.inkMuted) }
        }
        trailing?.let { Text(it, style = SunupTheme.typography.title, color = colors.inkMuted, modifier = Modifier.clearAndSetSemantics {}) }
    }
}

/** Mockup K6: asks before deleting. It stays open, with why, if deleting fails. */
@Composable
private fun DeleteAccountSheet(state: YouState, onAction: (YouAction) -> Unit) {
    val colors = SunupTheme.colors
    SunupSheet(title = "Delete your account?", onDismiss = { onAction(YouAction.OnCancelDelete) }) {
        Text(
            "Your account is deleted from Sunup's server, with everything stored there. This can't be undone.",
            style = SunupTheme.typography.body,
            color = colors.inkMuted,
        )
        Text(
            "Everything on this phone stays: decks, alarms, streak. Your alarms keep ringing.",
            style = SunupTheme.typography.body,
            color = colors.inkMuted,
        )
        state.message?.let { AccountMessage(it) }
        SunupButton(
            text = if (state.busy) "Deleting…" else "Delete my account",
            style = SunupButtonStyle.Danger,
            enabled = !state.busy,
            onClick = { onAction(YouAction.OnConfirmDelete) },
        )
        SunupTextButton(text = "Keep it", onClick = { close { onAction(YouAction.OnCancelDelete) } })
    }
}

/** "Who can reach me" (mockup M6). */
@Composable
fun PrivacyRoot(onBack: () -> Unit) {
    val viewModel = koinViewModel<PrivacyViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    PrivacyScreen(state, viewModel::onAction, onBack)
}

@Composable
fun PrivacyScreen(state: PrivacyState, onAction: (PrivacyAction) -> Unit, onBack: () -> Unit) {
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
        SunupTopBar(title = "Who can reach me", onBack = onBack)
        state.message?.let { AccountMessage(it) }

        Column(Modifier.riseIn(0), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            SunupFieldLabel("Who can find me by username")
            RowsCard {
                FindableBy.entries.forEachIndexed { index, option ->
                    if (index > 0) Divider()
                    ChoiceRow(
                        title = option.title(),
                        detail = option.detail(),
                        picked = option == state.privacy.findableBy,
                        onPick = { onAction(PrivacyAction.OnFindableBy(option)) },
                    )
                }
            }
        }

        Column(Modifier.riseIn(1), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            SunupFieldLabel("Cards from friends")
            RowsCard {
                SwitchRow(
                    title = "Ask me the night before",
                    detail = "See the questions first, then accept or not",
                    on = state.privacy.askBeforeCards,
                    onChange = { onAction(PrivacyAction.OnAskBeforeCards(it)) },
                )
                Divider()
                SwitchRow(
                    title = "Share my sunrises with friends",
                    detail = "Friends see when you woke up, never when you're on the app",
                    on = state.privacy.shareSunrises,
                    onChange = { onAction(PrivacyAction.OnShareSunrises(it)) },
                )
            }
        }
        Text(
            "These are used once friends arrive in Sunup. Blocked people can't find you or send you anything.",
            style = SunupTheme.typography.bodySmall,
            color = colors.inkMuted,
        )
    }
}

@Composable
private fun ChoiceRow(title: String, detail: String, picked: Boolean, onPick: () -> Unit) {
    val colors = SunupTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = SunupTheme.sizes.minTouchTarget + SunupTheme.spacing.sm)
            .clickable(role = Role.RadioButton, onClick = onPick)
            .semantics { selected = picked }
            .padding(horizontal = SunupTheme.spacing.lg, vertical = SunupTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SunupTheme.spacing.md),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = SunupTheme.typography.body, color = if (picked) colors.indigo else colors.ink)
            Text(detail, style = SunupTheme.typography.bodySmall, color = colors.inkMuted)
        }
        // The radio dot: a ring, filled when picked.
        Box(
            modifier = Modifier
                .padding(SunupTheme.spacing.xs)
                .border(SunupTheme.sizes.border, if (picked) colors.indigo else colors.border, SunupTheme.shapes.pill)
                .padding(SunupTheme.spacing.xs),
        ) {
            Box(
                Modifier
                    .padding(SunupTheme.spacing.xs)
                    .background(if (picked) colors.indigo else Color.Transparent, SunupTheme.shapes.pill)
                    .padding(SunupTheme.spacing.xs),
            )
        }
    }
}

@Composable
private fun SwitchRow(title: String, detail: String, on: Boolean, onChange: (Boolean) -> Unit) {
    val colors = SunupTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SunupTheme.spacing.lg, vertical = SunupTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SunupTheme.spacing.md),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = SunupTheme.typography.body, color = colors.ink)
            Text(detail, style = SunupTheme.typography.bodySmall, color = colors.inkMuted)
        }
        Switch(
            checked = on,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedTrackColor = colors.sun,
                checkedThumbColor = colors.surface,
                checkedBorderColor = colors.sun,
                uncheckedTrackColor = colors.track,
                uncheckedThumbColor = colors.surface,
                uncheckedBorderColor = colors.border,
            ),
            modifier = Modifier.semantics { contentDescription = title },
        )
    }
}
