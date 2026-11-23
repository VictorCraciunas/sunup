package dev.victorc.sunup.core.domain.backup

import assertk.assertThat
import assertk.assertions.isEqualTo
import kotlin.test.Test

class BackupWindowTest {

    @Test
    fun theFirstRunSendsEverything() {
        assertThat(backupWindow(mark = null, now = 5_000_000)).isEqualTo(BackupWindow(from = 0, until = 5_000_000))
    }

    @Test
    fun aLaterRunSendsWhatChangedSinceAndLooksBackAMinute() {
        assertThat(backupWindow(mark = 5_000_000, now = 9_000_000)).isEqualTo(BackupWindow(from = 4_940_000, until = 9_000_000))
    }

    @Test
    fun aRowStampedJustBeforeTheLastRunIsLookedAtAgain() {
        // A row gets its time a moment before it is written. One stamped just before the last
        // run looked, and written just after, is still found by the next run.
        assertThat(backupWindow(mark = 9_000_000, now = 9_000_000).from).isEqualTo(9_000_000 - BACKUP_OVERLAP_MILLIS)
    }

    @Test
    fun neverBeforeTheBeginning() {
        assertThat(backupWindow(mark = 10_000, now = 20_000).from).isEqualTo(0)
    }

    @Test
    fun aClockMovedBackSendsEverything() {
        // Rows written now would look older than the last backup; rather send all of it again.
        assertThat(backupWindow(mark = 9_000_000, now = 4_000_000)).isEqualTo(BackupWindow(from = 0, until = 4_000_000))
    }

    @Test
    fun aFailedRunKeepsTheOldMark() {
        // The mark only moves on success, so the next try starts from the same place.
        assertThat(backupWindow(mark = 5_000_000, now = 9_500_000).from).isEqualTo(4_940_000)
    }
}
