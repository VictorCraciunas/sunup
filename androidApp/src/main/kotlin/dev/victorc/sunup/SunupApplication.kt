package dev.victorc.sunup

import android.app.Application
import android.os.UserManager
import dev.victorc.sunup.core.alarm.RingingState
import dev.victorc.sunup.core.alarm.alarmModule
import dev.victorc.sunup.core.data.dataModule
import dev.victorc.sunup.core.data.morningInfoModule
import dev.victorc.sunup.core.data.settingsStoreModule
import dev.victorc.sunup.core.database.databaseModule
import dev.victorc.sunup.core.domain.backup.BackupPause
import dev.victorc.sunup.core.domain.friends.DeviceUnlocked
import dev.victorc.sunup.core.sync.syncModule
import dev.victorc.sunup.feature.account.presentation.accountModule
import dev.victorc.sunup.feature.alarms.presentation.alarmsModule
import dev.victorc.sunup.feature.decks.presentation.decksModule
import dev.victorc.sunup.feature.onboarding.presentation.onboardingModule
import dev.victorc.sunup.feature.friends.presentation.friendsModule
import dev.victorc.sunup.feature.progress.presentation.progressModule
import dev.victorc.sunup.feature.wakeup.presentation.wakeUpModule
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.dsl.module

/**
 * No backup starts while an alarm rings. (The ringing screen covers the app, which to the
 * app looks like being left, and being left is when a backup is asked for.)
 */
private val backupPauseModule = module {
    single<BackupPause> { BackupPause { RingingState.current.value != null } }
    // The morning can run before the first unlock after a reboot, when the account's storage
    // can't be read: friends' wake-up notes wait for the unlock.
    single<DeviceUnlocked> {
        val users = androidContext().getSystemService(UserManager::class.java)
        DeviceUnlocked { users.isUserUnlocked }
    }
}

/**
 * Also starts after a reboot before the phone is unlocked (for the alarm receivers), so
 * nothing here may touch credential-encrypted storage. Koin singletons are lazy, so the
 * database is only opened once something asks for it.
 */
class SunupApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@SunupApplication)
            modules(
                alarmModule,
                databaseModule,
                settingsStoreModule,
                morningInfoModule,
                dataModule,
                syncModule,
                backupPauseModule,
                accountModule,
                alarmsModule,
                decksModule,
                friendsModule,
                onboardingModule,
                progressModule,
                wakeUpModule,
            )
        }
    }
}
