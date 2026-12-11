package dev.victorc.sunup.core.sync

import dev.victorc.sunup.core.domain.account.AccountRepository
import dev.victorc.sunup.core.domain.backup.BackupPause
import dev.victorc.sunup.core.domain.backup.BackupRepository
import dev.victorc.sunup.core.domain.backup.RestoreRepository
import dev.victorc.sunup.core.domain.duel.DuelRepository
import dev.victorc.sunup.core.domain.duel.DuelSync
import dev.victorc.sunup.core.domain.friends.DeviceUnlocked
import dev.victorc.sunup.core.domain.friends.FriendsRepository
import dev.victorc.sunup.core.domain.friends.SunriseSharing
import dev.victorc.sunup.core.sync.account.SupabaseAccountRepository
import dev.victorc.sunup.core.sync.account.UnavailableAccountRepository
import dev.victorc.sunup.core.sync.backup.BackupTables
import dev.victorc.sunup.core.sync.backup.RoomRestoreTarget
import dev.victorc.sunup.core.sync.backup.SupabaseBackupRepository
import dev.victorc.sunup.core.sync.backup.SupabaseBackupServer
import dev.victorc.sunup.core.sync.backup.SupabaseRestoreRepository
import dev.victorc.sunup.core.sync.backup.UnavailableBackupRepository
import dev.victorc.sunup.core.sync.backup.UnavailableRestoreRepository
import dev.victorc.sunup.core.sync.duel.SupabaseDuelRepository
import dev.victorc.sunup.core.sync.duel.SupabaseDuelSync
import dev.victorc.sunup.core.sync.duel.UnavailableDuelRepository
import dev.victorc.sunup.core.sync.friends.SupabaseFriendsRepository
import dev.victorc.sunup.core.sync.friends.SupabaseSunriseServer
import dev.victorc.sunup.core.sync.friends.SupabaseSunriseSharing
import dev.victorc.sunup.core.sync.friends.UnavailableFriendsRepository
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
                owner = get(),
            )
        }
    }
    single<FriendsRepository> {
        val client = get<SupabaseHolder>().client
        if (client == null) UnavailableFriendsRepository() else SupabaseFriendsRepository(client)
    }
    // The morning's wake-up note. Built cheaply: nothing (not even the client) is resolved until
    // a note goes out, and that only after the phone was unlocked. The DeviceUnlocked check is
    // bound per platform.
    single<SunriseSharing> {
        val unlocked = getOrNull<DeviceUnlocked>() ?: DeviceUnlocked { true }
        SupabaseSunriseSharing(
            server = lazy { get<SupabaseHolder>().client?.let { SupabaseSunriseServer(it) } },
            account = lazy { get() },
            sessions = lazy { get() },
            unlocked = unlocked,
            scope = onlineScope(),
            clock = get(),
        )
    }
    single<DuelRepository> {
        val client = get<SupabaseHolder>().client
        if (client == null) UnavailableDuelRepository() else SupabaseDuelRepository(client)
    }
    // Duels between the phone and the server: like the wake-up note, nothing is resolved until
    // the phone was unlocked. Needs LocalDuelRepository (dataModule).
    single<DuelSync> {
        SupabaseDuelSync(
            server = lazy { get() },
            account = lazy { get() },
            local = lazy { get() },
            alarms = lazy { get() },
            unlocked = getOrNull<DeviceUnlocked>() ?: DeviceUnlocked { true },
            scope = onlineScope(),
            clock = get(),
        )
    }
    // Restore: the first run on a new phone, or "Use my backup" after a later sign-in. Needs
    // RestoreWriter (the database module).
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
                source = BackupTables(decks = get(), notes = get(), states = get(), log = get(), sessions = get(), alarms = get()),
                owner = get(),
            )
        }
    }
}

/** A problem with the account or the backup must never take the app, and its alarms, down with it. */
private fun onlineScope() = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, _ -> })
