package dev.victorc.sunup.feature.account.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.victorc.sunup.core.designsystem.components.Pip
import dev.victorc.sunup.core.designsystem.components.PipMood
import dev.victorc.sunup.core.designsystem.components.SunupBackButton
import dev.victorc.sunup.core.designsystem.components.SunupButton
import dev.victorc.sunup.core.designsystem.components.SunupTextButton
import dev.victorc.sunup.core.designsystem.components.SunupTextField
import dev.victorc.sunup.core.designsystem.components.SunupTopBar
import dev.victorc.sunup.core.designsystem.motion.riseIn
import dev.victorc.sunup.core.designsystem.theme.SunupTheme
import org.koin.compose.viewmodel.koinViewModel

/**
 * Signing in with an email code: what an account gives (mockup M2), the email (K3), the code (K4).
 *
 * @param onDone signed in; `needsProfile` when the account is new and has no profile yet
 */
// BackHandler is marked experimental and "use NavigationEventHandler instead"; it is the one
// that exists on both Android and iOS in this Compose version.
@Suppress("DEPRECATION")
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SignInRoot(onDone: (needsProfile: Boolean) -> Unit, onClose: () -> Unit) {
    val viewModel = koinViewModel<SignInViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val done by rememberUpdatedState(onDone)
    val close by rememberUpdatedState(onClose)

    // The step and the email are kept by the system if it closes the app in the background,
    // e.g. while the code is read in the mail app, so sign-in picks up where it was.
    var keptStep by rememberSaveable { mutableStateOf(SignInStep.JOIN.name) }
    var keptEmail by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(viewModel) {
        val step = SignInStep.entries.firstOrNull { it.name == keptStep } ?: SignInStep.JOIN
        viewModel.onAction(SignInAction.OnRestore(step, keptEmail))
        viewModel.state.collect {
            keptStep = it.step.name
            keptEmail = it.email
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is SignInEvent.SignedIn -> done(event.needsProfile)
                SignInEvent.Close -> close()
            }
        }
    }
    // The system Back (gesture or button) does what the arrow does: code -> email -> first page.
    // Without this it left sign-in from the code page, and the email had to be typed again.
    BackHandler(enabled = state.step != SignInStep.JOIN) { viewModel.onAction(SignInAction.OnBack) }
    SignInScreen(state, viewModel::onAction)
}

@Composable
fun SignInScreen(state: SignInState, onAction: (SignInAction) -> Unit) {
    when (state.step) {
        SignInStep.JOIN -> JoinStep(onAction)
        SignInStep.EMAIL -> EmailStep(state, onAction)
        SignInStep.CODE -> if (CONFIRM_BY_LINK) LinkStep(state, onAction) else CodeStep(state, onAction)
    }
}

/** The frame of every step: scrolling content above, the buttons kept at the bottom. */
@Composable
internal fun AccountFrame(
    bottom: @Composable ColumnScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val spacing = SunupTheme.spacing
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SunupTheme.colors.background)
            .safeDrawingPadding()
            .padding(horizontal = spacing.screen, vertical = spacing.lg),
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(spacing.lg),
            content = content,
        )
        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs), content = bottom)
    }
}

@Composable
private fun JoinStep(onAction: (SignInAction) -> Unit) {
    val colors = SunupTheme.colors
    AccountFrame(
        bottom = {
            SunupButton(text = "Continue with email", onClick = { onAction(SignInAction.OnContinueWithEmail) })
            SunupTextButton(text = "Not now", onClick = { onAction(SignInAction.OnBack) })
        },
    ) {
        SunupBackButton(onClick = { onAction(SignInAction.OnBack) })
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .riseIn(0),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(SunupTheme.spacing.sm),
        ) {
            Pip(mood = PipMood.AWAKE, size = SunupTheme.sizes.pipHero * 0.7f)
            Text(
                "Your Sunup account",
                style = SunupTheme.typography.headline,
                color = colors.ink,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                "Free. Alarms work without one, always.",
                style = SunupTheme.typography.body,
                color = colors.inkMuted,
                textAlign = TextAlign.Center,
            )
        }
        Column(Modifier.riseIn(1), verticalArrangement = Arrangement.spacedBy(SunupTheme.spacing.md)) {
            Perk("☁️", colors.indigoContainer, "Backup", "your decks, alarms and streak follow you to a new phone")
            Perk("🤝", colors.sunSoft, "Friends", "see who woke up, cheer them on, send a card")
            Perk("🏆", colors.correctContainer, "Duels and squads", "wake up together, later")
        }
    }
}

