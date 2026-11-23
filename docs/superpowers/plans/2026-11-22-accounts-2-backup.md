# Accounts 2 · Backup: Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Once signed in, a person's decks, cards, card progress, answer log, mornings, alarms and the "You're up!" switches are copied to their Sunup account in the background, and You shows the backup's state.

**Architecture:** Each Room table gets a twin in Postgres (same columns, plus the owner). The app sends the rows changed since the last successful backup, table by table, in batches. Only `:core:sync` talks to Supabase; screens see a `BackupRepository` interface from `:core:domain`. Restore (download) is the next plan.

**Tech Stack:** Kotlin Multiplatform, Room KMP, supabase-kt 3.9.0 (Postgrest), DataStore, Koin, kotlin.test + AssertK + Turbine.

**Spec:** `docs/superpowers/specs/2026-11-22-accounts-design.md` ("What is backed up", "On the server", "In the app").

**Branch:** `accounts-backup`, from `supabase-integration`.

## Global Constraints

- Rule #1: nothing on the path from "alarm scheduled" to "alarm rings" touches the backup, the network or these classes. The backup never starts while an alarm rings or the morning is on screen.
- Sunup works the same without an account, and without internet.
- A person can only ever read and write rows with their own id (Row Level Security on every table; automatic grants are off in this project, so each table gets its own `grant`).
- Only `:core:sync` knows Supabase. The secret key and database password are never in the app or in Git.
- The executor never runs Gradle, tests or the emulator; the user does. No commit until the user says so.
- Errors are `Result<T, E>`, never thrown for expected failures. `SunupTheme` tokens only in UI. `docs/HOW_IT_WORKS.md` and `docs/PROJECT_MAP.md` change in the same commit.
- Versions only in `gradle/libs.versions.toml`.

## Review Focus

1. **No internet** when a backup starts or half-way through: state becomes "Waiting for internet", nothing is marked as backed up, the next run sends the same rows again. Test: `BackupWindowTest.aFailedRunKeepsTheOldMark` (Task 2), and the repository only stores the mark after every table succeeded (Task 4).
2. **The phone's clock was moved back** (rows now look older than the last backup): everything is sent again instead of silently skipping changes. Test: `BackupWindowTest.aClockMovedBackSendsEverything` (Task 2).
3. **A change made while a backup is running:** it is sent by the next run, never lost. Test: `BackupWindowTest.theNextRunStartsWhereThisOneLooked` (Task 2).
4. **Signed out, or the account was deleted, while a backup runs:** the run stops, the state is Off, nothing crashes; another person signing in on the same phone gets their own mark. Tests: `BackupMarksTest` (per-user keys, Task 3); repository behaviour by review (Task 4).
5. **A very large first backup** (thousands of answer-log rows): sent in batches of 500, not one request. Test: `BackupRowsTest.batchesOf500` (Task 4).

---

### Task 1: The server tables

