package dev.victorc.sunup.core.sync

import dev.victorc.sunup.core.domain.account.SignInLink
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.functions.Functions
import io.github.jan.supabase.postgrest.Postgrest

/**
 * Where Sunup's Supabase project is. Both values are public (they ship inside the app); the
 * secret key is never here.
 */
internal data class SupabaseSettings(val url: String, val publishableKey: String) {

    /** False on a build without the two lines in local.properties: no account features then. */
    val isConfigured: Boolean
        get() = url.startsWith(HTTPS) && url.length > HTTPS.length && publishableKey.isNotBlank()

    companion object {
        private const val HTTPS = "https://"

        /** The values this build was made with (local.properties, see docs/SUPABASE.md). */
        fun fromBuild(): SupabaseSettings =
            SupabaseSettings(GeneratedSupabaseConfig.URL, GeneratedSupabaseConfig.PUBLISHABLE_KEY)
    }
}

/**
 * The client, or null when this build has no Supabase project. Koin can't hold a null, so it
 * travels in this holder.
 */
internal class SupabaseHolder(val client: SupabaseClient?)

/** Auth (email code sign-in), Postgrest (tables) and Functions (delete-account). */
internal fun createSupabase(settings: SupabaseSettings): SupabaseClient? {
    if (!settings.isConfigured) return null
    return try {
        createSupabaseClient(supabaseUrl = settings.url, supabaseKey = settings.publishableKey) {
            install(Auth) {
                // The link in the sign-in email comes back to the app at "sunup://login".
                scheme = SignInLink.SCHEME
                host = SignInLink.HOST
            }
            install(Postgrest)
            install(Functions)
        }
    } catch (e: Exception) {
        // A malformed URL, or storage that isn't ready. Home asks for the account at every
        // launch, so this must never crash: no account features this time instead.
        null
    }
}
