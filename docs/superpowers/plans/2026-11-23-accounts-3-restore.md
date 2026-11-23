# Accounts 3 · Restore: Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** On a new phone, "I already have an account" on the welcome screen signs in, shows what the backup holds, and brings it all back: decks, cards, progress, answers, mornings, the "You're up!" switches, and every alarm set again.

**Architecture:** A `RestoreRepository` (interface in `:core:domain`, Supabase side in `:core:sync`) downloads the person's rows once, summarises them, and writes them into Room in one transaction. Alarms are not written by it: they come back as `WakeAlarm`s and are set through `AlarmService.save` (engine first, Rule #1) after the permissions step. Screens live in `:feature:onboarding` (it's part of the first run); sign-in is the account feature's existing `SignInRoot`, reached through `App.kt`.

**Tech Stack:** Kotlin Multiplatform, Room KMP 2.8.5, supabase-kt 3.9.0 (Postgrest), Koin, kotlin.test + AssertK + Turbine.

**Spec:** `docs/superpowers/specs/2026-11-22-accounts-design.md` ("Restore", mockups M7, L2, L3). Backup: `docs/superpowers/plans/2026-11-22-accounts-2-backup.md`.

**Branch:** `accounts-restore`, from `supabase-integration`.

## Global Constraints

- Rule #1: nothing on the ring path changes. Alarms are set only through `AlarmService.save`; Android's "no notifications, no alarm" rule stays.
- Without internet or without an account, the first run works exactly as today.
- Only `:core:sync` knows Supabase. Features never depend on each other: `App.kt` joins onboarding and sign-in.
- The executor never runs Gradle, tests or the emulator. No commit until the user says so. `HOW_IT_WORKS.md` and `PROJECT_MAP.md` change with the code.

## Decisions (to confirm with the user before building)

1. **Order:** sign in → "Found your backup" (L2) → Restore → "Restoring…" → permissions (onboarding's own checklist) → alarms set → "Welcome back!" (L3) → Home. The mockup sets alarms before permissions; with "no notifications, no alarm" they must come after.
2. **Start fresh** deletes the account's old backup first (after a confirm), then the normal first run continues. Without that, the new phone's backup would mix with the old one's.
3. An alarm that can't be set (permission refused) is restored **switched off**, so it's in the list to switch on later.

## Review Focus

1. **No internet** during the download or half-way through: nothing is written to the phone (one transaction), "Try again" works, the first run is still possible.
2. **Map decks** (cards aren't in the backup): the deck is rebuilt from the map file, and its progress, which is in the backup, comes back on top, not reset by the rebuild.
3. **Backup mark after restore:** the new phone's first backup must not send everything again.
4. **Signed in but no backup** (L2's second state): "No backup for <email>", with Try another email and Start fresh.
5. **Paging:** more than 1,000 rows in a table (Supabase's page cap) all come back; pages ordered by the primary key, never by `updated_at` alone.

---

### Task 1: The domain's side

- Create `core/domain/.../backup/Restore.kt`: `BackupSummary(decks, cards, alarms, mornings, streak, lastChangeAt: Long?)`, `RestoredBackup` (the downloaded rows, kept until written), `RestoreRepository { suspend fun find(): Result<BackupSummary?, BackupError>; suspend fun restore(): Result<List<WakeAlarm>, BackupError>; suspend fun forget(): EmptyResult<BackupError> }` (`find` downloads and keeps; `null` = no backup; `forget` = Start fresh).
- Test `BackupSummaryTest`: counts leave out deleted rows; cards don't count map decks; streak from `Streaks.current` of the mornings.

### Task 2: Writing into the phone

- `Daos.kt`: `upsertAll` for decks, alarms (not used by restore), mornings; `insertAll` (replace) for the answer log. `SunupDatabase` transaction helper `suspend fun <T> SunupDatabase.inOneGo(block: suspend () -> T): T` (Room KMP `useWriterConnection { it.immediateTransaction { … } }`, API checked against 2.8.5 first).
- `core/data`: `RoomRestoreWriter` (decks, cards, progress, answers, mornings in one transaction; then map decks rebuilt through `GeoDeckSeeder`; then their progress written again on top). Settings through `AppSettingsRepository`.
- Test: rows → entities mapping round-trips with the backup's row classes.

### Task 3: Downloading

- `core/sync/backup/SupabaseRestoreRepository.kt`: per table, pages of 1,000 ordered by the primary key (`range`), into the backup's row classes; `find` keeps the result; `restore` writes it, sets the backup mark to "now", returns the alarms; `forget` deletes the person's rows in the seven tables.
- `BackupServer` gains `select(table, order, from, to)` and `deleteAll(table)` so the paging and "forget" rules are tested with the pretend server (`RestoreRunTest`): pages until a short one; nothing written when a page fails; mark set after writing.
- Review by a fresh reviewer.

### Task 4: The screens

- Welcome: **I already have an account** under Get started (mockup M7), with "Signing in brings back your decks, alarms and streak."
- `App.kt`: that button → `AccountRoute` (sign-in) → `RestoreRoute`; Back returns to the welcome screen.
- `feature/onboarding`: `RestoreFoundScreen` (L2: found, with the counts; or no backup), `RestoringScreen` and `WelcomeBackScreen` (L3), and the permissions step reused, all on one `RestoreViewModel` (MVI). Done → onboarding marked done → Home.
- Tests: `RestoreViewModelTest` (found → restore → permissions → alarms set; an alarm that fails is switched off; no backup; no internet → Try again; Start fresh asks first, then forgets).

### Task 5: Docs, review, trying it

- `HOW_IT_WORKS.md` (First run, Account), `PROJECT_MAP.md`, `ROADMAP.md`, `SUPABASE.md` if anything changes there.
- Whole-branch review by a fresh reviewer; fix Critical and Important.
- User: build; on a second phone (or after clearing the app's data): Welcome → I already have an account → sign in → Found your backup → Restore → permissions → Welcome back with the alarms → Home shows the decks, streak and alarms; an alarm rings.
