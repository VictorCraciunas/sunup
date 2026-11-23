package dev.victorc.sunup.feature.onboarding.presentation

import dev.victorc.sunup.core.alarm.AlarmService
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/**
 * Needs AlarmService and AlarmScheduler (alarmModule), the settings, GeoDeckSeeder and Clock
 * (dataModule, settingsStoreModule) and GeoAtlasSource (wakeUpModule); restore also needs
 * RestoreRepository and AccountRepository (syncModule).
 */
val onboardingModule = module {
    viewModel { OnboardingGateViewModel(settings = get()) }
    viewModel {
        OnboardingViewModel(
            alarms = get(),
            scheduler = get(),
            settings = get(),
            atlasSource = get(),
            geoSeeder = get(),
            clock = get(),
        )
    }
    viewModel {
        val alarms = get<AlarmService>()
        val maps = MapRebuilder(atlasSource = get(), seeder = get())
        RestoreViewModel(
            restore = get(),
            account = get(),
            settings = get(),
            saveAlarm = { alarm -> alarms.save(alarm) },
            rebuildMap = { packId -> maps.rebuild(packId) },
        )
    }
}
