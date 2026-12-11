package dev.victorc.sunup.feature.account.presentation

import dev.victorc.sunup.core.domain.backup.BackupError
import dev.victorc.sunup.core.domain.backup.BackupState
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime

// TODO: move user-facing text to string resources once localization is set up.

/** How the backup's state is coloured on You (mockup K5). */
enum class BackupTone { GOOD, BUSY, WAITING }

/** The Backup card on You. [button] is null while a backup is running. */
data class BackupUi(val title: String, val detail: String, val button: String?, val tone: BackupTone)

/**
 * What You says about the backup (mockups M4 and K5). Null: there is no backup to talk about.
 *
 * @param now the phone's clock, epoch milliseconds
 */
internal fun backupUi(state: BackupState, now: Long, zone: TimeZone): BackupUi? = when (state) {
    BackupState.Off -> null
    BackupState.ChoicePending -> BackupUi(
        title = "Backup is paused",
        detail = "Choose between your backup and this phone's.",
        button = "Choose",
        tone = BackupTone.WAITING,
    )
    is BackupState.On -> BackupUi(
        title = "Backup is on",
        detail = state.lastBackupAt?.let { "Last backup: ${lastBackupText(it, now, zone)}" } ?: "Nothing backed up yet",
        button = "Back up now",
        tone = BackupTone.GOOD,
    )
    is BackupState.Running -> BackupUi(
        title = "Backing up…",
        detail = when (state.changes) {
            0 -> "Checking for changes"
            1 -> "1 change to send"
            else -> "${state.changes} changes to send"
        },
        button = null,
        tone = BackupTone.BUSY,
    )
    is BackupState.Waiting -> {
        val last = state.lastBackupAt?.let { "Last backup: ${lastBackupText(it, now, zone)}." } ?: "Nothing backed up yet."
        if (state.reason == BackupError.NO_INTERNET) {
            BackupUi("Waiting for internet", "$last $TRIES_AGAIN", "Try again", BackupTone.WAITING)
        } else {
            BackupUi("Backup didn't finish", "$last $TRIES_AGAIN", "Try again", BackupTone.WAITING)
        }
    }
}

/** "just now", "5 minutes ago", "today 07:05", "yesterday 22:14", "18 Nov". */
internal fun lastBackupText(at: Long, now: Long, zone: TimeZone): String {
    val minutes = (now - at) / 60_000
    val then = Instant.fromEpochMilliseconds(at).toLocalDateTime(zone)
    val today = Instant.fromEpochMilliseconds(now).toLocalDateTime(zone).date
    val time = "${then.hour.toString().padStart(2, '0')}:${then.minute.toString().padStart(2, '0')}"
    return when {
        // Under a minute, or the clock was moved back since.
        minutes < 1 -> "just now"
        minutes == 1L -> "1 minute ago"
        minutes < 60 -> "$minutes minutes ago"
        then.date == today -> "today $time"
        then.date == today.minus(1, DateTimeUnit.DAY) -> "yesterday $time"
        else -> "${then.date.day} ${MONTHS[then.month.ordinal]}"
    }
}

// What really happens: a backup is asked for when the app is opened (and when it is left).
private const val TRIES_AGAIN = "Tries again the next time you open Sunup."

private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
