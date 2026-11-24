package dev.victorc.sunup.feature.friends.presentation

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import dev.victorc.sunup.core.designsystem.components.SunupAvatar
import dev.victorc.sunup.core.designsystem.theme.SunupTheme
import dev.victorc.sunup.core.domain.account.AvatarColor
import dev.victorc.sunup.core.domain.friends.FriendsError
import dev.victorc.sunup.core.domain.friends.Person
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

internal fun FriendsError.message(): String = when (this) {
    FriendsError.NO_INTERNET -> "No internet. Try again when you're online."
    FriendsError.NOT_SIGNED_IN -> "You're signed out. Sign in to see your friends."
    FriendsError.NOT_FOUND -> "No one has that code. Check it and try again."
    FriendsError.UNKNOWN -> "Something went wrong. Try again."
}

internal fun letterOf(name: String): String = name.trim().firstOrNull()?.uppercase() ?: "?"

/** "06:41", on the phone's own clock. */
internal fun clockText(instant: Instant, timeZone: TimeZone): String {
    val time = instant.toLocalDateTime(timeZone).time
    return "${time.hour.toString().padStart(2, '0')}:${time.minute.toString().padStart(2, '0')}"
}

internal fun mutualText(count: Int): String = when (count) {
    0 -> "no friends in common"
    1 -> "1 friend in common"
    else -> "$count friends in common"
}

/** The same colours as the profile's own avatar (feature:account). */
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

/**
 * A person's round avatar. [up]: a small dot on its corner, green when they're up, grey when
 * not yet (mockup 12); null for no dot (not shared, or not a morning list).
 */
@Composable
internal fun FriendAvatar(person: Person, size: Dp, up: Boolean? = null, modifier: Modifier = Modifier) {
    val colors = SunupTheme.colors
    val (face, ink) = person.color.faceAndInk()
    Box(modifier.size(size)) {
        SunupAvatar(letter = letterOf(person.name), face = face, ink = ink, size = size)
        if (up != null) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .size(size * 0.3f)
                    .border(SunupTheme.sizes.border, colors.surface, SunupTheme.shapes.pill)
                    .background(if (up) colors.correct else colors.track, SunupTheme.shapes.pill),
            )
        }
    }
}

/** The crown next to the longest streak (mockup 12). */
@Composable
internal fun Crown(size: Dp) {
    val colors = SunupTheme.colors
    val outline = SunupTheme.sizes.border
    Canvas(
        Modifier
            .size(size)
            .clearAndSetSemantics { contentDescription = "Longest streak" },
    ) {
        val u = this.size.width / 24f
        val crown = Path().apply {
            moveTo(3 * u, 8 * u)
            lineTo(7.5f * u, 12 * u)
            lineTo(12 * u, 5 * u)
            lineTo(16.5f * u, 12 * u)
            lineTo(21 * u, 8 * u)
            lineTo(19 * u, 19 * u)
            lineTo(5 * u, 19 * u)
            close()
        }
        drawPath(crown, colors.sun)
        drawPath(crown, colors.sunOutline, style = Stroke(width = outline.toPx() * 0.8f))
        drawCircle(colors.sunOutline, radius = u, center = Offset(12 * u, 5 * u))
    }
}

/** A white card around rows, as in the mockups' lists; [onClick] makes the whole card a button. */
@Composable
internal fun FriendsCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    content: @Composable () -> Unit,
) {
    val colors = SunupTheme.colors
    Column(
        modifier
            .fillMaxWidth()
            .clip(SunupTheme.shapes.card)
            .background(colors.surface)
            .border(SunupTheme.sizes.border, colors.border, SunupTheme.shapes.card)
            .then(
                if (onClick != null) {
                    Modifier.clickable(role = Role.Button, onClickLabel = onClickLabel, onClick = onClick)
                } else {
                    Modifier
                },
            ),
    ) {
        content()
    }
}

@Composable
internal fun FriendsDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(SunupTheme.sizes.border)
            .background(SunupTheme.colors.track),
    )
}

/**
 * A small rounded button inside a row (Add, Cancel), or, with [onClick] null, a label in the
 * same shape (Requested, Friends).
 */
@Composable
internal fun PillButton(
    text: String,
    face: Color,
    ink: Color,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onClickLabel: String? = null,
) {
    Box(
        modifier = modifier
            .heightIn(min = SunupTheme.sizes.minTouchTarget)
            .clip(SunupTheme.shapes.pill)
            .then(
                if (onClick != null) {
                    Modifier.clickable(role = Role.Button, onClickLabel = onClickLabel, onClick = onClick)
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = SunupTheme.typography.label,
            color = ink,
            modifier = Modifier
                .background(face, SunupTheme.shapes.pill)
                .padding(horizontal = SunupTheme.spacing.md, vertical = SunupTheme.spacing.sm),
        )
    }
}

/** A problem to read, announced to screen readers when it appears. */
@Composable
internal fun FriendsMessage(text: String, modifier: Modifier = Modifier) {
    val colors = SunupTheme.colors
    Text(
        text,
        style = SunupTheme.typography.bodySmall,
        color = colors.onWrongContainer,
        modifier = modifier
            .fillMaxWidth()
            .background(colors.wrongContainer, SunupTheme.shapes.card)
            .padding(SunupTheme.spacing.md)
            .semantics { liveRegion = LiveRegionMode.Polite },
    )
}
