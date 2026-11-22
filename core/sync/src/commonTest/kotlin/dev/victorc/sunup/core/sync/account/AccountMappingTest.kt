package dev.victorc.sunup.core.sync.account

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import dev.victorc.sunup.core.domain.account.AccountError
import dev.victorc.sunup.core.domain.account.AccountState
import dev.victorc.sunup.core.domain.account.AvatarColor
import dev.victorc.sunup.core.domain.account.FindableBy
import dev.victorc.sunup.core.domain.account.Privacy
import dev.victorc.sunup.core.domain.account.Profile
import dev.victorc.sunup.core.domain.account.SignInLink
import kotlin.test.Test

class ProfileRowTest {

    @Test
    fun roundTrips() {
        val profile = Profile(
            userId = "u1",
            name = "Alex",
            username = "alex.sunrise",
            color = AvatarColor.PEACH,
            privacy = Privacy(findableBy = FindableBy.NO_ONE, askBeforeCards = false, shareSunrises = false),
        )
        assertThat(profile.toRow().toProfile()).isEqualTo(profile)
    }

    @Test
    fun rowUsesTheDatabaseValues() {
        val row = Profile("u1", "Alex", "alex", AvatarColor.SKY, Privacy()).toRow()
        assertThat(row.avatarColor).isEqualTo("SKY")
        assertThat(row.findableBy).isEqualTo("FRIENDS_OF_FRIENDS")
    }

    @Test
    fun unknownColorFallsBackToSun() {
        val row = ProfileRow("u1", "Alex", "alex", avatarColor = "TEAL", findableBy = "EVERYONE_ON_MARS", askBeforeCards = true, shareSunrises = true)
        val profile = row.toProfile()
        assertThat(profile.color).isEqualTo(AvatarColor.SUN)
        assertThat(profile.privacy.findableBy).isEqualTo(FindableBy.FRIENDS_OF_FRIENDS)
    }
}

class AccountErrorsTest {

    @Test
    fun mapsOtpExpired() {
        // Supabase sends this (with 403) for an expired code and for a wrong one.
        assertThat(accountErrorFor("otp_expired", 403, noInternet = false)).isEqualTo(AccountError.CODE_EXPIRED)
    }

    @Test
    fun mapsWrongCode() {
        assertThat(accountErrorFor("invalid_credentials", 400, noInternet = false)).isEqualTo(AccountError.WRONG_CODE)
        assertThat(accountErrorFor(null, 403, noInternet = false)).isEqualTo(AccountError.WRONG_CODE)
    }

    @Test
    fun mapsRateLimit() {
        assertThat(accountErrorFor("over_email_send_rate_limit", 429, noInternet = false)).isEqualTo(AccountError.TOO_MANY_TRIES)
        assertThat(accountErrorFor("over_request_rate_limit", 429, noInternet = false)).isEqualTo(AccountError.TOO_MANY_TRIES)
        assertThat(accountErrorFor(null, 429, noInternet = false)).isEqualTo(AccountError.TOO_MANY_TRIES)
    }

    @Test
    fun mapsInvalidEmail() {
        assertThat(accountErrorFor("email_address_invalid", 400, noInternet = false)).isEqualTo(AccountError.INVALID_EMAIL)
        assertThat(accountErrorFor("validation_failed", 400, noInternet = false)).isEqualTo(AccountError.INVALID_EMAIL)
    }

    @Test
    fun mapsUniqueViolationToUsernameTaken() {
        assertThat(databaseErrorFor("23505", 409)).isEqualTo(AccountError.USERNAME_TAKEN)
    }

    @Test
    fun aDatabaseRefusalIsNotAWrongCode() {
        // 403: a missing grant or a Row Level Security rule. 409 with another code: e.g. the user no longer exists.
        assertThat(databaseErrorFor(null, 403)).isEqualTo(AccountError.UNKNOWN)
        assertThat(databaseErrorFor("23503", 409)).isEqualTo(AccountError.UNKNOWN)
        assertThat(databaseErrorFor(null, 401)).isEqualTo(AccountError.NOT_SIGNED_IN)
        assertThat(databaseErrorFor(null, 429)).isEqualTo(AccountError.TOO_MANY_TRIES)
    }

