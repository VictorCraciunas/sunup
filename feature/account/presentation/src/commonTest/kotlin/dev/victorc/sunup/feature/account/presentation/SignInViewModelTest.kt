package dev.victorc.sunup.feature.account.presentation

import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.account.AccountError
import dev.victorc.sunup.core.domain.account.AccountState
import dev.victorc.sunup.core.domain.account.AvatarColor
import dev.victorc.sunup.core.domain.account.Profile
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
class SignInViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val account = FakeAccountRepository()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModelAtEmail(email: String = "you@example.com") = SignInViewModel(account).apply {
        onAction(SignInAction.OnContinueWithEmail)
        onAction(SignInAction.OnEmail(email))
    }

    @Test
    fun sendCodeMovesToCodeStep() = runTest(dispatcher) {
        val viewModel = viewModelAtEmail(" you@example.com ")
        viewModel.onAction(SignInAction.OnSendCode)
        runCurrent()

        assertThat(account.sentTo).containsExactly("you@example.com")
        assertThat(viewModel.state.value.step).isEqualTo(SignInStep.CODE)
        assertThat(viewModel.state.value.busy).isFalse()
    }

    @Test
    fun invalidEmailDoesNotCallRepository() = runTest(dispatcher) {
        val viewModel = viewModelAtEmail("you@example")
        viewModel.onAction(SignInAction.OnSendCode)
        runCurrent()

        assertThat(account.sentTo).isEmpty()
        assertThat(viewModel.state.value.step).isEqualTo(SignInStep.EMAIL)
        assertThat(viewModel.state.value.message).isEqualTo(AccountError.INVALID_EMAIL.message())
    }

    @Test
    fun noInternetShowsMessageAndStaysOnScreen() = runTest(dispatcher) {
        account.sendCodeResult = Result.Error(AccountError.NO_INTERNET)
        val viewModel = viewModelAtEmail()
        viewModel.onAction(SignInAction.OnSendCode)
        runCurrent()

        assertThat(viewModel.state.value.step).isEqualTo(SignInStep.EMAIL)
        assertThat(viewModel.state.value.busy).isFalse()
        assertThat(viewModel.state.value.message).isEqualTo(AccountError.NO_INTERNET.message())
    }

    @Test
    fun sixDigitsVerifiesAutomatically() = runTest(dispatcher) {
        val viewModel = viewModelAtEmail()
        viewModel.onAction(SignInAction.OnSendCode)
        runCurrent()

        viewModel.onAction(SignInAction.OnCode("12345"))
        runCurrent()
        assertThat(account.verified).isEmpty()

        viewModel.onAction(SignInAction.OnCode("123456"))
        runCurrent()
        assertThat(account.verified).containsExactly("you@example.com" to "123456")
    }

    @Test
    fun codeKeepsOnlySixDigits() = runTest(dispatcher) {
        account.verifyCodeResult = Result.Error(AccountError.CODE_EXPIRED)
        val viewModel = viewModelAtEmail()
        viewModel.onAction(SignInAction.OnSendCode)
        runCurrent()

        viewModel.onAction(SignInAction.OnCode("12 34-5"))
        assertThat(viewModel.state.value.code).isEqualTo("12345")
        viewModel.onAction(SignInAction.OnCode("1234567890"))
        runCurrent()
        assertThat(account.verified).containsExactly("you@example.com" to "123456")
    }

    @Test
    fun wrongCodeKeepsEmailAndClearsCode() = runTest(dispatcher) {
        account.verifyCodeResult = Result.Error(AccountError.CODE_EXPIRED)
        val viewModel = viewModelAtEmail()
        viewModel.onAction(SignInAction.OnSendCode)
        runCurrent()
        viewModel.onAction(SignInAction.OnCode("123456"))
        runCurrent()

        val state = viewModel.state.value
        assertThat(state.step).isEqualTo(SignInStep.CODE)
        assertThat(state.email).isEqualTo("you@example.com")
        assertThat(state.code).isEqualTo("")
        assertThat(state.busy).isFalse()
        assertThat(state.message).isEqualTo(AccountError.CODE_EXPIRED.message())
    }

    @Test
    fun verifiedWithoutProfileEmitsSignedInNeedsProfile() = runTest(dispatcher) {
        val viewModel = viewModelAtEmail()
        viewModel.events.test {
            viewModel.onAction(SignInAction.OnSendCode)
            runCurrent()
            viewModel.onAction(SignInAction.OnCode("123456"))
            runCurrent()
            assertThat(awaitItem()).isEqualTo(SignInEvent.SignedIn(needsProfile = true))
        }
    }

    @Test
    fun verifiedWithProfileEmitsSignedInWithoutSetup() = runTest(dispatcher) {
        account.stateAfterVerify = AccountState.SignedIn(Profile("u1", "Alex", "alex", AvatarColor.SUN), "you@example.com")
        val viewModel = viewModelAtEmail()
        viewModel.events.test {
            viewModel.onAction(SignInAction.OnSendCode)
            runCurrent()
            viewModel.onAction(SignInAction.OnCode("123456"))
            runCurrent()
            assertThat(awaitItem()).isEqualTo(SignInEvent.SignedIn(needsProfile = false))
        }
    }

    @Test
    fun resendWaits60Seconds() = runTest(dispatcher) {
        val viewModel = viewModelAtEmail()
        viewModel.onAction(SignInAction.OnSendCode)
        runCurrent()
        assertThat(viewModel.state.value.canResendInSeconds).isEqualTo(60)

        // Too early: nothing is sent.
        viewModel.onAction(SignInAction.OnResend)
        runCurrent()
        assertThat(account.sentTo.size).isEqualTo(1)

        advanceTimeBy(30_000)
        runCurrent()
        assertThat(viewModel.state.value.canResendInSeconds).isEqualTo(30)

        advanceTimeBy(30_000)
        runCurrent()
        assertThat(viewModel.state.value.canResendInSeconds).isEqualTo(0)

        viewModel.onAction(SignInAction.OnResend)
        runCurrent()
        assertThat(account.sentTo.size).isEqualTo(2)
        assertThat(viewModel.state.value.canResendInSeconds).isEqualTo(60)
    }

    @Test
    fun aNewCodeIsGoodNewsNotAProblem() = runTest(dispatcher) {
        val viewModel = viewModelAtEmail()
        viewModel.onAction(SignInAction.OnSendCode)
        runCurrent()
        // The first code says nothing extra.
        assertThat(viewModel.state.value.notice).isNull()

        advanceTimeBy(60_000)
        runCurrent()
        viewModel.onAction(SignInAction.OnResend)
        runCurrent()
        assertThat(viewModel.state.value.notice).isEqualTo(SENT_AGAIN)
        assertThat(viewModel.state.value.message).isNull()

        // Typing the code puts it away.
        viewModel.onAction(SignInAction.OnCode("1"))
        assertThat(viewModel.state.value.notice).isNull()
    }

    @Test
    fun sendingAgainWithinAMinuteGoesBackToTheCode() = runTest(dispatcher) {
        val viewModel = viewModelAtEmail()
        viewModel.onAction(SignInAction.OnSendCode)
        runCurrent()
        viewModel.onAction(SignInAction.OnBack)
        assertThat(viewModel.state.value.step).isEqualTo(SignInStep.EMAIL)

        // The code already sent still works; asking again this soon would be refused.
        viewModel.onAction(SignInAction.OnSendCode)
        runCurrent()
        assertThat(account.sentTo.size).isEqualTo(1)
        assertThat(viewModel.state.value.step).isEqualTo(SignInStep.CODE)
    }

    @Test
    fun anotherEmailWithinAMinuteIsSentItsOwnCode() = runTest(dispatcher) {
        val viewModel = viewModelAtEmail()
        viewModel.onAction(SignInAction.OnSendCode)
        runCurrent()
        viewModel.onAction(SignInAction.OnChangeEmail)
        viewModel.onAction(SignInAction.OnEmail("other@example.com"))
        viewModel.onAction(SignInAction.OnSendCode)
        runCurrent()
        assertThat(account.sentTo).containsExactly("you@example.com", "other@example.com")
    }

    @Test
    fun typingWhileCheckingIsIgnored() = runTest(dispatcher) {
        val viewModel = viewModelAtEmail()
        viewModel.onAction(SignInAction.OnSendCode)
        runCurrent()
        viewModel.onAction(SignInAction.OnCode("123456"))
        // Checking has started; the keyboard stays up, but more typing changes nothing.
        viewModel.onAction(SignInAction.OnCode("1"))
        assertThat(viewModel.state.value.code).isEqualTo("123456")
        runCurrent()
        assertThat(account.verified).containsExactly("you@example.com" to "123456")
    }

    @Test
    fun restoreOpensTheCodePageAgain() = runTest(dispatcher) {
        // Android closed the app while the person read the email.
        val viewModel = SignInViewModel(account)
        viewModel.onAction(SignInAction.OnRestore(SignInStep.CODE, "you@example.com"))
        assertThat(viewModel.state.value.step).isEqualTo(SignInStep.CODE)
        assertThat(viewModel.state.value.email).isEqualTo("you@example.com")
        assertThat(account.sentTo).isEmpty()

        viewModel.onAction(SignInAction.OnCode("123456"))
        runCurrent()
        assertThat(account.verified).containsExactly("you@example.com" to "123456")
    }

    @Test
    fun restoreNeverReplacesWhatIsOnScreen() {
        val viewModel = viewModelAtEmail("you@example.com")
        viewModel.onAction(SignInAction.OnRestore(SignInStep.CODE, "other@example.com"))
        assertThat(viewModel.state.value.step).isEqualTo(SignInStep.EMAIL)
        assertThat(viewModel.state.value.email).isEqualTo("you@example.com")
    }

    @Test
    fun restoreWithoutAnEmailStopsAtTheEmailPage() {
        val viewModel = SignInViewModel(account)
        viewModel.onAction(SignInAction.OnRestore(SignInStep.CODE, ""))
        assertThat(viewModel.state.value.step).isEqualTo(SignInStep.EMAIL)
    }

    @Test
    fun theLinkInTheEmailFinishesSignIn() = runTest(dispatcher) {
        val viewModel = viewModelAtEmail()
        viewModel.onAction(SignInAction.OnSendCode)
        runCurrent()
        viewModel.events.test {
            // The phone opened Sunup from the email's link, and the account signed in by itself.
            account.state.value = AccountState.NeedsProfile(userId = "u1", email = "you@example.com")
            runCurrent()
            assertThat(awaitItem()).isEqualTo(SignInEvent.SignedIn(needsProfile = true))
        }
    }

    @Test
    fun signedInIsSaidOnlyOnce() = runTest(dispatcher) {
        val viewModel = viewModelAtEmail()
        viewModel.events.test {
            viewModel.onAction(SignInAction.OnSendCode)
            runCurrent()
            viewModel.onAction(SignInAction.OnCode("123456"))
            runCurrent()
            assertThat(awaitItem()).isEqualTo(SignInEvent.SignedIn(needsProfile = true))

            account.state.value = AccountState.SignedIn(Profile("u1", "Alex", "alex", AvatarColor.SUN), "you@example.com")
            runCurrent()
            expectNoEvents()
        }
    }

    @Test
    fun anExpiredLinkSaysSo() = runTest(dispatcher) {
        val viewModel = viewModelAtEmail()
        viewModel.onAction(SignInAction.OnSendCode)
        runCurrent()

        account.linkProblem.value = AccountError.CODE_EXPIRED
        runCurrent()
        assertThat(viewModel.state.value.message).isEqualTo(AccountError.CODE_EXPIRED.linkMessage())
        assertThat(viewModel.state.value.step).isEqualTo(SignInStep.CODE)
        assertThat(viewModel.state.value.email).isEqualTo("you@example.com")
    }

    @Test
    fun backWalksTheStepsThenCloses() = runTest(dispatcher) {
        val viewModel = viewModelAtEmail()
        viewModel.onAction(SignInAction.OnSendCode)
        runCurrent()
        viewModel.events.test {
            viewModel.onAction(SignInAction.OnBack)
            assertThat(viewModel.state.value.step).isEqualTo(SignInStep.EMAIL)
            viewModel.onAction(SignInAction.OnBack)
            assertThat(viewModel.state.value.step).isEqualTo(SignInStep.JOIN)
            assertThat(viewModel.state.value.message).isNull()
            viewModel.onAction(SignInAction.OnBack)
            runCurrent()
            assertThat(awaitItem()).isEqualTo(SignInEvent.Close)
        }
    }
}
