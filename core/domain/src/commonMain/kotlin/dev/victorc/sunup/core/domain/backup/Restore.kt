package dev.victorc.sunup.core.domain.backup

import dev.victorc.sunup.core.domain.EmptyResult
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.wakeup.WakeAlarm

/** What a backup holds, for "Found your backup" (mockup L2). */
data class BackupSummary(
    val decks: Int,
    /** The cards of the decks (map decks' countries aren't in the backup, so they aren't counted). */
    val cards: Int,
    val alarms: Int,
    /** Days ever woken up by answering. */
    val sunrises: Int,
    /** Sunrises in a row, as on Home. */
    val streak: Int,
)

/**
 * Brings a backup back onto this phone (a new phone, or after a reinstall). Implemented in
 * :core:sync on Supabase.
 */
interface RestoreRepository {
    /** Downloads the signed-in person's backup and keeps it for [restore]. Null: there is none. */
    suspend fun find(): Result<BackupSummary?, BackupError>

    /** What this phone holds itself, for "Which one do you want to keep?" (the test alarm isn't counted). */
    suspend fun thisPhone(): Result<BackupSummary, BackupError>

    /**
     * Writes what [find] downloaded into the phone, all or nothing, then puts the "You're up!"
     * switches back. Map decks are rebuilt with [rebuildMap] (their countries come with the
     * app), then get their settings and progress back. With [replace] ("Use my backup" on a
     * phone already set up), the phone's own decks, cards, progress, answers and mornings are
     * deleted in the same go. Afterwards this phone backs up to this account; with [replace],
     * only once [adopt] says the alarms are swapped too.
     *
     * The alarms aren't set: they're returned, to go through the alarm engine like any alarm.
     */
    suspend fun restore(
        rebuildMap: suspend (packId: String) -> Unit,
        replace: Boolean = false,
    ): Result<List<WakeAlarm>, BackupError>

    /**
     * After "Use my backup", once the backup's alarms are set and the phone's old ones removed:
     * from now on this phone backs up to this account. Until then (the app stopped half-way)
     * the backup stays paused and the choice is asked again. [sendAll]: the phone kept some of
     * its own alarms, so its first backup sends everything, not only what changes from now.
     */
    suspend fun adopt(sendAll: Boolean = false)

    /**
     * "Start fresh" and "Keep this phone's": deletes the person's backup, so this phone's doesn't
     * mix with the old one's. Afterwards this phone backs up to this account.
     */
    suspend fun forget(): EmptyResult<BackupError>
}
