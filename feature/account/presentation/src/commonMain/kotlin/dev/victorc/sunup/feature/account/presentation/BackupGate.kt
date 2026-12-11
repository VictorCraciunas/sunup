package dev.victorc.sunup.feature.account.presentation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.victorc.sunup.core.domain.account.AccountRepository
import dev.victorc.sunup.core.domain.account.AccountState
import dev.victorc.sunup.core.domain.backup.BackupRepository
import dev.victorc.sunup.core.domain.backup.BackupState
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import org.koin.compose.viewmodel.koinViewModel

internal class BackupGateViewModel(private val backup: BackupRepository, private val account: AccountRepository) : ViewModel() {
    fun request() = backup.request()

    /** The backup waits for "Which one do you want to keep?". */
    val choicePending: Boolean get() = backup.state.value == BackupState.ChoicePending

    /**
     * Right after the sign-in screens: waits for the first backup check of this account. True:
     * the account's backup is another phone's, so the choice is needed. False: it isn't (backed
     * up, or signed out meanwhile).
     */
    suspend fun choiceNeededAfterSignIn(): Boolean {
        val (accountState, backupState) = combine(account.state, backup.state) { a, b -> a to b }
            .first { (a, b) ->
                a is AccountState.SignedOut ||
                    a is AccountState.Unavailable ||
                    (b is BackupState.On && b.lastBackupAt != null) ||
                    // With the profile finished: the choice doesn't open over the profile screen.
                    (a is AccountState.SignedIn && b == BackupState.ChoicePending)
            }
        return accountState is AccountState.SignedIn && backupState == BackupState.ChoicePending
    }
}

/**
 * Asks for a backup when the app comes to the front and when it is left, so what changed in
 * between is sent. Placed once, at the root of the app. Signed out, nothing happens; while
 * an alarm rings, nothing happens either (the repository checks).
 */
@Composable
fun BackupWhenOpenedOrLeft() {
    val viewModel = koinViewModel<BackupGateViewModel>()
    LifecycleEventEffect(Lifecycle.Event.ON_START) { viewModel.request() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.request() }
}

/**
 * After the sign-in screens finish ([watching] true): once the first backup check finds that
 * the account's backup came from another phone, [onChoose] opens "Which one do you want to
 * keep?". [onWatched] either way, so it's asked once per sign-in. Placed at the root of the app.
 * Left without choosing, the choice stays reachable from the account button and You.
 */
@Composable
fun BackupChoiceAfterSignIn(watching: Boolean, onWatched: () -> Unit, onChoose: () -> Unit) {
    if (!watching) return
    val viewModel = koinViewModel<BackupGateViewModel>()
    val watched by rememberUpdatedState(onWatched)
    val choose by rememberUpdatedState(onChoose)
    LaunchedEffect(viewModel) {
        val needed = viewModel.choiceNeededAfterSignIn()
        watched()
        if (needed) choose()
    }
}

/** Whether the backup waits for the choice, read when called (for the account button). */
@Composable
fun rememberBackupChoicePending(): () -> Boolean {
    val viewModel = koinViewModel<BackupGateViewModel>()
    return remember(viewModel) { { viewModel.choicePending } }
}
