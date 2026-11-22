package dev.victorc.sunup.core.sync.account

import dev.victorc.sunup.core.domain.EmptyResult
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.account.AccountError
import dev.victorc.sunup.core.domain.account.AccountRepository
import dev.victorc.sunup.core.domain.account.AccountState
import dev.victorc.sunup.core.domain.account.AvatarColor
import dev.victorc.sunup.core.domain.account.Privacy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * For a build without a Supabase project (no keys in local.properties): the app has no account
 * features, and nothing here touches the network.
 */
internal class UnavailableAccountRepository : AccountRepository {
    override val state: StateFlow<AccountState> = MutableStateFlow(AccountState.Unavailable)

    override suspend fun sendCode(email: String): EmptyResult<AccountError> = unavailable
    override suspend fun verifyCode(email: String, code: String): EmptyResult<AccountError> = unavailable
    override fun openSignInLink(link: String) = Unit
    override val linkProblem: StateFlow<AccountError?> = MutableStateFlow(null)
    override suspend fun isUsernameFree(username: String): Result<Boolean, AccountError> = unavailable
    override suspend fun saveProfile(name: String, username: String, color: AvatarColor): EmptyResult<AccountError> = unavailable
    override suspend fun savePrivacy(privacy: Privacy): EmptyResult<AccountError> = unavailable
    override suspend fun signOut(): EmptyResult<AccountError> = unavailable
    override suspend fun deleteAccount(): EmptyResult<AccountError> = unavailable

    private val unavailable = Result.Error(AccountError.UNKNOWN)
}
