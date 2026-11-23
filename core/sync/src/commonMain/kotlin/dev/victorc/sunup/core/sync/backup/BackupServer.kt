package dev.victorc.sunup.core.sync.backup

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.postgrest.from
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray

/** Whether a request sent now would carry the person's sign-in. */
internal enum class ServerReady {
    YES,

    /** Not now: the sign-in is still loading or being renewed, or the app is in the background. */
    LATER,

    /** The sign-in ran out and couldn't be renewed: no internet. */
    NO_INTERNET,

    SIGNED_OUT,
}

/** The server's side of a backup run, so the run's rules can be tested without Supabase. */
internal interface BackupServer {
    suspend fun ready(): ServerReady

    /** Writes [rows] into [table]; a row with the same [conflict] columns is replaced. Throws on failure. */
    suspend fun upsert(table: String, conflict: String, rows: JsonArray)

    /** Removes the person's rows with these [ids] from [table]; ids that aren't there are fine. Throws on failure. */
    suspend fun delete(table: String, ids: List<String>)
}

internal class SupabaseBackupServer(private val client: SupabaseClient) : BackupServer {

    /**
     * supabase-kt only adds the person's token to a request while its session is
     * "Authenticated". It is "Initializing" while the stored sign-in loads, while an expired
     * one is renewed over the network, and all the time the app is in the background; a
     * request sent then goes out as a stranger and is refused. So: wait a little for it.
     */
    override suspend fun ready(): ServerReady {
        val status = withTimeoutOrNull(SESSION_WAIT) {
            client.auth.sessionStatus.first { it !is SessionStatus.Initializing }
        }
        return when (status) {
            is SessionStatus.Authenticated -> ServerReady.YES
            is SessionStatus.RefreshFailure -> ServerReady.NO_INTERNET
            is SessionStatus.NotAuthenticated -> ServerReady.SIGNED_OUT
            // Still initializing after the wait.
            else -> ServerReady.LATER
        }
    }

    override suspend fun upsert(table: String, conflict: String, rows: JsonArray) {
        client.from(table).upsert(body = rows) {
            onConflict = conflict
            // user_id isn't sent: the server fills in the signed-in person.
            defaultToNull = false
        }
    }

    override suspend fun delete(table: String, ids: List<String>) {
        // Row Level Security keeps it to the signed-in person's own rows.
        client.from(table).delete {
            filter { isIn("id", ids) }
        }
    }

    private companion object {
        val SESSION_WAIT = 15.seconds
    }
}
