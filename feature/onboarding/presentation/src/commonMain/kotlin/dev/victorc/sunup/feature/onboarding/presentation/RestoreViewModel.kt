package dev.victorc.sunup.feature.onboarding.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.victorc.sunup.core.alarm.AlarmError
import dev.victorc.sunup.core.data.GeoDeckSeeder
import dev.victorc.sunup.core.domain.Result
import dev.victorc.sunup.core.domain.account.AccountRepository
import dev.victorc.sunup.core.domain.account.AccountState
import dev.victorc.sunup.core.domain.backup.BackupError
import dev.victorc.sunup.core.domain.backup.BackupSummary
import dev.victorc.sunup.core.domain.backup.RestoreRepository
import dev.victorc.sunup.core.domain.learning.GeoRegion
import dev.victorc.sunup.core.domain.settings.AppSettingsRepository
import dev.victorc.sunup.core.domain.wakeup.WakeAlarm
import dev.victorc.sunup.core.geo.GeoAtlasSource
import kotlin.time.Instant
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DayOfWeek

/** Restore's screens, in order (mockups L2 and L3). */
enum class RestorePhase {
    /** Downloading the backup; with a [RestoreState.problem], it couldn't. */
    FINDING,

    /** "Found your backup", with what it holds. */
    FOUND,

    /** "No backup yet" for this email. */
    NONE,
    RESTORING,

    /** The first run's permission checklist: the alarms are set after it. */
    PERMISSIONS,
    SETTING_ALARMS,

    /** "Welcome back!" */
    DONE,
}

/**
 * One restored alarm on "Welcome back!". [on]: set and switched on. [refused]: it was on, but
 * this phone didn't allow it yet (switched off, to switch on later).
 */
data class RestoredAlarmUi(val time: String, val days: String, val on: Boolean, val refused: Boolean = false)

data class RestoreState(
    val phase: RestorePhase = RestorePhase.FINDING,
    val summary: BackupSummary? = null,
    /** The email signed in with, for "No backup for …". */
    val email: String = "",
    val problem: String? = null,
    /** The "Start fresh?" panel is open. */
    val confirmingFresh: Boolean = false,
    val busy: Boolean = false,
    val alarms: List<RestoredAlarmUi> = emptyList(),
)

sealed interface RestoreAction {
    data object OnRestore : RestoreAction
    data object OnTryAgain : RestoreAction
    data object OnStartFresh : RestoreAction
    data object OnConfirmStartFresh : RestoreAction
    data object OnCancelStartFresh : RestoreAction
    data object OnTryAnotherEmail : RestoreAction
    data object OnPermissionsDone : RestoreAction
    data object OnFinish : RestoreAction

    /** The phone's own Back. */
    data object OnBack : RestoreAction
}

sealed interface RestoreEvent {
    /** Restored and the alarms set: on to Home. */
    data object Finished : RestoreEvent

    /** On with the first run's own questions, as a new user. */
    data object StartFresh : RestoreEvent

    /** Signed out: back to sign-in, for another email. */
    data object SignInAgain : RestoreEvent

    /** Back before restoring: signed out, back to the welcome screen. */
    data object Left : RestoreEvent
}

/**
 * "I already have an account" after sign-in: find the backup, restore it, ask for the phone's
 * permissions, then set the alarms again (through the alarm engine, like any alarm).
 *
 * @param saveAlarm AlarmService.save: engine first, then the app's copy
 * @param rebuildMap rebuilds a map deck from the map file, by its pack id
 */
