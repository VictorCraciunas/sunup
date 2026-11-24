package dev.victorc.sunup.core.domain.friends

import dev.victorc.sunup.core.domain.EmptyResult
import dev.victorc.sunup.core.domain.Result
import kotlin.time.Instant
import kotlinx.datetime.LocalDate

/**
 * Friends on the Sunup account. Implemented in :core:sync on Supabase. Read when the Friends
 * tab opens: nothing is pushed. Never on the alarm's path (Rule #1).
 */
interface FriendsRepository {
    /** Every friend with their note for [today] (the phone's calendar date), and the requests. */
    suspend fun overview(today: LocalDate): Result<FriendsOverview, FriendsError>

    /** People whose username starts with [query] (3 characters at least), as their privacy allows. */
    suspend fun find(query: String): Result<List<FoundPerson>, FriendsError>

    /** Whose invite [code] this is. NOT_FOUND for an unknown code, or your own. */
    suspend fun personForInvite(code: String): Result<FoundPerson, FriendsError>

    /** REQUESTED, or FRIEND when they had asked you too. */
    suspend fun sendRequest(userId: String): Result<Relation, FriendsError>

    suspend fun accept(userId: String): EmptyResult<FriendsError>

    /** Declines a request from them, or cancels yours. They aren't told. */
    suspend fun forgetRequest(userId: String): EmptyResult<FriendsError>

    suspend fun remove(userId: String): EmptyResult<FriendsError>

    /** Ends the friendship and keeps them from finding or adding you. They aren't told. */
    suspend fun block(userId: String): EmptyResult<FriendsError>

    suspend fun myInviteCode(): Result<String, FriendsError>
}

/**
 * The note friends see: when this person was up this morning. Never suspends and never throws;
 * does nothing while signed out, with "Share my sunrises with friends" off, or before the phone
 * has been unlocked.
 */
interface SunriseSharing {
    /** A morning just ended with the person up (after the alarm stopped). */
    fun shareMorning(day: LocalDate, upAt: Instant, streak: Int)

    /** The app came to the front: sends today's note if it didn't go out. */
    fun catchUp()
}

/**
 * Android: true once the phone has been unlocked since it started (the account's storage can be
 * read then). iPhone: always true.
 */
fun interface DeviceUnlocked {
    fun isUnlocked(): Boolean
}
