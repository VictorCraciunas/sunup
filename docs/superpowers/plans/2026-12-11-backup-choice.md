# Backup choice after a later sign-in: Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** After signing in on a phone that is already set up, a backup run never mixes this phone into another phone's backup: the person picks **Use my backup** (the phone is replaced by it) or **Keep this phone's** (the backup is cleared and this phone becomes it).

**Architecture:** The phone remembers which account it backs up to (`BackupOwner`). `SupabaseBackupRepository.run` checks it before sending: for another account it asks the server whether a backup exists; none → this account becomes the owner and the run goes on; one → the run stops with a new `BackupState.ChoicePending`. The choice is the existing Restore flow in a second mode (`RestoreMode.REPLACE`), reached from `App.kt` and from You's Backup card. Restore and "Start fresh" set the owner, so onboarding needs no change.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform, Room KMP, DataStore, Koin, supabase-kt; tests with kotlin.test, AssertK, Turbine.

**Spec:** `docs/superpowers/specs/2026-12-11-backup-choice-design.md`

## Global Constraints

- Rule #1: nothing on the alarm path changes. The backup's alarms are set through `AlarmService.save` before this phone's old alarms are removed with `AlarmService.delete`; the test alarm (`TEST_ALARM_ID`) is never removed.
- "Use my backup" changes nothing on the phone until the whole backup is downloaded; the phone's data is replaced in one Room transaction, all or nothing.
- Errors are `Result<T, BackupError>`, never thrown to callers. MVI for the screen. `SunupTheme` tokens only, `safeDrawingPadding()`.
- Copy, exactly: title "Which one do you want to keep?"; sides "Your backup" and "This phone"; buttons "Use my backup", "Keep this phone's", "Sign out instead"; confirm panel "This deletes the backup from your old phone"; offline "No internet. Connect, then try again." with "Try again". You's card: title "Backup is paused", detail "Choose between your backup and this phone's.", button "Choose".
- The account itself (profile, username, friends, wake-up notes, duels) is never touched; the phone's `duels` table is left alone.
- Update `docs/HOW_IT_WORKS.md` (Account: Backup and Restore) and `docs/PROJECT_MAP.md` in Task 5.
- The user runs Gradle and the tests; no commits until the user says so (the plan's "Commit" steps are skipped: leave the work uncommitted on `backup-choice`).

## Review Focus

1. A brand-new account (no profile yet, nothing on the server): backup must start by itself after the profile, with no question. Test: `newAccountWithNoBackupBecomesOwnerAndSends` (Task 2).
2. Someone already signed in when this version installs (a mark exists, no owner yet): no question, backup goes on. Test: `markWithoutOwnerIsTakenAsThisPhone` (Task 2).
3. "Use my backup" where the phone has an alarm whose id is also in the backup: it must stay set, not be deleted after being set. Test: `replaceKeepsAnAlarmTheBackupAlsoHas` (Task 4).
4. No internet while checking whether the account has a backup: nothing sent, owner unchanged, You says "Waiting for internet". Test: `ownerCheckOfflineSendsNothing` (Task 2).
5. Signing out then in as the same person: no question, everything sent again. Test: `sameOwnerAfterSignOutRunsWithoutAsking` (Task 2).

---

### Task 1: Who the phone backs up to

**Files:**
- Modify: `core/domain/src/commonMain/kotlin/dev/victorc/sunup/core/domain/backup/BackupRepository.kt` (add `BackupOwner`)
- Modify: `core/domain/src/commonMain/kotlin/dev/victorc/sunup/core/domain/backup/Backup.kt` (add `BackupState.ChoicePending`)
- Create: `core/data/src/commonMain/kotlin/dev/victorc/sunup/core/data/DataStoreBackupOwner.kt`
- Modify: `core/data/src/commonMain/kotlin/dev/victorc/sunup/core/data/DataModule.kt`
- Modify: `feature/account/presentation/src/commonMain/kotlin/dev/victorc/sunup/feature/account/presentation/BackupText.kt`
- Test: `feature/account/presentation/src/commonTest/kotlin/dev/victorc/sunup/feature/account/presentation/BackupTextTest.kt`

**Interfaces:**
- Produces: `interface BackupOwner { suspend fun get(): String?; suspend fun set(userId: String) }` (never cleared by sign-out); `data object BackupState.ChoicePending : BackupState`; `DataStoreBackupOwner(store: DataStore<Preferences>)` with key `stringPreferencesKey("backup_account")`, reads null on an unreadable file, `safeLocal` on write (as `DataStoreBackupMarks`); Koin `single<BackupOwner>`.
- Produces: `BackupUi` for `ChoicePending` = `BackupUi("Backup is paused", "Choose between your backup and this phone's.", "Choose", BackupTone.WAITING)`.

- [ ] **Step 1: Failing test** in `BackupTextTest`: `choicePendingAsksToChoose` asserts `backupUi(BackupState.ChoicePending, now, zone)` equals the `BackupUi` above.
- [ ] **Step 2: Run** `./gradlew :feature:account:presentation:testAndroidHostTest` (user). Expected: compile failure, `ChoicePending` unresolved.
- [ ] **Step 3: Implement** the interfaces above; add the `ChoicePending` branch to `backupUi`. Any other exhaustive `when` on `BackupState` gets a branch (the compiler lists them).
- [ ] **Step 4: Run** the same command. Expected: PASS.

### Task 2: The backup waits for the choice

**Files:**
- Modify: `core/sync/src/commonMain/kotlin/dev/victorc/sunup/core/sync/backup/BackupServer.kt` (add `hasAnyRows`)
- Modify: `core/sync/src/commonMain/kotlin/dev/victorc/sunup/core/sync/backup/SupabaseBackupRepository.kt`
- Modify: `core/sync/src/commonMain/kotlin/dev/victorc/sunup/core/sync/SyncModule.kt` (pass `owner = get()`)
- Test: `core/sync/src/commonTest/kotlin/dev/victorc/sunup/core/sync/backup/BackupRunTest.kt`

**Interfaces:**
- Consumes: `BackupOwner`, `BackupState.ChoicePending` (Task 1).
- Produces: `BackupServer.hasAnyRows(userId: String): Boolean` — true if any of decks, notes, review_states, review_log, wake_sessions, alarms has a row (one `select` of range 0..0 per table, stopping at the first hit; `app_settings` alone doesn't count). `SupabaseBackupRepository(..., owner: BackupOwner)`.

The check, at the top of `run` after the existing pause and onboarding checks, before the window is read:

```
val owner = owner.get()
if (owner != userId) when {
    marks.get(userId) != null -> owner.set(userId)            // already backing up from this phone (update, or after restore)
    server.hasAnyRows(userId) -> { show(userId, ChoicePending); return Error(UNKNOWN) }   // nothing sent, mark untouched
    else -> owner.set(userId)                                  // empty account: this phone's from now
}
```

`hasAnyRows` goes through `ready(userId)` first, so no internet ends as `Waiting(mark, NO_INTERNET)` like any run. `request()` and the sign-in collector need no change.

- [ ] **Step 1: Failing tests** in `BackupRunTest` (the test server gets a `rowsOnServer: Boolean`, the test owner is an in-memory `BackupOwner`):
  - `otherPhonesBackupWaitsForTheChoice`: owner null, no mark, `rowsOnServer = true` → state `ChoicePending`, no upsert, owner still null, mark still null.
  - `newAccountWithNoBackupBecomesOwnerAndSends`: owner null, `rowsOnServer = false` → owner == userId, rows upserted, state `On`.
  - `markWithoutOwnerIsTakenAsThisPhone`: owner null, mark set, `rowsOnServer = true` → owner == userId, no `hasAnyRows` call, run goes on.
  - `sameOwnerAfterSignOutRunsWithoutAsking`: owner == userId, mark null → no `hasAnyRows` call, everything sent.
  - `ownerCheckOfflineSendsNothing`: owner null, server not ready (NO_INTERNET) → state `Waiting(null, NO_INTERNET)`, owner null, no upsert.
- [ ] **Step 2: Run** `./gradlew :core:sync:testAndroidHostTest` (user). Expected: compile failure (`owner` parameter, `hasAnyRows`).
- [ ] **Step 3: Implement** as above; `SupabaseBackupServer.hasAnyRows` uses the same `select` it already has for restore.
- [ ] **Step 4: Run** the same command. Expected: PASS, the existing BackupRunTest tests too (give them `owner = userId`).

### Task 3: Restore can replace the phone, and says what the phone holds

**Files:**
- Modify: `core/domain/src/commonMain/kotlin/dev/victorc/sunup/core/domain/backup/Restore.kt`
- Modify: `core/database/src/commonMain/kotlin/dev/victorc/sunup/core/database/dao/Daos.kt` (`deleteAll()` on DeckDao, NoteDao, ReviewStateDao, ReviewLogDao, WakeSessionDao)
- Modify: `core/database/src/commonMain/kotlin/dev/victorc/sunup/core/database/RestoreWriter.kt`
- Modify: `core/sync/src/commonMain/kotlin/dev/victorc/sunup/core/sync/backup/RestoreTarget.kt`, `SupabaseRestoreRepository.kt`, `UnavailableRestoreRepository.kt`, `SyncModule.kt`
- Test: `core/sync/src/commonTest/kotlin/dev/victorc/sunup/core/sync/backup/RestoreRunTest.kt`

**Interfaces:**
- Consumes: `BackupOwner` (Task 1).
- Produces on `RestoreRepository`:
  - `suspend fun thisPhone(): Result<BackupSummary, BackupError>` — the phone's own decks, cards, alarms (not counting `TEST_ALARM_ID`), sunrises and streak, counted with the existing `summaryOf` over `BackupSource.changedSince(Long.MIN_VALUE)`.
  - `suspend fun restore(rebuildMap: suspend (packId: String) -> Unit, replace: Boolean = false): Result<List<WakeAlarm>, BackupError>` — with `replace`, the phone's decks, notes, review states, review log and wake sessions are deleted inside the same transaction as the write.
  - `restore` and `forget` both call `owner.set(userId)` on success.
- `RestoreWriter.write(..., replace: Boolean)`: when true, inside the `immediateTransaction` and before the upserts, `deleteAll()` in this order: review log, review states, notes, decks, wake sessions. Alarms are not touched here.

- [ ] **Step 1: Failing tests** in `RestoreRunTest`:
  - `replaceTellsTheTargetToClearFirst`: `restore(rebuild, replace = true)` → the test target recorded `replace == true` and the backup's rows.
  - `restoreMakesThisPhoneTheOwner` and `forgetMakesThisPhoneTheOwner`: owner == userId after each.
  - `failedRestoreLeavesTheOwnerAlone`: target throws → `Result.Error`, owner unchanged.
  - `thisPhoneCountsTheLocalRowsWithoutTheTestAlarm`: a source with 2 decks, 5 notes, alarms `a1` and `TEST_ALARM_ID` → summary decks 2, cards 5, alarms 1.
- [ ] **Step 2: Run** `./gradlew :core:sync:testAndroidHostTest`. Expected: compile failure.
- [ ] **Step 3: Implement**; `SupabaseRestoreRepository` gains `source: BackupSource` and `owner: BackupOwner` (SyncModule passes the same `BackupTables` as the backup and `get()`).
- [ ] **Step 4: Run** the same command. Expected: PASS.

### Task 4: The choice screen (Restore in REPLACE mode)

**Files:**
- Modify: `feature/onboarding/presentation/src/commonMain/kotlin/dev/victorc/sunup/feature/onboarding/presentation/RestoreViewModel.kt`, `RestoreScreens.kt`, `OnboardingNavigation.kt`, the onboarding Koin module
- Test: `feature/onboarding/presentation/src/commonTest/kotlin/dev/victorc/sunup/feature/onboarding/presentation/RestoreViewModelTest.kt`

**Interfaces:**
- Consumes: `thisPhone()`, `restore(rebuildMap, replace)` (Task 3).
- Produces: `enum class RestoreMode { NEW_PHONE, REPLACE }`; `RestoreViewModel(..., mode: RestoreMode, phoneAlarms: suspend () -> List<WakeAlarm>, deleteAlarm: suspend (String) -> Unit)` (`AlarmService.observe().first()` and `AlarmService.delete`); `RestoreState.thisPhone: BackupSummary?`; `RestoreAction.OnKeepThisPhone`, `OnConfirmKeep`, `OnCancelKeep`, `OnSignOut`; `RestoreEvent.Kept` (backup cleared, or there was none), `RestoreEvent.Later` (left without choosing) and the existing `Left` for sign-out; `@Serializable data object BackupChoiceRoute`; `fun NavGraphBuilder.backupChoiceScreen(onDone: () -> Unit)` where every leaving event calls `onDone`.

In REPLACE mode:
- `find()` also loads `thisPhone()`. A summary of `null` from `find()` (no backup after all) emits `Kept` at once with no question.
- `OnRestore` → `restore(rebuildMap, replace = true)`; on success skip `PERMISSIONS`, go to `SETTING_ALARMS` with the restored alarms (same rules as today), then `deleteAlarm` every alarm from `phoneAlarms()` (read before restoring) whose id is neither `TEST_ALARM_ID` nor among the restored ones, then `DONE` ("Welcome back!"). `setOnboardingDone` is not called (already done).
- `OnKeepThisPhone` opens the confirm panel; `OnConfirmKeep` → `forget()` → `Kept`, then `BackupRepository.request()` is not needed: the next run sends everything (no mark).
- `OnSignOut` → `account.signOut()` → `Left`. The phone's Back before restoring → new `RestoreEvent.Later` (no sign-out, nothing changes, the backup stays paused); during restore and while the alarms are set: nothing, as today; on DONE: `Finished`.
- The FOUND screen in REPLACE mode shows the two sides with the copy from Global Constraints (based on Found your backup, mockup L2).

- [ ] **Step 1: Failing tests**:
  - `replaceShowsBothSides`: FOUND with `summary` and `thisPhone` set.
  - `useMyBackupSetsItsAlarmsThenRemovesThePhonesOld`: phone alarms `old1`, `TEST_ALARM_ID`; backup alarm `b1` → saved `b1` before deleting `old1`; `TEST_ALARM_ID` not deleted; phase `DONE`; no PERMISSIONS phase; `restore` called with `replace = true`.
  - `replaceKeepsAnAlarmTheBackupAlsoHas`: phone and backup both have `same` → `same` saved, never deleted.
  - `failedReplaceLeavesThePhonesAlarms`: restore returns NO_INTERNET → no `deleteAlarm` call, phase FOUND, problem "No internet. Connect, then try again."
  - `keepThisPhoneAsksThenForgets`: `OnKeepThisPhone` → confirm open, `forget` not called; `OnConfirmKeep` → `forget` called, event `Kept`.
  - `noBackupAfterAllLeavesWithoutAsking`: `find` returns null → event `Kept`.
- [ ] **Step 2: Run** `./gradlew :feature:onboarding:presentation:testAndroidHostTest`. Expected: compile failure.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** the same command. Expected: PASS, the existing NEW_PHONE tests too.

### Task 5: Reaching it, and the docs

**Files:**
- Modify: `shared/src/commonMain/kotlin/dev/victorc/sunup/App.kt`
- Modify: `feature/account/presentation/src/commonMain/kotlin/dev/victorc/sunup/feature/account/presentation/YouViewModel.kt`, `YouScreen.kt` (and its Root)
- Modify: `docs/HOW_IT_WORKS.md`, `docs/PROJECT_MAP.md`
- Test: `feature/account/presentation/src/commonTest/kotlin/dev/victorc/sunup/feature/account/presentation/YouViewModelTest.kt`

**Interfaces:**
- Consumes: `BackupChoiceRoute`, `backupChoiceScreen` (Task 4); `BackupState.ChoicePending` (Task 1).
- Produces: `YouEvent.OpenBackupChoice`; `YouRoot(onChooseBackup: () -> Unit)`.

- You's Backup card button: in `ChoicePending` it sends `OpenBackupChoice` instead of backing up.
- `App.kt`: `backupChoiceScreen(onDone = { popBackStack<BackupChoiceRoute>(inclusive = true) })`. A `LaunchedEffect` on `BackupRepository.state` (via `koinInject`) opens `BackupChoiceRoute` when it becomes `ChoicePending` **after the account went from signed out to signed in during this launch** (remembered in the composable), and only once per such sign-in. `openAccount` gains the backup state: signed in with `ChoicePending` → `BackupChoiceRoute`, otherwise as today.
- Docs: HOW_IT_WORKS Account → Backup: replace "What the phone sends replaces what the account holds" context with the owner rule and the choice; add a "**Signing in later**" bullet after Restore with the screen, the two choices, no-question cases and offline. PROJECT_MAP: `DataStoreBackupOwner`, `BackupOwner`, RestoreViewModel's REPLACE mode, `BackupChoiceRoute`.

- [ ] **Step 1: Failing test** in `YouViewModelTest`: `choosingOpensTheChoice` — backup state `ChoicePending`, the card action → event `OpenBackupChoice`, `backUpNow` not called.
- [ ] **Step 2: Run** `./gradlew :feature:account:presentation:testAndroidHostTest`. Expected: FAIL.
- [ ] **Step 3: Implement**, then the docs.
- [ ] **Step 4: Run** `./gradlew testAndroidHostTest` and `./gradlew :androidApp:assembleDebug`. Expected: all PASS, build succeeds.
- [ ] **Step 5: Manual check (user):** set up a phone without signing in, then sign in from Friends with an account that has a backup → the choice appears; try both choices; sign out and back in as the same person → no question.
