package dev.victorc.sunup.core.domain.wakeup

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus

/**
 * The earliest switched-on alarm that rings on [day]: a repeating one on its weekday, or a
 * one-off whose next ring (today if its time is still ahead of [now], else tomorrow) falls on
 * [day]. On [now]'s own day, only alarms still to come count. Never the test alarm. Null when nothing rings that day. Used by duels ("Arrives in
 * your 7:00 wake-up", "You have no alarm tomorrow").
 */
fun firstAlarmOn(alarms: List<WakeAlarm>, day: LocalDate, now: LocalDateTime): LocalTime? =
    alarms
        .filter { it.enabled && it.id != TEST_ALARM_ID }
        .filter { alarm -> day != now.date || alarm.time > now.time }
        .filter { alarm ->
            if (alarm.repeatDays.isNotEmpty()) {
                day.dayOfWeek in alarm.repeatDays
            } else {
                val next = if (alarm.time > now.time) now.date else now.date.plus(DatePeriod(days = 1))
                next == day
            }
        }
        .minOfOrNull { it.time }
