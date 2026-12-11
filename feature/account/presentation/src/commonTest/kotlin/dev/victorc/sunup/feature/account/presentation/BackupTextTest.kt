package dev.victorc.sunup.feature.account.presentation

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import dev.victorc.sunup.core.domain.backup.BackupError
import dev.victorc.sunup.core.domain.backup.BackupState
import kotlin.test.Test
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

class BackupTextTest {

    private val zone = TimeZone.UTC
    private val now = at("2026-11-22T10:00:00Z")

    private fun at(text: String): Long = Instant.parse(text).toEpochMilliseconds()

    @Test
    fun offShowsNothing() {
        assertThat(backupUi(BackupState.Off, now, zone)).isNull()
    }

    @Test
    fun onSaysWhenTheLastBackupWas() {
        assertThat(backupUi(BackupState.On(at("2026-11-22T09:58:00Z")), now, zone))
            .isEqualTo(BackupUi("Backup is on", "Last backup: 2 minutes ago", "Back up now", BackupTone.GOOD))
    }

    @Test
    fun choicePendingAsksToChoose() {
        assertThat(backupUi(BackupState.ChoicePending, now, zone)).isEqualTo(
            BackupUi("Backup is paused", "Choose between your backup and this phone's.", "Choose", BackupTone.WAITING),
        )
    }

    @Test
    fun beforeTheFirstBackup() {
        assertThat(backupUi(BackupState.On(null), now, zone)?.detail).isEqualTo("Nothing backed up yet")
    }

    @Test
    fun howLongAgo() {
        assertThat(lastBackupText(at("2026-11-22T09:59:40Z"), now, zone)).isEqualTo("just now")
        assertThat(lastBackupText(at("2026-11-22T09:59:00Z"), now, zone)).isEqualTo("1 minute ago")
        assertThat(lastBackupText(at("2026-11-22T09:01:00Z"), now, zone)).isEqualTo("59 minutes ago")
        assertThat(lastBackupText(at("2026-11-22T07:05:00Z"), now, zone)).isEqualTo("today 07:05")
        assertThat(lastBackupText(at("2026-11-21T22:14:00Z"), now, zone)).isEqualTo("yesterday 22:14")
        assertThat(lastBackupText(at("2026-11-18T08:00:00Z"), now, zone)).isEqualTo("18 Nov")
    }

    @Test
    fun aClockMovedBackStillReadsSensibly() {
        // The last backup looks like it is in the future: say "just now", not a negative time.
        assertThat(lastBackupText(at("2026-11-22T10:30:00Z"), now, zone)).isEqualTo("just now")
    }

    @Test
    fun runningSaysHowMuchThereIsToSend() {
        assertThat(backupUi(BackupState.Running(3), now, zone))
            .isEqualTo(BackupUi("Backing up…", "3 changes to send", null, BackupTone.BUSY))
        assertThat(backupUi(BackupState.Running(1), now, zone)?.detail).isEqualTo("1 change to send")
        assertThat(backupUi(BackupState.Running(0), now, zone)?.detail).isEqualTo("Checking for changes")
    }

    @Test
    fun waitingForInternet() {
        assertThat(backupUi(BackupState.Waiting(at("2026-11-21T22:14:00Z"), BackupError.NO_INTERNET), now, zone))
            .isEqualTo(BackupUi("Waiting for internet", "Last backup: yesterday 22:14. Tries again the next time you open Sunup.", "Try again", BackupTone.WAITING))
    }

    @Test
    fun anotherProblem() {
        assertThat(backupUi(BackupState.Waiting(null, BackupError.UNKNOWN), now, zone))
            .isEqualTo(BackupUi("Backup didn't finish", "Nothing backed up yet. Tries again the next time you open Sunup.", "Try again", BackupTone.WAITING))
    }
}
