package dev.victorc.sunup.core.sync

import dev.victorc.sunup.core.domain.account.AccountRepository
import dev.victorc.sunup.core.sync.account.SupabaseAccountRepository
import dev.victorc.sunup.core.sync.account.UnavailableAccountRepository
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.dsl.module

/**
 * Sunup's online side. Koin singletons are lazy: the Supabase client (and its stored session)
 * is only created when a screen first asks for the account (Home does, when it is first
 * shown), never from the alarm receivers, the alarm service or the ringing screen.
 */
val syncModule = module {
    single { SupabaseSettings.fromBuild() }
    single { SupabaseHolder(createSupabase(get())) }
    single<AccountRepository> {
        val client = get<SupabaseHolder>().client
        if (client == null) {
            UnavailableAccountRepository()
        } else {
            // An account problem must never take the app, and its alarms, down with it.
            val quiet = CoroutineExceptionHandler { _, _ -> }
            SupabaseAccountRepository(client, CoroutineScope(SupervisorJob() + Dispatchers.Default + quiet))
        }
    }
}
