package dev.victorc.sunup.feature.alarms.presentation

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.victorc.sunup.core.alarm.AlarmPermissions

@Composable
actual fun rememberAlarmScreenCheck(): AlarmScreenCheck {
    val context = LocalContext.current
    val permissions = remember(context) { AlarmPermissions(context) }
    // Read again whenever the app comes back, e.g. from the Settings screen the button opened.
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        refresh++
        onPauseOrDispose {}
    }
    val problem = remember(refresh) {
        alarmScreenProblem(
            notificationsAllowed = permissions.notificationsAllowed(),
            fullScreenAllowed = permissions.fullScreenAllowed(),
        )
    }
    return AlarmScreenCheck(problem) {
        val settings = when (problem) {
            AlarmScreenProblem.NOTIFICATIONS_OFF -> permissions.notificationSettings()
            AlarmScreenProblem.FULL_SCREEN_OFF -> permissions.fullScreenSettings()
            null -> null
        }
        settings?.let { context.openSettings(it) }
    }
}

/** Some phones don't have the exact screen: then Sunup's own page in Settings, where both switches are. */
private fun Context.openSettings(intent: Intent) {
    try {
        startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    }
}
