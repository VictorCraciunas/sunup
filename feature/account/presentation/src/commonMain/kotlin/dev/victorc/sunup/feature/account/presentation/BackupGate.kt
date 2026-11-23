package dev.victorc.sunup.feature.account.presentation

import androidx.compose.runtime.Composable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.victorc.sunup.core.domain.backup.BackupRepository
import org.koin.compose.viewmodel.koinViewModel

internal class BackupGateViewModel(private val backup: BackupRepository) : ViewModel() {
    fun request() = backup.request()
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
