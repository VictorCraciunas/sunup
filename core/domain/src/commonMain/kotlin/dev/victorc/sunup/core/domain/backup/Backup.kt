package dev.victorc.sunup.core.domain.backup

import dev.victorc.sunup.core.domain.Error

enum class BackupError : Error { NO_INTERNET, NOT_SIGNED_IN, UNKNOWN }

/** What You shows about the backup (mockups M4 and K5). Times are epoch milliseconds. */
sealed interface BackupState {
    /** Signed out, no profile yet, or a build without Supabase: there is no backup. */
    data object Off : BackupState

    /** "Backup is on". [lastBackupAt] is null before the first one. */
    data class On(val lastBackupAt: Long?) : BackupState

    /** Sending [changes] rows right now. */
    data class Running(val changes: Int) : BackupState

    /** The last try failed; it is tried again the next time the app is opened (and by "Try again"). */
    data class Waiting(val lastBackupAt: Long?, val reason: BackupError) : BackupState

    /**
     * Signed in to an account whose backup came from another phone: nothing is sent until the
     * person picks "Use my backup" or "Keep this phone's", so the two never mix.
     */
    data object ChoicePending : BackupState
}

/**
 * Which rows one run sends: those changed at or after [from]. When all of them arrived, the
 * mark becomes [until], the moment the run started looking.
 */
data class BackupWindow(val from: Long, val until: Long)

/**
 * How far before the mark a run looks again. A row gets its time a moment before it is
 * written, so one stamped just before a run looked, and written just after, would otherwise
 * stay below the mark for good. Sending a row twice is harmless.
 */
const val BACKUP_OVERLAP_MILLIS = 60_000L

/**
 * The window of the next run.
 *
 * @param mark the last successful run's `until`; null before the first backup
 * @param now the phone's clock, epoch milliseconds
 */
fun backupWindow(mark: Long?, now: Long): BackupWindow {
    // A clock moved back makes new changes look older than the last backup: send everything.
    val from = if (mark == null || mark > now) 0 else maxOf(0, mark - BACKUP_OVERLAP_MILLIS)
    return BackupWindow(from = from, until = now)
}
