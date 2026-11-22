package dev.victorc.sunup.feature.account.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import dev.victorc.sunup.core.designsystem.theme.SunupTheme
import dev.victorc.sunup.core.domain.account.AccountError
import dev.victorc.sunup.core.domain.account.AvatarColor
import dev.victorc.sunup.core.domain.account.FindableBy
import dev.victorc.sunup.core.domain.account.UsernameProblem

// TODO: move user-facing text to string resources once localization is set up.

/** What to tell the person. Calm, and says what to do next. */
internal fun AccountError.message(): String = when (this) {
    AccountError.NO_INTERNET -> "No internet. Try again when you're online."
    AccountError.INVALID_EMAIL -> "That email doesn't look right."
    AccountError.WRONG_CODE -> "That code isn't right. Check the email and try again."
    // Supabase can't tell a wrong code from an expired one, so this covers both.
    AccountError.CODE_EXPIRED -> "That code isn't right, or it has expired. Check the email, or send a new one."
    AccountError.TOO_MANY_TRIES -> "Too many tries. Wait a while, then try again."
    AccountError.EMAIL_NOT_ALLOWED -> "Sunup can't send emails to this address yet. For now, use the email of the Supabase account."
    AccountError.USERNAME_TAKEN -> "That username is taken. Try another."
    AccountError.NOT_SIGNED_IN -> "You're signed out. Sign in again."
    AccountError.UNKNOWN -> "Something went wrong. Try again."
}

/** The same, when it was the link in the email that didn't work. */
internal fun AccountError.linkMessage(): String =
    if (this == AccountError.CODE_EXPIRED) "That link has expired or was already used. Send a new email." else message()

internal fun UsernameProblem.message(): String = when (this) {
    UsernameProblem.TOO_SHORT -> "At least 3 characters."
    UsernameProblem.TOO_LONG -> "20 characters at most."
    UsernameProblem.BAD_CHARACTERS -> "Only letters, numbers, . and _"
    UsernameProblem.BAD_START_OR_END -> "Start and end with a letter or number."
    UsernameProblem.DOUBLE_DOT -> "No two dots in a row."
}

internal fun FindableBy.title(): String = when (this) {
    FindableBy.ANYONE -> "Anyone"
    FindableBy.FRIENDS_OF_FRIENDS -> "Friends of friends"
    FindableBy.NO_ONE -> "No one"
}

internal fun FindableBy.detail(): String = when (this) {
    FindableBy.ANYONE -> "Anyone who types my username"
    FindableBy.FRIENDS_OF_FRIENDS -> "Only people a friend of mine knows"
    FindableBy.NO_ONE -> "Only my invite link works"
}

internal fun AvatarColor.title(): String = when (this) {
    AvatarColor.SUN -> "Sun"
    AvatarColor.SKY -> "Sky"
    AvatarColor.INDIGO -> "Indigo"
    AvatarColor.LEAF -> "Leaf"
    AvatarColor.PEACH -> "Peach"
}

/** The avatar circle's colour and the colour of the letter on it (mockup M3). */
@Composable
internal fun AvatarColor.faceAndInk(): Pair<Color, Color> = with(SunupTheme.colors) {
    when (this@faceAndInk) {
        AvatarColor.SUN -> sun to onSun
        AvatarColor.SKY -> daySky to indigo
        AvatarColor.INDIGO -> indigo to onIndigo
        AvatarColor.LEAF -> correctContainer to onCorrectContainer
        AvatarColor.PEACH -> wrongContainer to onWrongContainer
    }
}

/** A problem to read, announced to screen readers when it appears. */
@Composable
internal fun AccountMessage(text: String, modifier: Modifier = Modifier) {
    val colors = SunupTheme.colors
    Banner(text, face = colors.wrongContainer, ink = colors.onWrongContainer, modifier = modifier)
}

/** Good news to read ("We sent a new code."): announced the same way, not coloured as a problem. */
@Composable
internal fun AccountNotice(text: String, modifier: Modifier = Modifier) {
    val colors = SunupTheme.colors
    Banner(text, face = colors.correctContainer, ink = colors.onCorrectContainer, modifier = modifier)
}

@Composable
private fun Banner(text: String, face: Color, ink: Color, modifier: Modifier) {
    Text(
        text,
        style = SunupTheme.typography.bodySmall,
        color = ink,
        modifier = modifier
            .fillMaxWidth()
            .background(face, SunupTheme.shapes.card)
            .padding(SunupTheme.spacing.md)
            .semantics { liveRegion = LiveRegionMode.Polite },
    )
}
