package dev.victorc.sunup.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import dev.victorc.sunup.core.domain.backup.BackupMarks
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.first

/**
 * Each person's backup mark, in the settings file. An unreadable file reads as "no mark"
 * (everything is sent again, which is harmless); a failed write leaves the old mark.
 */
class DataStoreBackupMarks(private val store: DataStore<Preferences>) : BackupMarks {

    override suspend fun get(userId: String): Long? = try {
        store.data.first()[key(userId)]
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    override suspend fun set(userId: String, mark: Long) {
        safeLocal { store.edit { it[key(userId)] = mark } }
    }

    override suspend fun clear(userId: String) {
        safeLocal { store.edit { it.remove(key(userId)) } }
    }

    private fun key(userId: String) = longPreferencesKey(backupMarkKey(userId))
}

/** One key per person: a different account on the same phone has its own mark. */
internal fun backupMarkKey(userId: String): String = "backup_mark_$userId"
