package dev.victorc.sunup.feature.account.presentation

import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** Needs AccountRepository and BackupRepository (syncModule), and WakeSessionRepository and Clock (dataModule). */
val accountModule = module {
    viewModel { SignInViewModel(account = get()) }
    viewModel { ProfileSetupViewModel(account = get()) }
    viewModel { YouViewModel(account = get(), sessions = get(), backup = get(), clock = get()) }
    viewModel { PrivacyViewModel(account = get()) }
    viewModel { BackupGateViewModel(backup = get(), account = get()) }
}
