package dev.victorc.sunup.core.sync.account

import dev.victorc.sunup.core.domain.EmptyResult
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.account.AccountError
import dev.victorc.sunup.core.domain.account.AccountRepository
import dev.victorc.sunup.core.domain.account.AccountState
import dev.victorc.sunup.core.domain.account.AvatarColor
import dev.victorc.sunup.core.domain.account.EmailRules
import dev.victorc.sunup.core.domain.account.Privacy
import dev.victorc.sunup.core.domain.account.Profile
import dev.victorc.sunup.core.domain.account.SignInLink
import dev.victorc.sunup.core.domain.account.UsernameRules
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.OtpType
import io.github.jan.supabase.auth.SignOutScope
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.parseSessionFromUrl
import io.github.jan.supabase.auth.providers.builtin.OTP
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.auth.user.UserInfo
import io.github.jan.supabase.functions.functions
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The Sunup account on Supabase: Auth for the email code, the `profiles` table for the profile,
 * the `delete-account` Edge Function for deleting.
 *
 * Every call catches Supabase's exceptions and answers with an [AccountError]. A copy of the
 * profile is kept with the signed-in session (the user's metadata), so a phone that starts
 * without internet still knows who is signed in.
 */
internal class SupabaseAccountRepository(
    private val client: SupabaseClient,
    private val scope: CoroutineScope,
) : AccountRepository {

    private val _state = MutableStateFlow<AccountState>(AccountState.SignedOut)
    override val state: StateFlow<AccountState> = _state.asStateFlow()

    private val _linkProblem = MutableStateFlow<AccountError?>(null)
    override val linkProblem: StateFlow<AccountError?> = _linkProblem.asStateFlow()

    /** One read or write of the profile at a time, so the last one is the one shown. */
    private val profileLock = Mutex()

    /** The last profile copied next to the session (see [remember]); keeps it from being rewritten in a loop. */
    private var lastRemembered: ProfileRow? = null

    init {
        scope.launch {
            // Before any network: who was signed in last time, from the session kept on the phone.
            showRemembered()
            // collectLatest: a newer status (a sign-out, say) cancels a profile request still on its way.
            client.auth.sessionStatus.collectLatest { status ->
                when (status) {
                    is SessionStatus.Authenticated -> status.session.user?.let { refresh(it) }
                    is SessionStatus.NotAuthenticated -> _state.value = AccountState.SignedOut
                    // The session ran out and couldn't be renewed (usually no internet): still signed in.
                    is SessionStatus.RefreshFailure -> showRemembered()
                    // Starting up, or the app went to the background: keep what we know.
                    SessionStatus.Initializing -> Unit
                }
            }
        }
    }

    override suspend fun sendCode(email: String): EmptyResult<AccountError> {
        val address = email.trim()
        if (!EmailRules.looksValid(address)) return Result.Error(AccountError.INVALID_EMAIL)
        _linkProblem.value = null
        // The email's link comes back to "sunup://login" (set where the client is made).
        return attempt {
            client.auth.signInWith(OTP) {
                this.email = address
                createUser = true
            }
        }
    }

    override suspend fun verifyCode(email: String, code: String): EmptyResult<AccountError> {
        val address = email.trim()
        val current = client.auth.currentUserOrNull()
        // Skipped only when this very email is already signed in: its code was accepted a moment
        // ago and just loading the profile failed. Any other case checks the code with Supabase.
        if (current == null || !current.email.equals(address, ignoreCase = true)) {
            val verified = attempt {
                client.auth.verifyEmailOtp(type = OtpType.Email.EMAIL, email = address, token = code.filter { it.isDigit() })
            }
            if (verified is Result.Error) return verified
        }
        val user = client.auth.currentUserOrNull() ?: return Result.Error(noUser())
        val problem = refresh(user)
        return if (problem != null && _state.value == AccountState.SignedOut) Result.Error(problem) else Result.Success(Unit)
    }

    override fun openSignInLink(link: String) {
        if (!SignInLink.matches(link)) return
        scope.launch {
            _linkProblem.value = null
            val result = signInFromLink(link)
            if (result is Result.Error) _linkProblem.value = result.error
        }
    }

    /** The link carries the signed-in session after its "#"; this takes it over and loads the profile. */
    private suspend fun signInFromLink(link: String): EmptyResult<AccountError> {
        linkError(link)?.let { return Result.Error(it) }
        return try {
            val session = client.auth.parseSessionFromUrl(link)
            val user = client.auth.retrieveUser(session.accessToken)
            client.auth.importSession(session.copy(user = user))
            val problem = refresh(user)
            if (problem != null && _state.value == AccountState.SignedOut) Result.Error(problem) else Result.Success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Not a sign-in link after all (no session in it), or the server said no.
            Result.Error(e.toAccountError())
        }
    }

    override suspend fun isUsernameFree(username: String): Result<Boolean, AccountError> {
        if (UsernameRules.problem(username) != null) return Result.Success(false)
        // Their own username is "free" for them.
        val mine = (_state.value as? AccountState.SignedIn)?.profile?.username
        if (mine == username) return Result.Success(true)
        return try {
            val free = client.postgrest
                .rpc("username_available", buildJsonObject { put("candidate", username) })
                .decodeAs<Boolean>()
            Result.Success(free)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.Error(e.toAccountError())
        }
    }

    override suspend fun saveProfile(name: String, username: String, color: AvatarColor): EmptyResult<AccountError> {
        val user = client.auth.currentUserOrNull() ?: return Result.Error(noUser())
        val cleanName = name.trim()
        val cleanUsername = UsernameRules.clean(username)
        // The screens check this first; the repository stays safe on its own.
        if (cleanName.isEmpty() || cleanName.length > NAME_MAX || UsernameRules.problem(cleanUsername) != null) {
            return Result.Error(AccountError.UNKNOWN)
        }
        val privacy = (_state.value as? AccountState.SignedIn)?.profile?.privacy ?: Privacy()
        return save(Profile(userId = user.id, name = cleanName, username = cleanUsername, color = color, privacy = privacy), user)
    }

    override suspend fun savePrivacy(privacy: Privacy): EmptyResult<AccountError> {
        val user = client.auth.currentUserOrNull() ?: return Result.Error(noUser())
        val current = (_state.value as? AccountState.SignedIn)?.profile ?: return Result.Error(AccountError.NOT_SIGNED_IN)
        return save(current.copy(privacy = privacy), user)
    }

    override suspend fun signOut(): EmptyResult<AccountError> {
        try {
            client.auth.signOut(SignOutScope.LOCAL)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Without internet the server can't be told, but this phone still signs out.
            forgetSession()
        }
        _state.value = AccountState.SignedOut
        return Result.Success(Unit)
    }

    override suspend fun deleteAccount(): EmptyResult<AccountError> {
        if (client.auth.currentUserOrNull() == null) return Result.Error(noUser())
        val deleted = attempt { client.functions.invoke(DELETE_FUNCTION) }
        // Any problem keeps the account, and the panel open: "deleted" is only ever said when
        // the server said so. (The function answers "deleted" for an account that is already gone.)
        if (deleted is Result.Error) return deleted
        // The user no longer exists on the server; only this phone's copy of the session is left.
        forgetSession()
        _state.value = AccountState.SignedOut
        return Result.Success(Unit)
    }

    private suspend fun save(profile: Profile, user: UserInfo): EmptyResult<AccountError> {
        val row = profile.toRow()
        return profileLock.withLock {
            val saved = attempt { client.from(TABLE).upsert(row) }
            if (saved is Result.Success) {
                show(user, row)
                // The offline copy is written on the side: the profile itself is already saved.
                lastRemembered = row
                scope.launch { remember(row) }
            }
            saved
        }
    }

    /**
     * Loads [user]'s profile into [state]. Without internet it falls back to the copy kept
     * with the session. Returns what went wrong, or null.
     */
    private suspend fun refresh(user: UserInfo): AccountError? = try {
        profileLock.withLock {
            val row = client.from(TABLE)
                .select(Columns.list(PROFILE_COLUMNS)) { filter { eq("user_id", user.id) } }
                .decodeSingleOrNull<ProfileRow>()
            show(user, row)
            // The offline copy is missing or old (writing it failed last time): write it again, once.
            if (row != null && row != remembered(user) && row != lastRemembered) {
                lastRemembered = row
                scope.launch { remember(row) }
            }
        }
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        remembered(user)?.let { show(user, it) }
        e.toAccountError()
    }

    /** A sign-out may have happened while a request was on its way: never bring the account back after it. */
    private fun show(user: UserInfo, row: ProfileRow?) {
        if (client.auth.sessionStatus.value !is SessionStatus.NotAuthenticated) {
            _state.value = accountState(user.id, user.email, row)
        }
    }

    /**
     * Shows who is signed in from the session stored on the phone, if nothing better is known
     * yet: the last known profile, or "signed in, no profile yet" when there is no copy of one
     * (the app was closed between the code and the profile).
     */
    private suspend fun showRemembered() {
        if (_state.value != AccountState.SignedOut) return
        val session = try {
            client.auth.sessionManager.loadSessionOrNull()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        val user = session?.user ?: return
        show(user, remembered(user))
    }

    /** Keeps a copy of the profile in the user's metadata, which is stored with the session. Best effort. */
    private suspend fun remember(row: ProfileRow) {
        try {
            client.auth.updateUser {
                data { put(REMEMBERED_PROFILE, json.encodeToJsonElement(ProfileRow.serializer(), row)) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The profile itself is saved; only the offline copy is stale until the next save.
        }
    }

    /**
     * The copy made by [remember]. Only a convenience for showing who is signed in: the person
     * can edit their own metadata, so it must never decide what they're allowed to do.
     */
    private fun remembered(user: UserInfo): ProfileRow? {
        val copy = user.userMetadata?.get(REMEMBERED_PROFILE) ?: return null
        return runCatching { json.decodeFromJsonElement(ProfileRow.serializer(), copy) }
            .getOrNull()
            ?.takeIf { it.userId == user.id }
    }

    /**
     * Why there is no signed-in user right now. Really signed out, or (the session ran out and
     * there's no internet to renew it, or the app just came back) just not reachable.
     */
    private fun noUser(): AccountError =
        if (client.auth.sessionStatus.value is SessionStatus.NotAuthenticated) AccountError.NOT_SIGNED_IN else AccountError.NO_INTERNET

    private suspend fun forgetSession() {
        try {
            client.auth.clearSession()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Nothing more to do: the state already says signed out.
        }
    }

    private suspend fun attempt(call: suspend () -> Unit): EmptyResult<AccountError> = try {
        call()
        Result.Success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.Error(e.toAccountError())
    }

    private companion object {
        const val TABLE = "profiles"
        const val DELETE_FUNCTION = "delete-account"
        const val REMEMBERED_PROFILE = "sunup_profile"
        const val NAME_MAX = 40
        val json = Json { ignoreUnknownKeys = true }
    }
}
