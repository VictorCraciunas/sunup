package dev.victorc.sunup.core.sync

import dev.victorc.sunup.core.domain.account.AccountRepository
import dev.victorc.sunup.core.domain.backup.BackupPause
import dev.victorc.sunup.core.domain.backup.BackupRepository
import dev.victorc.sunup.core.domain.backup.RestoreRepository
import dev.victorc.sunup.core.sync.account.SupabaseAccountRepository
import dev.victorc.sunup.core.sync.account.UnavailableAccountRepository
import dev.victorc.sunup.core.sync.backup.BackupTables
import dev.victorc.sunup.core.sync.backup.RoomRestoreTarget
import dev.victorc.sunup.core.sync.backup.SupabaseBackupRepository
import dev.victorc.sunup.core.sync.backup.SupabaseBackupServer
import dev.victorc.sunup.core.sync.backup.SupabaseRestoreRepository
import dev.victorc.sunup.core.sync.backup.UnavailableBackupRepository
import dev.victorc.sunup.core.sync.backup.UnavailableRestoreRepository
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.dsl.module

/**
 * Sunup's online side. Koin singletons are lazy: the Supabase client (and its stored session)
 * is only created when the app's own screens ask for it (the app's root does, when it is
 * first shown, for the backup), never from the alarm receivers, the alarm service or the
 * ringing screen.
 *
 * The backup needs the database's DAOs, the settings (dataModule) and, per platform, a
 * [BackupPause] that says when an alarm is ringing.
 */
val syncModule = module {
    single { SupabaseSettings.fromBuild() }
    single { SupabaseHolder(createSupabase(get())) }
    single<AccountRepository> {
        val client = get<SupabaseHolder>().client
        if (client == null) UnavailableAccountRepository() else SupabaseAccountRepository(client, onlineScope())
    }
    single<BackupRepository> {
        val client = get<SupabaseHolder>().client
        if (client == null) {
            UnavailableBackupRepository()
        } else {
            SupabaseBackupRepository(
                server = SupabaseBackupServer(client),
                source = BackupTables(decks = get(), notes = get(), states = get(), log = get(), sessions = get(), alarms = get()),
                scope = onlineScope(),
                account = get(),
                marks = get(),
                // Without one (it is bound per platform), nothing pauses the backup.
                pause = getOrNull<BackupPause>() ?: BackupPause { false },
                clock = get(),
                settings = get(),
            )
        }
    }
    // Restore: the first run on a new phone. Needs RestoreWriter (the database module).
    single<RestoreRepository> {
        val client = get<SupabaseHolder>().client
        if (client == null) {
            UnavailableRestoreRepository()
        } else {
            SupabaseRestoreRepository(
                server = SupabaseBackupServer(client),
                target = RoomRestoreTarget(get()),
                account = get(),
                marks = get(),
                settings = get(),
                clock = get(),
            )
        }
    }
}

/** A problem with the account or the backup must never take the app, and its alarms, down with it. */
private fun onlineScope() = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, _ -> })