    @Test
    fun anEmailTheSenderMayNotWriteToHasItsOwnError() {
        // Supabase's built-in sender only writes to the project's own team.
        assertThat(accountErrorFor("email_address_not_authorized", 400, noInternet = false)).isEqualTo(AccountError.EMAIL_NOT_ALLOWED)
    }

    @Test
    fun mapsNotSignedIn() {
        assertThat(accountErrorFor(null, 401, noInternet = false)).isEqualTo(AccountError.NOT_SIGNED_IN)
    }

    @Test
    fun noInternetWins() {
        assertThat(accountErrorFor("otp_expired", 403, noInternet = true)).isEqualTo(AccountError.NO_INTERNET)
        assertThat(accountErrorFor(null, null, noInternet = true)).isEqualTo(AccountError.NO_INTERNET)
    }

    @Test
    fun anythingElseIsUnknown() {
        assertThat(accountErrorFor("something_new", 500, noInternet = false)).isEqualTo(AccountError.UNKNOWN)
        assertThat(accountErrorFor(null, null, noInternet = false)).isEqualTo(AccountError.UNKNOWN)
    }
}

class SignInLinkTest {

    @Test
    fun knowsItsOwnLinks() {
        assertThat(SignInLink.matches("sunup://login#access_token=a")).isTrue()
        assertThat(SignInLink.matches("sunup://login")).isTrue()
        assertThat(SignInLink.matches("https://example.com/login")).isFalse()
        assertThat(SignInLink.matches("sunup://other")).isFalse()
    }

    @Test
    fun readsTheReasonFromAnExpiredLink() {
        val link = "sunup://login#error=access_denied&error_code=otp_expired&error_description=Email+link+is+invalid+or+has+expired"
        assertThat(linkError(link)).isEqualTo(AccountError.CODE_EXPIRED)
    }

    @Test
    fun anotherReasonIsUnknown() {
        assertThat(linkError("sunup://login?error=server_error&error_description=x")).isEqualTo(AccountError.UNKNOWN)
    }

    @Test
    fun aGoodLinkHasNoError() {
        assertThat(linkError("sunup://login#access_token=a.b.c&expires_in=3600&refresh_token=r&token_type=bearer&type=magiclink")).isNull()
        assertThat(linkError("sunup://login")).isNull()
    }

    @Test
    fun readsWhatComesAfterTheQuestionMarkAndAfterTheHash() {
        assertThat(linkParameters("sunup://login?code=abc#type=signup")).isEqualTo(mapOf("code" to "abc", "type" to "signup"))
    }
}

class AccountStateTest {

    private val row = ProfileRow("u1", "Alex", "alex", "SUN", "ANYONE", askBeforeCards = true, shareSunrises = true)

    @Test
    fun noUserIsSignedOut() {
        assertThat(accountState(userId = null, email = null, row = null)).isEqualTo(AccountState.SignedOut)
        assertThat(accountState(userId = null, email = "a@b.co", row = row)).isEqualTo(AccountState.SignedOut)
    }

    @Test
    fun userWithoutProfileNeedsProfile() {
        assertThat(accountState("u1", "a@b.co", null)).isEqualTo(AccountState.NeedsProfile(userId = "u1", email = "a@b.co"))
    }

    @Test
    fun userWithProfileIsSignedIn() {
        assertThat(accountState("u1", "a@b.co", row)).isEqualTo(AccountState.SignedIn(profile = row.toProfile(), email = "a@b.co"))
    }

    @Test
    fun missingEmailBecomesEmpty() {
        assertThat(accountState("u1", null, null)).isEqualTo(AccountState.NeedsProfile(userId = "u1", email = ""))
    }
}
