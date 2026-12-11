package dev.victorc.sunup.core.domain.backup

import dev.victorc.sunup.core.domain.EmptyResult
import kotlinx.coroutines.flow.StateFlow

/**
 * Copies this phone's decks, cards, progress, mornings, alarms and "You're up!" switches to
 * the signed-in person's account. Implemented in :core:sync on Supabase.
 * Never called on the alarm's path (Rule #1), and never runs while an alarm rings.
 */
interface BackupRepository {
    val state: StateFlow<BackupState>

    /**
     * Asks for a backup soon and returns at once. Nothing happens while signed out, or while
     * an alarm rings or the morning is on screen ([BackupPause]). What can't be sent now
     * (the phone pauses an app that was left) is sent by the next run.
     */
    fun request()

    /** "Back up now" and "Try again": runs one backup and waits for it. */
    suspend fun backUpNow(): EmptyResult<BackupError>
}

/** Where each person's mark (see [backupWindow]) is kept on the phone. */
interface BackupMarks {
    /** Null before that person's first backup from this phone. */
    suspend fun get(userId: String): Long?

    suspend fun set(userId: String, mark: Long)

    /** Forgets it: that person's next backup from this phone sends everything again. */
    suspend fun clear(userId: String)
}

/**
 * Which account this phone backs up to. One phone per person: a backup never goes into an
 * account whose backup came from another phone until the person chose. Kept across sign-out,
 * so signing back in as the same person asks nothing.
 */
interface BackupOwner {
    /** Null before this phone backed up to any account. */
    suspend fun get(): String?

    suspend fun set(userId: String)
}

/** True while an alarm rings or the morning is on screen: no backup starts then. */
fun interface BackupPause {
    fun isOn(): Boolean
}