@Composable
private fun Perk(icon: String, face: Color, title: String, detail: String) {
    val colors = SunupTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SunupTheme.spacing.md),
        modifier = Modifier.semantics(mergeDescendants = true) {},
    ) {
        Box(
            modifier = Modifier
                .size(SunupTheme.sizes.pipBadge)
                .background(face, SunupTheme.shapes.button),
            contentAlignment = Alignment.Center,
        ) {
            Text(icon, style = SunupTheme.typography.title)
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = SunupTheme.typography.title, color = colors.ink)
            Text(detail, style = SunupTheme.typography.bodySmall, color = colors.inkMuted)
        }
    }
}

@Composable
private fun EmailStep(state: SignInState, onAction: (SignInAction) -> Unit) {
    val colors = SunupTheme.colors
    AccountFrame(
        bottom = {
            Text(
                "Your email is only used to sign in.",
                style = SunupTheme.typography.bodySmall,
                color = colors.inkMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            SunupButton(
                text = if (state.busy) "Sending…" else if (CONFIRM_BY_LINK) "Send link" else "Send code",
                onClick = { onAction(SignInAction.OnSendCode) },
                enabled = !state.busy,
            )
        },
    ) {
        SunupTopBar(title = "Your email", onBack = { onAction(SignInAction.OnBack) })
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SunupTheme.spacing.md),
            modifier = Modifier.riseIn(0),
        ) {
            Pip(mood = PipMood.AWAKE, size = SunupTheme.sizes.pipHero * 0.5f)
            Text(
                "What's your email?",
                style = SunupTheme.typography.title,
                color = colors.ink,
                modifier = Modifier
                    .background(colors.surface, SunupTheme.shapes.card)
                    .border(SunupTheme.sizes.border, colors.border, SunupTheme.shapes.card)
                    .padding(horizontal = SunupTheme.spacing.lg, vertical = SunupTheme.spacing.md),
            )
        }
        state.message?.let { AccountMessage(it) }
        Column(Modifier.riseIn(1), verticalArrangement = Arrangement.spacedBy(SunupTheme.spacing.sm)) {
            SunupTextField(
                value = state.email,
                onValueChange = { onAction(SignInAction.OnEmail(it)) },
                label = "Email",
                placeholder = "you@example.com",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                if (CONFIRM_BY_LINK) "We'll email you a link to tap. No password to remember." else "We'll send you a 6-digit code. No password to remember.",
                style = SunupTheme.typography.bodySmall,
                color = colors.inkMuted,
            )
        }
    }
}

/**
 * "Check your email", while the email carries a link ([CONFIRM_BY_LINK]): nothing to type.
 * Tapping the link opens Sunup again, the account signs in, and this screen moves on by itself.
 */