**Files:**
- Create: `supabase/migrations/20261122000002_backup.sql`
- Modify: `docs/SUPABASE.md` (section 2's table gets the new file and what to check)

**Interfaces:**
- Produces (table → columns, all snake_case twins of the Room columns; times are `bigint` epoch milliseconds exactly as Room stores them):
  - `decks` (pk `user_id, id`): `id text`, `name`, `kind`, `target_language`, `native_language`, `both_directions bool`, `new_cards_per_day int`, `allowed_games`, `exam_epoch_day bigint`, `built_in_pack_id`, `created_at`, `updated_at`, `deleted_at`
  - `notes` (pk `user_id, id`): `id`, `deck_id`, `type`, `front`, `back`, `accepted_answers`, `example`, `example_translation`, `hint`, `explanation`, `wrong_answers`, `game`, `is_true bool`, `pairs`, `created_at`, `updated_at`, `deleted_at`
  - `review_states` (pk `user_id, note_id, direction`): `note_id`, `direction`, `step int`, `level`, `due_epoch_day bigint`, `reviews int`, `lapses int`, `updated_at`, `deleted_at`
  - `review_log` (pk `user_id, id`): `id`, `note_id`, `direction`, `game`, `grade`, `context`, `reviewed_at`, `duration_millis`, `updated_at`, `deleted_at`
  - `wake_sessions` (pk `user_id, id`): `id`, `alarm_id`, `epoch_day`, `rang_at`, `outcome`, `up_at`, `silencing_cards int`, `bonus_cards int`, `updated_at`, `deleted_at`
  - `alarms` (pk `user_id, id`): `id`, `minute_of_day int`, `repeat_days int`, `enabled bool`, `label`, `deck_id`, `mode`, `pre_alarm bool`, `created_at`, `updated_at`, `deleted_at`
  - `app_settings` (pk `user_id`): `show_weather bool`, `show_calendar bool`, `updated_at bigint`
- Every table: `user_id uuid not null default auth.uid() references auth.users (id) on delete cascade` (so the app never sends it and "Delete my account" removes the rows), Row Level Security with the four own-row policies for `authenticated`, `revoke all … from anon`, `grant select, insert, update, delete … to authenticated`.
- A trigger function `public.keep_newer()` (`before update`, `set search_path = ''`): when the incoming `updated_at` is older than the stored one, keep the stored row. Attached to all seven tables.

- [ ] **Step 1:** Write the migration, following the style and comments of `20261122000001_profiles.sql`.
- [ ] **Step 2:** Add the file to `docs/SUPABASE.md` section 2 with what to check afterwards (seven new tables in Table Editor, none "Unrestricted").
- [ ] **Step 3:** Review by a fresh reviewer (SQL correctness, RLS, grants, the trigger, `default auth.uid()` with an upsert `on conflict (user_id, id)`).

### Task 2: The domain's side of backup

**Files:**
- Create: `core/domain/src/commonMain/kotlin/dev/victorc/sunup/core/domain/backup/Backup.kt`
- Create: `core/domain/src/commonMain/kotlin/dev/victorc/sunup/core/domain/backup/BackupRepository.kt`
- Test: `core/domain/src/commonTest/kotlin/dev/victorc/sunup/core/domain/backup/BackupWindowTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  enum class BackupError : Error { NO_INTERNET, NOT_SIGNED_IN, UNKNOWN }

  sealed interface BackupState {
      /** Signed out, no profile yet, or a build without Supabase. */
      data object Off : BackupState
      /** "Backup is on". [lastBackupAt] in epoch milliseconds; null before the first one. */
      data class On(val lastBackupAt: Long?) : BackupState
      data class Running(val changes: Int) : BackupState
      /** The last try failed; it is tried again by itself. */
      data class Waiting(val lastBackupAt: Long?, val reason: BackupError) : BackupState
  }

  /** Which rows a run sends: those with updatedAt >= [from]. After success the mark becomes [until]. */
  data class BackupWindow(val from: Long, val until: Long)

  /** [mark]: the last successful run's `until`, null before the first. A clock moved back sends everything. */
  fun backupWindow(mark: Long?, now: Long): BackupWindow

  interface BackupRepository {
      val state: StateFlow<BackupState>
      /** Asks for a backup soon and returns at once. Ignored while signed out or while a morning is on. */
      fun request()
      /** "Back up now" / "Try again": runs one and waits for it. */
      suspend fun backUpNow(): EmptyResult<BackupError>
  }

  /** Where each person's mark is kept on the phone. */
  interface BackupMarks {
      suspend fun get(userId: String): Long?
      suspend fun set(userId: String, mark: Long)
      suspend fun clear(userId: String)
  }

  /** True while an alarm rings or the morning is on screen: no backup then. */
  fun interface BackupPause { fun isOn(): Boolean }
  ```

- [ ] **Step 1: Write the failing tests** in `BackupWindowTest`:
  ```kotlin
  @Test fun theFirstRunSendsEverything() { assertThat(backupWindow(mark = null, now = 5_000)).isEqualTo(BackupWindow(from = 0, until = 5_000)) }
  @Test fun aLaterRunSendsWhatChangedSince() { assertThat(backupWindow(mark = 5_000, now = 9_000)).isEqualTo(BackupWindow(from = 5_000, until = 9_000)) }
  // A row written in the very millisecond the last run looked is sent again, never missed (from is inclusive).
  @Test fun theNextRunStartsWhereThisOneLooked() { assertThat(backupWindow(mark = 9_000, now = 9_000).from).isEqualTo(9_000) }
  @Test fun aClockMovedBackSendsEverything() { assertThat(backupWindow(mark = 9_000, now = 4_000)).isEqualTo(BackupWindow(from = 0, until = 4_000)) }
  // The mark only moves on success: asking again with the old mark gives the same start.
  @Test fun aFailedRunKeepsTheOldMark() { assertThat(backupWindow(mark = 5_000, now = 9_500).from).isEqualTo(5_000) }
  ```
- [ ] **Step 2:** User runs them: FAIL (unresolved `backupWindow`).
- [ ] **Step 3:** Implement the types and `backupWindow`.
- [ ] **Step 4:** User runs them: PASS.

### Task 3: Reading what changed, and remembering the mark

**Files:**
- Modify: `core/database/src/commonMain/kotlin/dev/victorc/sunup/core/database/dao/Daos.kt`
- Create: `core/data/src/commonMain/kotlin/dev/victorc/sunup/core/data/DataStoreBackupMarks.kt`
- Modify: `core/data/src/commonMain/kotlin/dev/victorc/sunup/core/data/DataModule.kt`
- Test: `core/data/src/commonTest/kotlin/dev/victorc/sunup/core/data/BackupMarksTest.kt`

**Interfaces:**
- Consumes: `BackupMarks` (Task 2).
- Produces: on each of the six DAOs, `suspend fun changedSince(since: Long): List<…Entity>` = every row with `updatedAt >= :since`, **deleted ones included**, ordered by `updatedAt`. `NoteDao.changedSince` leaves out the cards of built-in map decks (`decks.builtInPackId IS NOT NULL`): those come from the app. No schema change, so no Room migration.
- Produces: `class DataStoreBackupMarks(store: DataStore<Preferences>) : BackupMarks` (one key per person: `backup_mark_<userId>`), `internal fun backupMarkKey(userId: String): String`, bound in `dataModule`.

- [ ] **Step 1: Write the failing test** `BackupMarksTest`:
  ```kotlin
  @Test fun eachPersonHasTheirOwnKey() {
      assertThat(backupMarkKey("u1")).isEqualTo("backup_mark_u1")
      assertThat(backupMarkKey("u1")).isNotEqualTo(backupMarkKey("u2"))
  }
  ```
- [ ] **Step 2:** User runs it: FAIL.
- [ ] **Step 3:** Add the six queries, `DataStoreBackupMarks` (reads and writes through `safeLocal`-style catching: an unreadable file reads as "no mark"), and the Koin binding.
- [ ] **Step 4:** User runs it: PASS.

### Task 4: Sending the rows

**Files:**
- Modify: `core/sync/build.gradle.kts` (`implementation(projects.core.database)`)
- Create: `core/sync/src/commonMain/kotlin/dev/victorc/sunup/core/sync/backup/BackupRows.kt`
- Create: `core/sync/src/commonMain/kotlin/dev/victorc/sunup/core/sync/backup/SupabaseBackupRepository.kt`
- Create: `core/sync/src/commonMain/kotlin/dev/victorc/sunup/core/sync/backup/UnavailableBackupRepository.kt`
- Modify: `core/sync/src/commonMain/kotlin/dev/victorc/sunup/core/sync/SyncModule.kt`
- Test: `core/sync/src/commonTest/kotlin/dev/victorc/sunup/core/sync/backup/BackupRowsTest.kt`

**Interfaces:**
- Consumes: the DAOs' `changedSince`, `BackupMarks`, `BackupPause`, `AccountRepository.state`, `AppSettingsRepository.observeMorningInfo()`, `Clock`.
- Produces: `@Serializable internal data class DeckRow / NoteRow / ReviewStateRow / ReviewLogRow / WakeSessionRow / AlarmRow / AppSettingsRow` (snake_case `@SerialName`s matching Task 1, no `user_id`), `internal fun DeckEntity.toRow(): DeckRow` (and the five others), `internal const val BACKUP_BATCH = 500`, `internal fun <T> List<T>.batches(): List<List<T>>`.
- Produces: `internal class SupabaseBackupRepository(client, scope, account, marks, pause, clock, settings, six DAOs) : BackupRepository`:
  - one run at a time (a `Mutex`);
  - a run: read the signed-in user id → `backupWindow(marks.get(id), now)` → read the six tables' changed rows → state `Running(total)` → upsert in this order, batch by batch: decks, notes, review_states, review_log, wake_sessions, alarms, then the one `app_settings` row → only then `marks.set(id, window.until)` → state `On(window.until)`;
  - upserts name their conflict columns (`user_id,id`; `user_id,note_id,direction`; `user_id`);
  - any failure: state `Waiting(lastMark, reason)`, mark untouched; errors mapped with the existing `toAccountError()` (no internet → `NO_INTERNET`, 401 → `NOT_SIGNED_IN`, else `UNKNOWN`);
  - follows `account.state`: `SignedIn` → state `On(mark)` and a run; anything else → `Off`, and a running upload is cancelled;
  - `request()` does nothing while `pause.isOn()`.
- Produces: `UnavailableBackupRepository` (always `Off`), and the `syncModule` binding (Supabase one when there is a client).

- [ ] **Step 1: Write the failing tests** in `BackupRowsTest`: a deck, a card (with `isTrue` null and with pairs), a review state, a log entry, a morning and an alarm each map to a row with the same values (deleted rows keep `deletedAt`); `batchesOf500` (1,201 items → sizes 500, 500, 201; empty list → no batches).
- [ ] **Step 2:** User runs them: FAIL.
- [ ] **Step 3:** Check the upsert call's exact shape against the supabase-kt 3.9.0 source (`from(table).upsert(list) { onConflict = "…" }`), then implement the rows, the mappers and the repository.
- [ ] **Step 4:** User runs them: PASS.
- [ ] **Step 5:** Review by a fresh reviewer (the repository and the Koin wiring).

### Task 5: When a backup starts

**Files:**
- Modify: `shared/src/commonMain/kotlin/dev/victorc/sunup/App.kt`
- Modify: `androidApp/src/main/kotlin/dev/victorc/sunup/SunupApplication.kt` (binds `BackupPause`)
- Modify: `shared/src/iosMain/kotlin/dev/victorc/sunup/ios/IosApp.kt` (binds `BackupPause`)

**Interfaces:**
- Consumes: `BackupRepository.request()`, `BackupPause`.
- Produces: `App()` asks for a backup when the app comes to the front and when it leaves (`LifecycleEventEffect` on `ON_START` and `ON_STOP`), on both platforms. `BackupPause` is "an alarm is ringing" on Android (`RingingState.current.value != null`) and "the morning is open" on iOS (`IosMorning.open.value != null`).
- Ruling to record: no WorkManager in this plan. The spec names it for Android; front/leave triggers are the same code on both phones and keep the alarm app's manifest untouched. Cost: a change made just before the app is killed is sent at the next open.

- [ ] **Step 1:** Add the two lifecycle effects and the two bindings. `App()` resolves the repository lazily (`koinInject`), and only after onboarding.
- [ ] **Step 2:** Check by reading that nothing in `:core:alarm`, `AlarmRingingActivity` or the receivers gained a dependency.

### Task 6: Backup on You

**Files:**
- Create: `feature/account/presentation/src/commonMain/kotlin/dev/victorc/sunup/feature/account/presentation/BackupText.kt`
- Modify: `…/YouViewModel.kt`, `…/YouScreen.kt`, `…/AccountModule.kt`
- Test: `feature/account/presentation/src/commonTest/kotlin/dev/victorc/sunup/feature/account/presentation/BackupTextTest.kt`
- Modify: `…/commonTest/…/YouViewModelTest.kt` (a `FakeBackupRepository`)

**Interfaces:**
- Consumes: `BackupRepository`, `BackupState`.
- Produces: `data class BackupUi(val title: String, val detail: String, val button: String?, val tone: BackupTone)`, `enum class BackupTone { GOOD, BUSY, WAITING }`, `internal fun backupUi(state: BackupState, now: Long, zone: TimeZone): BackupUi?` (null for `Off`), `internal fun lastBackupText(at: Long?, now: Long, zone: TimeZone): String`.
- Exact texts (mockups M4 and K5):
  - `On` → "Backup is on" / "Last backup: just now" · "… N minutes ago" · "… today HH:MM" · "… yesterday HH:MM" · "… D Mon" / before the first: "Nothing backed up yet" / button "Back up now"
  - `Running(n)` → "Backing up…" / "N changes to send" ("1 change to send"; "Checking for changes" for 0) / no button
  - `Waiting(NO_INTERNET)` → "Waiting for internet" / "Last backup: … . Tries again when you're online." / button "Try again"
  - `Waiting(other)` → "Backup didn't finish" / "Last backup: … . Sunup tries again by itself." / button "Try again"
- `YouState.backup: BackupUi?`, `YouAction.OnBackUpNow`; `YouViewModel(account, sessions, backup, clock)`.

- [ ] **Step 1: Write the failing tests** in `BackupTextTest` for each line above (fixed `now` and `TimeZone.UTC`), and `YouViewModelTest.backUpNowAsksTheRepository`.
- [ ] **Step 2:** User runs them: FAIL.
- [ ] **Step 3:** Implement the texts, the view model changes and the Backup card on You (replacing "Backup comes in the next update").
- [ ] **Step 4:** User runs them: PASS.

### Task 7: Docs, and trying it

**Files:**
- Modify: `docs/HOW_IT_WORKS.md` (Account: a Backup paragraph), `docs/PROJECT_MAP.md` (new files, `core:sync → core:database`), `ROADMAP.md` (M7 ticks, "untested"), `CLAUDE.md` if a module line changes.

- [ ] **Step 1:** Update the docs.
- [ ] **Step 2: User runs** the new SQL once in the SQL Editor, then `./gradlew testAndroidHostTest` and `./gradlew :androidApp:installDebug`. On the phone, signed in: You shows "Backup is on · Last backup: just now"; in Supabase's Table Editor the seven tables hold this phone's decks, cards, alarms and mornings; add a card, leave the app, come back: the card's row is there; with Wi-Fi off, "Back up now" shows "Waiting for internet" and alarms still ring; Wi-Fi back on, "Try again" works.
- [ ] **Step 3:** Whole-branch review by a fresh reviewer on the most capable model; fix Critical and Important.
- [ ] **Step 4:** Commit when the user says so; merge into `supabase-integration` after they tested.

## After this plan

Plan 3 (`accounts-restore`): "I already have an account" on the welcome screen, download and write the rows, set every alarm again through `AlarmService.save`, then the permissions screen.
