package dev.victorc.sunup.core.domain.account

import dev.victorc.sunup.core.domain.EmptyResult
import dev.victorc.sunup.core.domain.Result
import kotlinx.coroutines.flow.StateFlow

/**
 * The optional Sunup account: sign in with an email code, a profile, privacy choices.
 * Implemented in :core:sync on Supabase. Never called on the alarm's path (Rule #1).
 */
interface AccountRepository {
    val state: StateFlow<AccountState>

    /** Emails a 6-digit code to [email]; a first-time email gets an account when the code is confirmed. */
    suspend fun sendCode(email: String): EmptyResult<AccountError>

    /** Signs in with the code from the email. [state] then becomes NeedsProfile or SignedIn. */
    suspend fun verifyCode(email: String, code: String): EmptyResult<AccountError>

    /**
     * The phone opened Sunup from the link in the sign-in email (see [SignInLink]). Signs in
     * on the side: [state] becomes NeedsProfile or SignedIn, or [linkProblem] says why not.
     * Anything that isn't a sign-in link is ignored.
     */
    fun openSignInLink(link: String)

    /** Why the last sign-in link didn't work (expired, already used). Null again once another email is sent. */
    val linkProblem: StateFlow<AccountError?>

    /** Whether nobody has [username] yet (already cleaned and valid by [UsernameRules]). */
    suspend fun isUsernameFree(username: String): Result<Boolean, AccountError>

    /** Creates the profile, or changes its name, username and colour. Privacy is kept. */
    suspend fun saveProfile(name: String, username: String, color: AvatarColor): EmptyResult<AccountError>

    suspend fun savePrivacy(privacy: Privacy): EmptyResult<AccountError>

    /** Signs out on this phone. Everything stored on the phone stays. */
    suspend fun signOut(): EmptyResult<AccountError>

    /** Deletes the account and everything stored with it on the server, then signs out. */
    suspend fun deleteAccount(): EmptyResult<AccountError>
}
