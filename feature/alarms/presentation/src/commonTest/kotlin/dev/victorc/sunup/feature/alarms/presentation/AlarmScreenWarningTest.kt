package dev.victorc.sunup.feature.alarms.presentation

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import kotlin.test.Test

class AlarmScreenWarningTest {

    @Test
    fun allAllowedShowsNothing() {
        assertThat(alarmScreenProblem(notificationsAllowed = true, fullScreenAllowed = true)).isNull()
    }

    @Test
    fun notificationsOff() {
        assertThat(alarmScreenProblem(notificationsAllowed = false, fullScreenAllowed = true))
            .isEqualTo(AlarmScreenProblem.NOTIFICATIONS_OFF)
    }

    @Test
    fun fullScreenOff() {
        assertThat(alarmScreenProblem(notificationsAllowed = true, fullScreenAllowed = false))
            .isEqualTo(AlarmScreenProblem.FULL_SCREEN_OFF)
    }

    @Test
    fun bothOffAsksForNotificationsFirst() {
        // Without notifications nothing shows at all, so that one comes first; once it's on,
        // the card asks for the other.
        assertThat(alarmScreenProblem(notificationsAllowed = false, fullScreenAllowed = false))
            .isEqualTo(AlarmScreenProblem.NOTIFICATIONS_OFF)
    }

    @Test
    fun eachProblemSaysWhatHappensAndHowToFixIt() {
        assertThat(AlarmScreenProblem.NOTIFICATIONS_OFF.warning()).isEqualTo(
            AlarmScreenWarning(
                title = "Your alarms won't ring",
                detail = "Sunup needs notifications to wake you, and they're off. Until you turn them on, no alarm rings and none can be set.",
                button = "Turn on notifications",
            ),
        )
        assertThat(AlarmScreenProblem.FULL_SCREEN_OFF.warning()).isEqualTo(
            AlarmScreenWarning(
                title = "Your alarm can't open its screen",
                detail = "Sunup isn't allowed to show over the lock screen, so a ringing alarm only shows a notification.",
                button = "Allow it",
            ),
        )
    }
}
