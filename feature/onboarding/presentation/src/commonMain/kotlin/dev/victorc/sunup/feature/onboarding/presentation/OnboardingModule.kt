package dev.victorc.sunup.feature.onboarding.presentation

import dev.victorc.sunup.core.alarm.AlarmService
import dev.victorc.sunup.core.domain.backup.BackupRepository
import kotlinx.coroutines.flow.first
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/**
 * Needs AlarmService and AlarmScheduler (alarmModule), the settings, GeoDeckSeeder and Clock
 * (dataModule, settingsStoreModule) and GeoAtlasSource (wakeUpModule); restore also needs
 * RestoreRepository, AccountRepository and BackupRepository (syncModule).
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
    // Restore: RestoreMode.NEW_PHONE unless one is passed (BackupChoiceRoute passes REPLACE).
    viewModel { params ->
        val alarms = get<AlarmService>()
        val maps = MapRebuilder(atlasSource = get(), seeder = get())
        val backup = get<BackupRepository>()
        RestoreViewModel(
            restore = get(),
            account = get(),
            settings = get(),
            saveAlarm = { alarm -> alarms.save(alarm) },
            rebuildMap = { packId -> maps.rebuild(packId) },
            mode = params.getOrNull<RestoreMode>() ?: RestoreMode.NEW_PHONE,
            phoneAlarms = { alarms.observe().first() },
            deleteAlarm = { id -> alarms.delete(id) },
            requestBackup = { backup.request() },
        )
    }
}
