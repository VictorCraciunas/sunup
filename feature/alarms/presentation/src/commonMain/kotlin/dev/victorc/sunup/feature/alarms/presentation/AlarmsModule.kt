package dev.victorc.sunup.feature.alarms.presentation

import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** Needs AlarmService (alarmModule), the repositories (dataModule) and AccountRepository (syncModule). */
val alarmsModule = module {
    viewModel { HomeViewModel(service = get(), decks = get(), notes = get(), reviews = get(), sessions = get(), settings = get(), account = get(), duels = get()) }
    viewModel { AlarmListViewModel(service = get(), decks = get()) }
    viewModel { params -> AlarmEditorViewModel(alarmId = params.getOrNull(), service = get(), decks = get()) }
}
