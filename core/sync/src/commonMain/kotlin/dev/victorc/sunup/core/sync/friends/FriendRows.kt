package dev.victorc.sunup.core.sync.friends

import dev.victorc.sunup.core.domain.account.AvatarColor
import dev.victorc.sunup.core.domain.friends.FoundPerson
import dev.victorc.sunup.core.domain.friends.FriendMorning
import dev.victorc.sunup.core.domain.friends.FriendRequest
import dev.victorc.sunup.core.domain.friends.Person
import dev.victorc.sunup.core.domain.friends.Relation
import kotlin.time.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// What the SQL functions in supabase/migrations/20261123000002_friends.sql answer.

/** find_people, person_for_invite. */
@Serializable
internal data class PersonRow(
    @SerialName("user_id") val userId: String,
    val name: String,
    val username: String,
    @SerialName("avatar_color") val avatarColor: String,
    @SerialName("mutual_friends") val mutualFriends: Int = 0,
    val relation: String = "NONE",
)

/** friends_this_morning. */
@Serializable
internal data class FriendMorningRow(
    @SerialName("user_id") val userId: String,
    val name: String,
    val username: String,
    @SerialName("avatar_color") val avatarColor: String,
    val shares: Boolean,
    @SerialName("up_at") val upAt: String? = null,
    val streak: Int? = null,
)

/** friend_requests_for_me. */
@Serializable
internal data class RequestRow(
    @SerialName("user_id") val userId: String,
    val name: String,
    val username: String,
    @SerialName("avatar_color") val avatarColor: String,
    val incoming: Boolean,
)

/** What the phone sends to sunrises (user_id is filled in by the server). */
@Serializable
internal data class SunriseRow(
    val day: String,
    @SerialName("up_at") val upAt: String,
    val streak: Int,
)

private fun person(userId: String, name: String, username: String, color: String) =
    Person(userId, name, username, AvatarColor.entries.firstOrNull { it.name == color } ?: AvatarColor.SUN)

internal fun PersonRow.toDomain() = FoundPerson(person(userId, name, username, avatarColor), mutualFriends, relationOf(relation))

internal fun FriendMorningRow.toDomain() = FriendMorning(
    person = person(userId, name, username, avatarColor),
    shares = shares,
    upAt = upAt?.let { runCatching { Instant.parse(it) }.getOrNull() },
    streak = streak,
)

internal fun RequestRow.toDomain() = FriendRequest(person(userId, name, username, avatarColor), incoming)

internal fun relationOf(text: String): Relation = Relation.entries.firstOrNull { it.name == text } ?: Relation.NONE
