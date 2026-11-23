package dev.victorc.sunup.feature.alarms.presentation

import androidx.compose.runtime.Composable

/** On an iPhone the alarm is shown by AlarmKit, not by a notification: nothing to warn about here. */
@Composable
actual fun rememberAlarmScreenCheck(): AlarmScreenCheck = AlarmScreenCheck(problem = null, fix = {})
