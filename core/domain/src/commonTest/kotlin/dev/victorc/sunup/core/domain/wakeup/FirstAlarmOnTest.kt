package dev.victorc.sunup.core.domain.wakeup

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import kotlin.test.Test
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime

class FirstAlarmOnTest {

    // 2026-11-25 is a Wednesday.
    private val wednesday = LocalDate(2026, 11, 25)
    private val thursday = LocalDate(2026, 11, 26)
    private val friday = LocalDate(2026, 11, 27)
    private val saturday = LocalDate(2026, 11, 28)
    private val weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)
    private val evening = LocalDateTime(wednesday, LocalTime(22, 0))

    private fun alarm(id: String, h: Int, m: Int, days: Set<DayOfWeek> = weekdays, enabled: Boolean = true) =
        WakeAlarm(id = id, time = LocalTime(h, m), repeatDays = days, enabled = enabled)

    @Test
    fun repeatingOnThatWeekday() {
        val alarms = listOf(alarm("a", 7, 0))
        assertThat(firstAlarmOn(alarms, thursday, evening)).isEqualTo(LocalTime(7, 0))
        assertThat(firstAlarmOn(alarms, saturday, evening)).isNull()
    }

    @Test
    fun earliestOfSeveral() {
        val alarms = listOf(alarm("a", 7, 30), alarm("b", 6, 45))
        assertThat(firstAlarmOn(alarms, thursday, evening)).isEqualTo(LocalTime(6, 45))
    }

    @Test
    fun oneOffRingsTomorrowWhenItsTimePassed() {
        val once = listOf(alarm("a", 7, 0, days = emptySet()))
        assertThat(firstAlarmOn(once, thursday, evening)).isEqualTo(LocalTime(7, 0))
        assertThat(firstAlarmOn(once, thursday, LocalDateTime(thursday, LocalTime(6, 0)))).isEqualTo(LocalTime(7, 0))
        assertThat(firstAlarmOn(once, friday, evening)).isNull()
    }

    @Test
    fun todayOnlyCountsAlarmsStillToCome() {
        val alarms = listOf(alarm("a", 7, 0), alarm("b", 18, 0))
        val thursdayMorning = LocalDateTime(thursday, LocalTime(9, 0))
        assertThat(firstAlarmOn(alarms, thursday, thursdayMorning)).isEqualTo(LocalTime(18, 0))
        assertThat(firstAlarmOn(listOf(alarm("a", 7, 0)), thursday, thursdayMorning)).isNull()
    }

    @Test
    fun offAndTestAlarmIgnored() {
        val alarms = listOf(alarm("a", 6, 0, enabled = false), alarm(TEST_ALARM_ID, 5, 0))
        assertThat(firstAlarmOn(alarms, thursday, evening)).isNull()
    }
}
