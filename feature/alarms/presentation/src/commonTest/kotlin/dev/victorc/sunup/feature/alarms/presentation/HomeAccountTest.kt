package dev.victorc.sunup.feature.alarms.presentation

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import dev.victorc.sunup.core.domain.account.AccountState
import dev.victorc.sunup.core.domain.account.AvatarColor
import dev.victorc.sunup.core.domain.account.Profile
import kotlin.test.Test

class HomeAccountTest {

    @Test
    fun unavailableHidesTheButton() {
        assertThat(homeAccount(AccountState.Unavailable)).isNull()
    }

    @Test
    fun signedOutShowsPersonIcon() {
        assertThat(homeAccount(AccountState.SignedOut)).isEqualTo(HomeAccountUi(letter = null, color = null))
    }

    @Test
    fun unfinishedProfileShowsPersonIcon() {
        assertThat(homeAccount(AccountState.NeedsProfile(userId = "u1", email = "a@b.co")))
            .isEqualTo(HomeAccountUi(letter = null, color = null))
    }

    @Test
    fun signedInShowsInitialAndColor() {
        val state = AccountState.SignedIn(Profile("u1", " alex ", "alex", AvatarColor.PEACH), "a@b.co")
        assertThat(homeAccount(state)).isEqualTo(HomeAccountUi(letter = "A", color = AvatarColor.PEACH))
    }
}