@Composable
private fun LinkStep(state: SignInState, onAction: (SignInAction) -> Unit) {
    val colors = SunupTheme.colors
    AccountFrame(
        bottom = {
            Text(
                "No email? Check spam, or wait a minute and send it again.",
                style = SunupTheme.typography.bodySmall,
                color = colors.inkMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        },
    ) {
        SunupTopBar(title = "Check your email", onBack = { onAction(SignInAction.OnBack) })
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .riseIn(0),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(SunupTheme.spacing.sm),
        ) {
            Pip(mood = PipMood.AWAKE, size = SunupTheme.sizes.pipHero * 0.5f)
            Text(
                "We sent an email to ${state.email.trim()}.",
                style = SunupTheme.typography.title,
                color = colors.ink,
                textAlign = TextAlign.Center,
            )
            Text(
                "Open it on this phone and tap the link in it. Sunup opens again and you're signed in.",
                style = SunupTheme.typography.body,
                color = colors.inkMuted,
                textAlign = TextAlign.Center,
            )
        }
        state.message?.let { AccountMessage(it) }
        state.notice?.let { AccountNotice(it) }
        Column {
            SunupTextButton(
                text = if (state.canResendInSeconds > 0) "Send again in ${state.canResendInSeconds} s" else "Send again",
                onClick = { onAction(SignInAction.OnResend) },
                modifier = Modifier.alpha(if (state.canResendInSeconds > 0) 0.5f else 1f),
            )
            SunupTextButton(text = "Change email", onClick = { onAction(SignInAction.OnChangeEmail) })
        }
    }
}

@Composable
private fun CodeStep(state: SignInState, onAction: (SignInAction) -> Unit) {
    val colors = SunupTheme.colors
    AccountFrame(
        bottom = {
            Text(
                "No email? Check spam, or wait a minute and resend.",
                style = SunupTheme.typography.bodySmall,
                color = colors.inkMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            SunupButton(
                text = if (state.busy) "Checking…" else "Confirm",
                onClick = { onAction(SignInAction.OnConfirm) },
                enabled = !state.busy && state.code.length == CODE_LENGTH,
            )
        },
    ) {
        SunupTopBar(title = "Check your email", onBack = { onAction(SignInAction.OnBack) })
        Text(
            "We sent a 6-digit code to ${state.email.trim()}. It's good for 10 minutes.",
            style = SunupTheme.typography.body,
            color = colors.inkMuted,
        )
        state.message?.let { AccountMessage(it) }
        state.notice?.let { AccountNotice(it) }
        CodeBoxes(code = state.code, onCode = { onAction(SignInAction.OnCode(it)) })
        Column {
            SunupTextButton(
                text = if (state.canResendInSeconds > 0) "Resend code in ${state.canResendInSeconds} s" else "Resend code",
                onClick = { onAction(SignInAction.OnResend) },
                modifier = Modifier.alpha(if (state.canResendInSeconds > 0) 0.5f else 1f),
            )
            SunupTextButton(text = "Change email", onClick = { onAction(SignInAction.OnChangeEmail) })
        }
    }
}

/**
 * Six boxes over one real text field: the phone's number keyboard, paste and "code from
 * email" suggestions all work, and the boxes only show what was typed.
 *
 * The field is never switched off, not even while a code is checked: switching it off closes
 * the keyboard, and a wrong code would mean opening it again. The view model ignores typing
 * while it checks.
 */
@Composable
private fun CodeBoxes(code: String, onCode: (String) -> Unit) {
    val colors = SunupTheme.colors
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    BasicTextField(
        value = code,
        onValueChange = onCode,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions.Default,
        // The field's own text and cursor stay invisible; the boxes below show the digits.
        textStyle = SunupTheme.typography.body.copy(color = Color.Transparent),
        cursorBrush = SolidColor(Color.Transparent),
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focus)
            .semantics { contentDescription = "6-digit code" },
        decorationBox = { innerTextField ->
            Box {
                Box(Modifier.matchParentSize().alpha(0f)) { innerTextField() }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(SunupTheme.spacing.sm)) {
                    repeat(CODE_LENGTH) { index ->
                        val digit = code.getOrNull(index)
                        val current = index == code.length
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(SunupTheme.sizes.buttonHeight + SunupTheme.spacing.sm)
                                .background(if (digit != null || current) colors.surface else colors.track, SunupTheme.shapes.button)
                                .border(
                                    SunupTheme.sizes.border,
                                    if (current) colors.indigoSoft else colors.border,
                                    SunupTheme.shapes.button,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(digit?.toString().orEmpty(), style = SunupTheme.typography.headline, color = colors.ink)
                        }
                    }
                }
            }
        },
    )
}
