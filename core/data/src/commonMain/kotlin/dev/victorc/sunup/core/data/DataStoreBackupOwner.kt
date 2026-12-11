package dev.victorc.sunup.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.victorc.sunup.core.domain.backup.BackupOwner
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.first

/**
 * The account this phone backs up to, in the settings file. An unreadable file reads as "none"
 * (the backup then asks the server before sending, which is safe); a failed write keeps the old one.
 */
class DataStoreBackupOwner(private val store: DataStore<Preferences>) : BackupOwner {

    override suspend fun get(): String? = try {
        store.data.first()[KEY]
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    override suspend fun set(userId: String) {
        safeLocal { store.edit { it[KEY] = userId } }
    }

    private companion object {
        val KEY = stringPreferencesKey("backup_account")
    }
}
