package dev.victorc.sunup.core.domain.account

import dev.victorc.sunup.core.domain.Error

/** The five avatar colours of the profile mockup (M3). */
enum class AvatarColor { SUN, SKY, INDIGO, LEAF, PEACH }

/** Who can find this person by typing their username (used by friends, M9). */
enum class FindableBy { ANYONE, FRIENDS_OF_FRIENDS, NO_ONE }

/** "Who can reach me" (mockup M6). The defaults are what a new account starts with. */
data class Privacy(
    val findableBy: FindableBy = FindableBy.FRIENDS_OF_FRIENDS,
    /** Friends' cards are shown the night before, to accept or not. */
    val askBeforeCards: Boolean = true,
    /** Friends see when this person woke up. Never whether they're on the app. */
    val shareSunrises: Boolean = true,
)

data class Profile(
    val userId: String,
    val name: String,
    /** Without the "@". Always passes [UsernameRules]. */
    val username: String,
    val color: AvatarColor,
    val privacy: Privacy = Privacy(),
)

/** Where this phone stands with a Sunup account. The app works the same in every state. */
sealed interface AccountState {
    /** This build has no Supabase project (no keys in local.properties): no account features. */
    data object Unavailable : AccountState

    data object SignedOut : AccountState

    /** Signed in, but the profile (name, username) was never saved: finish it first. */
    data class NeedsProfile(val userId: String, val email: String) : AccountState

    data class SignedIn(val profile: Profile, val email: String) : AccountState
}

enum class AccountError : Error {
    NO_INTERNET,
    INVALID_EMAIL,
    WRONG_CODE,
    CODE_EXPIRED,
    /** Too many emails or attempts in a short time. */
    TOO_MANY_TRIES,

    /** The email sender may not write to this address (Supabase's built-in one only writes to the project's team). */
    EMAIL_NOT_ALLOWED,
    USERNAME_TAKEN,
    NOT_SIGNED_IN,
    UNKNOWN,
}
