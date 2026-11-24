package dev.victorc.sunup.core.domain.friends

import dev.victorc.sunup.core.domain.Error
import dev.victorc.sunup.core.domain.account.AvatarColor
import kotlin.time.Instant

/** Someone else, as Sunup shows them: never more than this. */
data class Person(val userId: String, val name: String, val username: String, val color: AvatarColor)

/** A friend and this morning's note. [upAt] and [streak] are null when not shared or not up yet. */
data class FriendMorning(val person: Person, val shares: Boolean, val upAt: Instant?, val streak: Int?)

/** [incoming]: they asked you; otherwise you asked them and are waiting. */
data class FriendRequest(val person: Person, val incoming: Boolean)

/** From your side: you asked (REQUESTED), they asked (INCOMING), or friends already. */
enum class Relation { NONE, REQUESTED, INCOMING, FRIEND }

data class FoundPerson(val person: Person, val mutualFriends: Int, val relation: Relation)

data class FriendsOverview(val friends: List<FriendMorning>, val requests: List<FriendRequest>)

enum class FriendsError : Error {
    NO_INTERNET,
    NOT_SIGNED_IN,

    /** No one has that invite code (or it's your own). */
    NOT_FOUND,
    UNKNOWN,
}
