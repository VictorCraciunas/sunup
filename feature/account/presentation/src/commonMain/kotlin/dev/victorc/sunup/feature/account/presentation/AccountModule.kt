package dev.victorc.sunup.feature.account.presentation

import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** Needs AccountRepository (syncModule), and WakeSessionRepository and Clock (dataModule). */
val accountModule = module {
    viewModel { SignInViewModel(account = get()) }
    viewModel { ProfileSetupViewModel(account = get()) }
    viewModel { YouViewModel(account = get(), sessions = get(), clock = get()) }
    viewModel { PrivacyViewModel(account = get()) }
}
