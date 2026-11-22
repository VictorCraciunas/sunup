package dev.victorc.sunup.feature.account.presentation

import dev.victorc.sunup.core.domain.EmptyResult
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.account.AccountError
import dev.victorc.sunup.core.domain.account.AccountRepository
import dev.victorc.sunup.core.domain.account.AccountState
import dev.victorc.sunup.core.domain.account.AvatarColor
import dev.victorc.sunup.core.domain.account.Privacy
import dev.victorc.sunup.core.domain.account.Profile
import kotlinx.coroutines.flow.MutableStateFlow

/** Answers with whatever the test set, and remembers every call. */
class FakeAccountRepository(initial: AccountState = AccountState.SignedOut) : AccountRepository {
    override val state = MutableStateFlow(initial)
    override val linkProblem = MutableStateFlow<AccountError?>(null)
    val openedLinks = mutableListOf<String>()

    var sendCodeResult: EmptyResult<AccountError> = Result.Success(Unit)
    var verifyCodeResult: EmptyResult<AccountError> = Result.Success(Unit)

    /** What [state] becomes when a code is accepted. */
    var stateAfterVerify: AccountState = AccountState.NeedsProfile(userId = "u1", email = "a@b.co")
    var usernameFreeResult: Result<Boolean, AccountError> = Result.Success(true)
    var saveProfileResult: EmptyResult<AccountError> = Result.Success(Unit)
    var savePrivacyResult: EmptyResult<AccountError> = Result.Success(Unit)
    var deleteResult: EmptyResult<AccountError> = Result.Success(Unit)

    val sentTo = mutableListOf<String>()
    val verified = mutableListOf<Pair<String, String>>()
    val usernameChecks = mutableListOf<String>()
    val savedProfiles = mutableListOf<Triple<String, String, AvatarColor>>()
    val savedPrivacy = mutableListOf<Privacy>()
    var signOuts = 0
    var deletes = 0

    override suspend fun sendCode(email: String): EmptyResult<AccountError> {
        sentTo += email
        return sendCodeResult
    }

    override suspend fun verifyCode(email: String, code: String): EmptyResult<AccountError> {
        verified += email to code
        if (verifyCodeResult is Result.Success) state.value = stateAfterVerify
        return verifyCodeResult
    }

    override fun openSignInLink(link: String) {
        openedLinks += link
    }

    override suspend fun isUsernameFree(username: String): Result<Boolean, AccountError> {
        usernameChecks += username
        return usernameFreeResult
    }

    override suspend fun saveProfile(name: String, username: String, color: AvatarColor): EmptyResult<AccountError> {
        savedProfiles += Triple(name, username, color)
        if (saveProfileResult is Result.Success) {
            val email = (state.value as? AccountState.NeedsProfile)?.email ?: (state.value as? AccountState.SignedIn)?.email.orEmpty()
            val privacy = (state.value as? AccountState.SignedIn)?.profile?.privacy ?: Privacy()
            state.value = AccountState.SignedIn(Profile("u1", name, username, color, privacy), email)
        }
        return saveProfileResult
    }

    override suspend fun savePrivacy(privacy: Privacy): EmptyResult<AccountError> {
        savedPrivacy += privacy
        val current = state.value
        if (savePrivacyResult is Result.Success && current is AccountState.SignedIn) {
            state.value = current.copy(profile = current.profile.copy(privacy = privacy))
        }
        return savePrivacyResult
    }

    override suspend fun signOut(): EmptyResult<AccountError> {
        signOuts++
        state.value = AccountState.SignedOut
        return Result.Success(Unit)
    }

    override suspend fun deleteAccount(): EmptyResult<AccountError> {
        deletes++
        if (deleteResult is Result.Success) state.value = AccountState.SignedOut
        return deleteResult
    }
}
