package dev.victorc.sunup.feature.account.presentation

import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.account.AccountError
import dev.victorc.sunup.core.domain.account.AccountState
import dev.victorc.sunup.core.domain.account.AvatarColor
import dev.victorc.sunup.core.domain.account.Profile
import dev.victorc.sunup.core.domain.account.UsernameProblem
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileSetupViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val account = FakeAccountRepository(AccountState.NeedsProfile(userId = "u1", email = "alex.sun@example.com"))

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun startsWithANameFromTheEmail() {
        val state = ProfileSetupViewModel(account).state.value
        assertThat(state.name).isEqualTo("Alex")
        assertThat(state.username).isEqualTo("")
        assertThat(state.isEdit).isFalse()
        assertThat(state.canSave).isFalse()
    }

    @Test
    fun editStartsFromTheProfile() {
        account.state.value = AccountState.SignedIn(Profile("u1", "Alex", "alex.sunrise", AvatarColor.PEACH), "a@b.co")
        val state = ProfileSetupViewModel(account).state.value
        assertThat(state.isEdit).isTrue()
        assertThat(state.username).isEqualTo("alex.sunrise")
        assertThat(state.color).isEqualTo(AvatarColor.PEACH)
        assertThat(state.canSave).isTrue()
    }

    @Test
    fun fillsTheFormWhenTheAccountLoadsLate() = runTest(dispatcher) {
        // Android brought the screen back before the account was read from the phone.
        val late = FakeAccountRepository(AccountState.SignedOut)
        val viewModel = ProfileSetupViewModel(late)
        runCurrent()
        assertThat(viewModel.state.value.name).isEqualTo("")

        late.state.value = AccountState.SignedIn(Profile("u1", "Alex", "alex.sunrise", AvatarColor.PEACH), "a@b.co")
        runCurrent()
        assertThat(viewModel.state.value.isEdit).isTrue()
        assertThat(viewModel.state.value.username).isEqualTo("alex.sunrise")
        assertThat(viewModel.state.value.canSave).isTrue()
    }

    @Test
    fun aLateAccountKeepsWhatWasTyped() = runTest(dispatcher) {
        val late = FakeAccountRepository(AccountState.SignedOut)
        val viewModel = ProfileSetupViewModel(late)
        viewModel.onAction(ProfileSetupAction.OnName("Sam"))
        late.state.value = AccountState.SignedIn(Profile("u1", "Alex", "alex.sunrise", AvatarColor.PEACH), "a@b.co")
        runCurrent()
        assertThat(viewModel.state.value.name).isEqualTo("Sam")
        // Still an edit: saving goes back to You instead of opening a second one.
        assertThat(viewModel.state.value.isEdit).isTrue()
    }

    @Test
    fun typingCleansUsername() {
        val viewModel = ProfileSetupViewModel(account)
        viewModel.onAction(ProfileSetupAction.OnUsername("@Alex.Sun"))
        assertThat(viewModel.state.value.username).isEqualTo("alex.sun")
    }

    @Test
    fun checksAfterAPause() = runTest(dispatcher) {
        val viewModel = ProfileSetupViewModel(account)
        viewModel.onAction(ProfileSetupAction.OnUsername("ale"))
        advanceTimeBy(200)
        viewModel.onAction(ProfileSetupAction.OnUsername("alex"))
        advanceTimeBy(399)
        runCurrent()
        assertThat(account.usernameChecks).isEmpty()
        assertThat(viewModel.state.value.usernameStatus).isEqualTo(UsernameStatus.Checking)

        advanceTimeBy(2)
        runCurrent()
        assertThat(account.usernameChecks).containsExactly("alex")
        assertThat(viewModel.state.value.usernameStatus).isEqualTo(UsernameStatus.Free)
    }

    @Test
    fun invalidSkipsTheNetwork() = runTest(dispatcher) {
        val viewModel = ProfileSetupViewModel(account)
        viewModel.onAction(ProfileSetupAction.OnUsername("al"))
        advanceTimeBy(1_000)
        runCurrent()
        assertThat(account.usernameChecks).isEmpty()
        assertThat(viewModel.state.value.usernameStatus).isEqualTo(UsernameStatus.Invalid(UsernameProblem.TOO_SHORT))

        viewModel.onAction(ProfileSetupAction.OnUsername("alex!"))
        assertThat(viewModel.state.value.usernameStatus).isEqualTo(UsernameStatus.Invalid(UsernameProblem.BAD_CHARACTERS))
    }

    @Test
    fun doneDisabledUntilFree() = runTest(dispatcher) {
        val viewModel = ProfileSetupViewModel(account)
        viewModel.onAction(ProfileSetupAction.OnUsername("alex"))
        assertThat(viewModel.state.value.canSave).isFalse()
        advanceTimeBy(401)
        runCurrent()
        assertThat(viewModel.state.value.canSave).isTrue()

        viewModel.onAction(ProfileSetupAction.OnName("  "))
        assertThat(viewModel.state.value.canSave).isFalse()
    }

    @Test
    fun takenShowsTaken() = runTest(dispatcher) {
        account.usernameFreeResult = Result.Success(false)
        val viewModel = ProfileSetupViewModel(account)
        viewModel.onAction(ProfileSetupAction.OnUsername("alex"))
        advanceTimeBy(401)
        runCurrent()
        assertThat(viewModel.state.value.usernameStatus).isEqualTo(UsernameStatus.Taken)
        assertThat(viewModel.state.value.canSave).isFalse()
    }

    @Test
    fun offlineCheckShowsOffline() = runTest(dispatcher) {
        account.usernameFreeResult = Result.Error(AccountError.NO_INTERNET)
        val viewModel = ProfileSetupViewModel(account)
        viewModel.onAction(ProfileSetupAction.OnUsername("alex"))
        advanceTimeBy(401)
        runCurrent()
        assertThat(viewModel.state.value.usernameStatus).isEqualTo(UsernameStatus.Offline)
        assertThat(viewModel.state.value.canSave).isFalse()
    }

    @Test
    fun aFailedCheckIsNotBlamedOnTheInternet() = runTest(dispatcher) {
        account.usernameFreeResult = Result.Error(AccountError.UNKNOWN)
        val viewModel = ProfileSetupViewModel(account)
        viewModel.onAction(ProfileSetupAction.OnUsername("alex"))
        advanceTimeBy(401)
        runCurrent()
        assertThat(viewModel.state.value.usernameStatus).isEqualTo(UsernameStatus.CheckFailed)
        assertThat(viewModel.state.value.canSave).isFalse()
    }

    @Test
    fun aProfileFoundLaterReplacesTheFirstTimeForm() = runTest(dispatcher) {
        // The phone started without internet, so the profile was not known yet.
        val viewModel = ProfileSetupViewModel(account)
        runCurrent()
        assertThat(viewModel.state.value.isEdit).isFalse()

        account.state.value = AccountState.SignedIn(Profile("u1", "Alex", "alex.sunrise", AvatarColor.PEACH), "a@b.co")
        runCurrent()
        assertThat(viewModel.state.value.isEdit).isTrue()
        assertThat(viewModel.state.value.username).isEqualTo("alex.sunrise")
        assertThat(viewModel.state.value.color).isEqualTo(AvatarColor.PEACH)
    }

    @Test
    fun savingSendsCleanValuesAndFinishes() = runTest(dispatcher) {
        val viewModel = ProfileSetupViewModel(account)
        viewModel.onAction(ProfileSetupAction.OnName(" Alex "))
        viewModel.onAction(ProfileSetupAction.OnUsername("@Alex.Sunrise"))
        viewModel.onAction(ProfileSetupAction.OnColor(AvatarColor.LEAF))
        advanceTimeBy(401)
        runCurrent()

        viewModel.events.test {
            viewModel.onAction(ProfileSetupAction.OnSave)
            runCurrent()
            assertThat(awaitItem()).isEqualTo(ProfileSetupEvent.Done(wasEdit = false))
        }
        assertThat(account.savedProfiles).containsExactly(Triple("Alex", "alex.sunrise", AvatarColor.LEAF))
        // The screen is closing: it does not turn into "Edit profile" on the way out.
        runCurrent()
        assertThat(viewModel.state.value.isEdit).isFalse()
    }

    @Test
    fun takenOnSaveShowsProblem() = runTest(dispatcher) {
        account.saveProfileResult = Result.Error(AccountError.USERNAME_TAKEN)
        val viewModel = ProfileSetupViewModel(account)
        viewModel.onAction(ProfileSetupAction.OnUsername("alex"))
        advanceTimeBy(401)
        runCurrent()

        viewModel.events.test {
            viewModel.onAction(ProfileSetupAction.OnSave)
            runCurrent()
            expectNoEvents()
        }
        assertThat(viewModel.state.value.usernameStatus).isEqualTo(UsernameStatus.Taken)
        assertThat(viewModel.state.value.saving).isFalse()
    }

    @Test
    fun nameFromEmailTakesTheLettersBeforeTheAt() {
        assertThat(nameFromEmail("alex.sun@example.com")).isEqualTo("Alex")
        assertThat(nameFromEmail("MIA@example.com")).isEqualTo("Mia")
        assertThat(nameFromEmail("123@example.com")).isEqualTo("")
        assertThat(nameFromEmail("")).isEqualTo("")
    }
}
