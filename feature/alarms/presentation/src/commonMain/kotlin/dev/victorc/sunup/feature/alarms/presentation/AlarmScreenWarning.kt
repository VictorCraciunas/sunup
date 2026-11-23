package dev.victorc.sunup.feature.alarms.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import dev.victorc.sunup.core.designsystem.components.Pip
import dev.victorc.sunup.core.designsystem.components.PipMood
import dev.victorc.sunup.core.designsystem.components.SunupButton
import dev.victorc.sunup.core.designsystem.components.SunupButtonStyle
import dev.victorc.sunup.core.designsystem.components.SunupRaised
import dev.victorc.sunup.core.designsystem.theme.SunupTheme

// TODO(M4): move user-facing text to string resources once localization is set up.

/** Something the phone doesn't allow that keeps a ringing alarm from showing its screen. */
enum class AlarmScreenProblem {
    /**
     * Android: notifications are off for Sunup. The screen is opened by the ringing notification,
     * so for now no alarm rings and none can be set (AlarmService, AlarmReceiver).
     */
    NOTIFICATIONS_OFF,

    /** Android 14+: "show over the lock screen" (full-screen notifications) isn't allowed: only a notification shows. */
    FULL_SCREEN_OFF,
}

/** What the phone allows, read again each time the app comes back (e.g. from Settings). */
class AlarmScreenCheck(
    /** Null: nothing is in the way. */
    val problem: AlarmScreenProblem?,
    /** Opens the setting that fixes [problem]. */
    val fix: () -> Unit,
)

/** Home's warning card when a ringing alarm can't open its screen. iPhone: never (AlarmKit shows the alarm). */
@Composable
expect fun rememberAlarmScreenCheck(): AlarmScreenCheck

/** Notifications first: without them nothing shows at all. Once they're on, the card asks for the other. */
internal fun alarmScreenProblem(notificationsAllowed: Boolean, fullScreenAllowed: Boolean): AlarmScreenProblem? = when {
    !notificationsAllowed -> AlarmScreenProblem.NOTIFICATIONS_OFF
    !fullScreenAllowed -> AlarmScreenProblem.FULL_SCREEN_OFF
    else -> null
}

internal data class AlarmScreenWarning(val title: String, val detail: String, val button: String)

internal fun AlarmScreenProblem.warning(): AlarmScreenWarning = when (this) {
    AlarmScreenProblem.NOTIFICATIONS_OFF -> AlarmScreenWarning(
        title = "Your alarms won't ring",
        detail = "Sunup needs notifications to wake you, and they're off. Until you turn them on, no alarm rings and none can be set.",
        button = "Turn on notifications",
    )
    AlarmScreenProblem.FULL_SCREEN_OFF -> AlarmScreenWarning(
        title = "Your alarm can't open its screen",
        detail = "Sunup isn't allowed to show over the lock screen, so a ringing alarm only shows a notification.",
        button = "Allow it",
    )
}

/** The warning on Home, above the alarm card. It goes away by itself once the setting is on. */
@Composable
internal fun AlarmScreenWarningCard(problem: AlarmScreenProblem, onFix: () -> Unit, modifier: Modifier = Modifier) {
    val colors = SunupTheme.colors
    val spacing = SunupTheme.spacing
    val warning = problem.warning()
    SunupRaised(
        face = colors.sunSoft,
        edge = colors.sunOutline,
        outline = colors.sunOutline,
        contentPadding = PaddingValues(spacing.lg),
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.md)) {
                Pip(PipMood.SLEEPY, size = SunupTheme.sizes.pipBadge)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    Text(warning.title, style = SunupTheme.typography.title, color = colors.ink)
                    Text(warning.detail, style = SunupTheme.typography.bodySmall, color = colors.onSunSoft)
                }
            }
            SunupButton(text = warning.button, onClick = onFix, style = SunupButtonStyle.Secondary)
        }
    }
}