class RestoreViewModel(
    private val restore: RestoreRepository,
    private val account: AccountRepository,
    private val settings: AppSettingsRepository,
    private val saveAlarm: suspend (WakeAlarm) -> Result<Instant?, AlarmError>,
    private val rebuildMap: suspend (packId: String) -> Unit,
) : ViewModel() {

    private val _state = MutableStateFlow(RestoreState())
    val state: StateFlow<RestoreState> = _state.asStateFlow()

    private val _events = Channel<RestoreEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    /** The alarms that came back, to set once the phone allows it. */
    private var alarms: List<WakeAlarm> = emptyList()

    init {
        find()
    }

    fun onAction(action: RestoreAction) {
        when (action) {
            RestoreAction.OnRestore -> restoreNow()
            RestoreAction.OnTryAgain -> if (_state.value.summary == null) find() else restoreNow()
            RestoreAction.OnStartFresh -> startFresh()
            RestoreAction.OnConfirmStartFresh -> forget()
            // Not while the backup is being deleted.
            RestoreAction.OnCancelStartFresh -> if (!_state.value.busy) _state.update { it.copy(confirmingFresh = false) }
            RestoreAction.OnTryAnotherEmail -> viewModelScope.launch {
                account.signOut()
                _events.send(RestoreEvent.SignInAgain)
            }
            RestoreAction.OnPermissionsDone -> setAlarms()
            RestoreAction.OnFinish -> viewModelScope.launch { _events.send(RestoreEvent.Finished) }
            RestoreAction.OnBack -> back()
        }
    }

    /**
     * The phone's Back. Before restoring: leave, signed out, so "Get started" on the welcome
     * screen can't back this phone up into the account's backup. While restoring or setting
     * the alarms: nothing (the alarms would be lost). On "Welcome back!": done.
     */
    private fun back() {
        when (_state.value.phase) {
            RestorePhase.FINDING, RestorePhase.FOUND, RestorePhase.NONE -> if (!_state.value.busy) {
                viewModelScope.launch {
                    account.signOut()
                    _events.send(RestoreEvent.Left)
                }
            }
            RestorePhase.RESTORING, RestorePhase.PERMISSIONS, RestorePhase.SETTING_ALARMS -> Unit
            RestorePhase.DONE -> viewModelScope.launch { _events.send(RestoreEvent.Finished) }
        }
    }

    private fun find() {
        if (_state.value.busy) return
        _state.update { it.copy(phase = RestorePhase.FINDING, problem = null, busy = true) }
        viewModelScope.launch {
            when (val found = restore.find()) {
                is Result.Success -> _state.update {
                    it.copy(
                        phase = if (found.data == null) RestorePhase.NONE else RestorePhase.FOUND,
                        summary = found.data,
                        email = email(),
                        busy = false,
                    )
                }
                is Result.Error -> _state.update { it.copy(problem = found.error.restoreMessage(), busy = false) }
            }
        }
    }

    private fun restoreNow() {
        if (_state.value.busy) return
        _state.update { it.copy(phase = RestorePhase.RESTORING, problem = null, busy = true) }
        viewModelScope.launch {
            when (val restored = restore.restore(rebuildMap)) {
                is Result.Success -> {
                    alarms = restored.data.sortedBy { it.time }
                    _state.update { it.copy(phase = RestorePhase.PERMISSIONS, busy = false) }
                }
                // Nothing was written: the same screen, with why and Try again.
                is Result.Error -> _state.update {
                    it.copy(phase = RestorePhase.FOUND, problem = restored.error.restoreMessage(), busy = false)
                }
            }
        }
    }

    /**
     * Each alarm goes through the alarm engine. One that can't be set (a permission refused) is
     * kept switched off, so it's in the alarm list to switch on later.
     */
    private fun setAlarms() {
        if (_state.value.busy) return
        _state.update { it.copy(phase = RestorePhase.SETTING_ALARMS, busy = true) }
        viewModelScope.launch {
            val shown = alarms.map { alarm ->
                val on = if (alarm.enabled) {
                    val result = saveAlarm(alarm)
                    // NOT_SAVED: the engine has it and it rings; only the app's copy failed.
                    val set = result is Result.Success || (result as? Result.Error)?.error == AlarmError.NOT_SAVED
                    if (!set) saveAlarm(alarm.copy(enabled = false))
                    set
                } else {
                    saveAlarm(alarm)
                    false
                }
                RestoredAlarmUi(
                    time = timeText(alarm),
                    days = restoredDaysText(alarm.repeatDays),
                    on = on,
                    refused = alarm.enabled && !on,
                )
            }
            // The first run is over: next time the app opens on Home.
            settings.setOnboardingDone()
            _state.update { it.copy(phase = RestorePhase.DONE, alarms = shown, busy = false) }
        }
    }

    private fun startFresh() {
        val current = _state.value
        when {
            // A backup: it's deleted first, after asking.
            current.summary != null -> _state.update { it.copy(confirmingFresh = true) }
            // No backup in this account: nothing to lose, and this phone's backup goes into it.
            current.phase == RestorePhase.NONE -> viewModelScope.launch { _events.send(RestoreEvent.StartFresh) }
            // The backup couldn't be reached: whether there is one isn't known. Sign out, so this
            // phone doesn't back up into it; the account can be signed into later, from You.
            else -> viewModelScope.launch {
                account.signOut()
                _events.send(RestoreEvent.StartFresh)
            }
        }
    }

    private fun forget() {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, problem = null) }
        viewModelScope.launch {
            when (val forgotten = restore.forget()) {
                is Result.Success -> {
                    _state.update { it.copy(confirmingFresh = false, busy = false) }
                    _events.send(RestoreEvent.StartFresh)
                }
                is Result.Error -> _state.update {
                    it.copy(confirmingFresh = false, busy = false, problem = forgotten.error.restoreMessage())
                }
            }
        }
    }

    private fun email(): String = when (val signedIn = account.state.value) {
        is AccountState.SignedIn -> signedIn.email
        is AccountState.NeedsProfile -> signedIn.email
        else -> ""
    }
}

/** Rebuilds a map deck from the map file: the backup has the deck and its progress, not the countries. */
internal class MapRebuilder(private val atlasSource: GeoAtlasSource, private val seeder: GeoDeckSeeder) {
    suspend fun rebuild(packId: String) {
        val region = GeoRegion.fromPackId(packId) ?: return
        when (val atlas = atlasSource.load()) {
            is Result.Success -> seeder.seed(region, atlas.data.countries(region))
            is Result.Error -> Unit
        }
    }
}

// TODO(M4): move user-facing text to string resources once localization is set up.
internal fun BackupError.restoreMessage(): String = when (this) {
    BackupError.NO_INTERNET -> "No internet. Connect, then try again."
    BackupError.NOT_SIGNED_IN -> "You're signed out. Go back and sign in again."
    BackupError.UNKNOWN -> "Something went wrong. Try again."
}

private fun timeText(alarm: WakeAlarm): String =
    "${alarm.time.hour.toString().padStart(2, '0')}:${alarm.time.minute.toString().padStart(2, '0')}"

internal fun restoredDaysText(days: Set<DayOfWeek>): String = if (days.isEmpty()) "Once" else daysText(days)
