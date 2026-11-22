package dev.victorc.sunup.core.sync.account

import dev.victorc.sunup.core.domain.account.AvatarColor
import dev.victorc.sunup.core.domain.account.FindableBy
import dev.victorc.sunup.core.domain.account.Privacy
import dev.victorc.sunup.core.domain.account.Profile
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * One row of `public.profiles` (supabase/migrations/20261122000001_profiles.sql), without the
 * two timestamps the database fills in. No defaults here, so every column is always sent.
 */
@Serializable
internal data class ProfileRow(
    @SerialName("user_id") val userId: String,
    @SerialName("name") val name: String,
    @SerialName("username") val username: String,
    @SerialName("avatar_color") val avatarColor: String,
    @SerialName("findable_by") val findableBy: String,
    @SerialName("ask_before_cards") val askBeforeCards: Boolean,
    @SerialName("share_sunrises") val shareSunrises: Boolean,
)

/** The columns [ProfileRow] reads, for `select`. */
internal val PROFILE_COLUMNS = listOf(
    "user_id", "name", "username", "avatar_color", "findable_by", "ask_before_cards", "share_sunrises",
)

/** A value this version doesn't know (written by a newer app) falls back to the default. */
internal fun ProfileRow.toProfile(): Profile = Profile(
    userId = userId,
    name = name,
    username = username,
    color = AvatarColor.entries.firstOrNull { it.name == avatarColor } ?: AvatarColor.SUN,
    privacy = Privacy(
        findableBy = FindableBy.entries.firstOrNull { it.name == findableBy } ?: FindableBy.FRIENDS_OF_FRIENDS,
        askBeforeCards = askBeforeCards,
        shareSunrises = shareSunrises,
    ),
)

internal fun Profile.toRow(): ProfileRow = ProfileRow(
    userId = userId,
    name = name,
    username = username,
    avatarColor = color.name,
    findableBy = privacy.findableBy.name,
    askBeforeCards = privacy.askBeforeCards,
    shareSunrises = privacy.shareSunrises,
)
