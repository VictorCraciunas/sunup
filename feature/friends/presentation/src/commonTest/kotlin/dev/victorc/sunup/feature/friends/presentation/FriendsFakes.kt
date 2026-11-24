package dev.victorc.sunup.feature.friends.presentation

import dev.victorc.sunup.core.domain.EmptyResult
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.account.AccountError
import dev.victorc.sunup.core.domain.account.AccountRepository
import dev.victorc.sunup.core.domain.account.AccountState
import dev.victorc.sunup.core.domain.account.AvatarColor
import dev.victorc.sunup.core.domain.account.Privacy
import dev.victorc.sunup.core.domain.account.Profile
import dev.victorc.sunup.core.domain.friends.FoundPerson
import dev.victorc.sunup.core.domain.friends.FriendsError
import dev.victorc.sunup.core.domain.friends.FriendsOverview
import dev.victorc.sunup.core.domain.friends.FriendsRepository
import dev.victorc.sunup.core.domain.friends.Person
import dev.victorc.sunup.core.domain.friends.Relation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.datetime.LocalDate

internal val alexProfile = Profile("u1", "Alex", "alex", AvatarColor.SUN)
internal val signedIn = AccountState.SignedIn(alexProfile, "a@b.co")

internal fun person(id: String, name: String) = Person(id, name, name.lowercase(), AvatarColor.SKY)

class FakeFriends : FriendsRepository {
    var overviewResult: Result<FriendsOverview, FriendsError> = Result.Success(FriendsOverview(emptyList(), emptyList()))
    var findResult: Result<List<FoundPerson>, FriendsError> = Result.Success(emptyList())
    var inviteResult: Result<FoundPerson, FriendsError> = Result.Error(FriendsError.NOT_FOUND)
    var requestAnswer: Relation = Relation.REQUESTED
    var code = "SUN-4K7Q9M"

    val overviews = mutableListOf<LocalDate>()
    val searches = mutableListOf<String>()
    val calls = mutableListOf<String>()

    override suspend fun overview(today: LocalDate): Result<FriendsOverview, FriendsError> {
        overviews += today
        return overviewResult
    }

    override suspend fun find(query: String): Result<List<FoundPerson>, FriendsError> {
        searches += query
        return findResult
    }

    override suspend fun personForInvite(code: String): Result<FoundPerson, FriendsError> = inviteResult

    override suspend fun sendRequest(userId: String): Result<Relation, FriendsError> {
        calls += "request $userId"
        return Result.Success(requestAnswer)
    }

    override suspend fun accept(userId: String): EmptyResult<FriendsError> = done("accept $userId")
    override suspend fun forgetRequest(userId: String): EmptyResult<FriendsError> = done("forget $userId")
    override suspend fun remove(userId: String): EmptyResult<FriendsError> = done("remove $userId")
    override suspend fun block(userId: String): EmptyResult<FriendsError> = done("block $userId")
    override suspend fun myInviteCode(): Result<String, FriendsError> = Result.Success(code)

    private fun done(call: String): EmptyResult<FriendsError> {
        calls += call
        return Result.Success(Unit)
    }
}

class FakeAccount(initial: AccountState = signedIn) : AccountRepository {
    override val state = MutableStateFlow(initial)
    override val linkProblem: StateFlow<AccountError?> = MutableStateFlow(null)
    override suspend fun sendCode(email: String): EmptyResult<AccountError> = Result.Success(Unit)
    override suspend fun verifyCode(email: String, code: String): EmptyResult<AccountError> = Result.Success(Unit)
    override fun openSignInLink(link: String) = Unit
    override suspend fun isUsernameFree(username: String): Result<Boolean, AccountError> = Result.Success(true)
    override suspend fun saveProfile(name: String, username: String, color: AvatarColor): EmptyResult<AccountError> = Result.Success(Unit)
    override suspend fun savePrivacy(privacy: Privacy): EmptyResult<AccountError> = Result.Success(Unit)
    override suspend fun signOut(): EmptyResult<AccountError> = Result.Success(Unit)
    override suspend fun deleteAccount(): EmptyResult<AccountError> = Result.Success(Unit)
}
