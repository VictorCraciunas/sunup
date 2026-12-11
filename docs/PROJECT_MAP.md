# Project map

Where everything lives, and which files to open for a given change. The **rules** of the app (modes, games, grading) are in [HOW_IT_WORKS.md](HOW_IT_WORKS.md); the plan is in [ROADMAP.md](../ROADMAP.md). Keep this file in sync: when a module, file or flow is added, moved or renamed, update it in the same commit.

All Kotlin lives under the package `dev.victorc.sunup`, so `core/domain/.../learning/Deck.kt` means `core/domain/src/commonMain/kotlin/dev/victorc/sunup/core/domain/learning/Deck.kt`. Shared code is in `commonMain`, platform code in `androidMain` / `iosMain`, tests in `commonTest`.

## Top level

| Path | What it is |
|---|---|
| `CLAUDE.md` | Instructions for Claude: rules, stack, conventions, how to work here |
| `ROADMAP.md` | Milestones M0–M6, what's done, device test results, decisions since the PRD, open questions |
| `docs/PRD.md` | The original product requirements |
| `docs/HOW_IT_WORKS.md` | How the app behaves today: morning flow, modes, wake-up check, games, grading |
| `docs/PROJECT_MAP.md` | This file |
| `androidApp/` | Android entry point: Application, activities, manifest, test bench |
| `shared/` | Root composable `App()` and the "Shared" framework the iOS app links |
| `core/` | Shared building blocks (domain, alarm engine, database, data, design system, map) |
| `feature/` | Features, each split into `domain` / `presentation` (and `data` when needed) |
| `iosApp/` | Xcode project (built on the Mac) |
| `tools/geo/` | Python script that builds the country map file |
| `design/rive/pip/` | The new Pip in Rive (scene and data RML, README): the source of the animated Pip's shapes and timelines. Preview with `rive design/rive/pip` |
| `tools/pip/` | Python scripts that build the animated Pip's `PipClips.kt` and `PipOutlines.kt` from the Rive file |
| `build-logic/` | Gradle convention plugins |
| `gradle/libs.versions.toml` | Every dependency version |
| `settings.gradle.kts` | The list of modules |

## Modules and who depends on whom

```
androidApp ──► shared, feature:account:presentation, feature:alarms:presentation, feature:decks:presentation,
               feature:friends:presentation, feature:onboarding:presentation, feature:progress:presentation,
               feature:wakeup:presentation,
               core:alarm, core:data, core:database, core:design-system, core:geo, core:sync
shared ──────► feature:account:presentation, feature:alarms:presentation, feature:decks:presentation,
               feature:friends:presentation, feature:onboarding:presentation, feature:progress:presentation,
               core:domain, core:design-system
               (on iOS also core:alarm, core:data, core:database, core:sync, feature:wakeup:presentation: it starts Koin there)

feature:account:presentation ────► core:domain, core:design-system
feature:alarms:presentation ─────► core:alarm, core:design-system
feature:decks:presentation ──────► feature:decks:domain, core:design-system, core:geo, core:data
feature:decks:domain ────────────► core:domain
feature:friends:presentation ────► core:domain, core:design-system
feature:onboarding:presentation ─► core:alarm, core:design-system, core:geo, core:data
feature:progress:presentation ───► core:domain, core:design-system
feature:wakeup:presentation ─────► feature:wakeup:domain, core:alarm, core:design-system, core:geo
feature:wakeup:domain ────────► core:domain

core:alarm ──────────► core:domain
core:data ───────────► core:domain, core:database
core:database ───────► core:domain
core:sync ───────────► core:domain, core:database
core:geo ────────────► core:domain, core:design-system
core:design-system ──► (nothing)
core:domain ─────────► (nothing; only kotlinx libraries)
```

Features never depend on each other; anything two features need moves to `core:*`.

## How modules are wired

Most build errors here ("Unresolved reference", "Cannot access class … check your module classpath") come from one of these rules.

**`api` vs `implementation`.** A module only sees what it depends on directly, plus what those modules expose with `api`. `implementation` stays private.
- Use **`api`** when a type from the other module appears in your **public signatures**: constructor parameters, public function parameters or return types, public properties, base classes. Whoever uses your class needs that type too. Examples: `core:alarm` exposes `core:domain` (its `Result`, `Error`, and `AlarmService`'s `WakeAlarm`) and `kotlinx-datetime` (`LocalTime` in `Alarm`).
- Use **`implementation`** when the other module is only used inside your code: `core:data` uses `core:database` privately; the presentation modules use `core:design-system` privately.

**Who builds a class needs its constructor's types.** Koin modules call constructors, so the module holding the Koin `module { }` needs every type in those constructors, directly or through `api`.

**`androidApp` must depend directly on every module whose Koin module it registers.** `SunupApplication.kt` imports `alarmModule`, `databaseModule`, `settingsStoreModule`, `morningInfoModule`, `dataModule`, `alarmsModule`, `decksModule`, `onboardingModule`, `progressModule`, `wakeUpModule`, `syncModule`, `accountModule`, so `androidApp/build.gradle.kts` lists `core:alarm`, `core:database`, `core:data`, `core:sync` and each of those feature presentation modules itself. Getting them through `shared` doesn't count: `shared` uses `implementation`.

**Screens are reached through `shared`.** `App.kt` (in `shared`) holds the navigation, so `shared` depends on each feature's presentation module whose `Root` composable (or nav graph, like `onboardingGraph`) it shows. The morning flow is the exception: `AlarmRingingActivity` in `androidApp` shows `WakeUpRoot` directly.

**Features never depend on each other.** Code two features need moves to `core:*`.

**Compose resources** (fonts, the map file) live in the module that reads them, under `src/commonMain/composeResources/`, with `compose.resources { packageOfResClass = … }` in its build file (see `core:geo`).

**Every dependency in each build file today:**

| Module | `api` | `implementation` |
|---|---|---|
| `core:domain` | kotlinx-datetime, kotlinx-coroutines | — |
| `core:alarm` | `core:domain`, kotlinx-datetime | coroutines, serialization, Kermit, Koin (+ androidx-core on Android) |
| `core:database` | `core:domain` | coroutines, serialization, Koin, Room (via `sunup.room`) |
| `core:data` | `core:domain` | `core:database`, coroutines, serialization (forecast), DataStore (settings), Koin (+ koin-android on Android) |
| `core:design-system` | — | Compose (via `sunup.kmp.compose`) |
| `core:sync` | `core:domain` | `core:database` (the backup reads the tables), supabase-kt (Auth, Postgrest, Functions), Ktor engine per platform, coroutines, serialization, Koin |
| `core:geo` | `core:domain` | `core:design-system`, coroutines, serialization |
| `feature:account:presentation` | — | `core:domain`, `core:design-system`, coroutines, lifecycle, Koin |
| `feature:alarms:presentation` | — | `core:alarm`, `core:design-system`, lifecycle, Koin (+ activity-compose on Android, for Home's permission prompts) |
| `feature:decks:domain` | `core:domain` | coroutines, serialization (Import) |
| `feature:decks:presentation` | — | `feature:decks:domain`, `core:design-system`, `core:geo`, `core:data`, lifecycle, Koin (+ activity-compose on Android, for the file picker) |
| `feature:friends:presentation` | — | `core:domain`, `core:design-system`, coroutines, lifecycle, Koin |
| `feature:progress:presentation` | — | `core:domain`, `core:design-system`, kotlinx-datetime, lifecycle, Koin |
| `feature:onboarding:presentation` | — | `core:alarm`, `core:design-system`, `core:geo`, `core:data`, lifecycle, navigation, serialization, Koin (+ activity-compose on Android, for the permission prompts) |
| `feature:wakeup:domain` | `core:domain` | coroutines |
| `feature:wakeup:presentation` | — | `feature:wakeup:domain`, `core:alarm`, `core:design-system`, `core:geo`, lifecycle, Koin |
| `shared` | — | `core:domain`, `core:design-system`, `feature:account:presentation`, `feature:alarms:presentation`, `feature:decks:presentation`, `feature:friends:presentation`, `feature:onboarding:presentation`, `feature:progress:presentation`, lifecycle, navigation, serialization |
| `androidApp` | — | `shared`, `core:alarm`, `core:data`, `core:database`, `core:design-system`, `core:geo`, `core:sync`, `feature:account:presentation`, `feature:alarms:presentation`, `feature:decks:presentation`, `feature:friends:presentation`, `feature:onboarding:presentation`, `feature:progress:presentation`, `feature:wakeup:presentation`, activity, Compose, Koin |

**Checklist: adding a module**
1. `include(":…")` in `settings.gradle.kts`.
2. A `build.gradle.kts` applying a convention plugin (`sunup.kmp.library`, `sunup.kmp.compose`, plus `kotlinSerialization` or `sunup.room` if needed). Never hardcode a version.
3. Dependencies: `api` for every module whose types are in your public signatures, `implementation` for the rest.
4. If it has a Koin module: register it in `SunupApplication.kt` **and** add the module to `androidApp/build.gradle.kts`.
5. If it has screens: add its presentation module to `shared/build.gradle.kts` and a route in `App.kt`. Open other screens and go back through `navController.from(entry) { … }`, so a fast double tap can't open a screen twice.
6. Update this file (module section, the graph and the table above) and the module list in `CLAUDE.md`.

## `core:domain`: models, rules, interfaces (pure Kotlin)

| File | What's in it |
|---|---|
| `Result.kt`, `DataError.kt` | `Result<T, E>`, `map / onSuccess / onFailure`, `DataError.Local / Network` |
| `learning/Deck.kt` | `Deck`, `DeckKind` (LANGUAGE, STUDY, TRIVIA, GEOGRAPHY) |
| `learning/DeckLimits.kt` | The free plan's limit: 5 own decks (built-in packs don't count) |
| `learning/Note.kt` | `Note`: one card, with its one `game` and the fields that game uses (table in the KDoc); `NoteType`, `Direction` |
| `learning/ReviewState.kt` | Hidden spaced-repetition state per card: step, `MasteryLevel` (geography only), due date; `Grade` |
| `learning/ReviewRecord.kt` | One answered card, kept for stats; `ReviewContext` |
| `learning/SpacedRepetition.kt` | When a card is due again (1 → 3 → 8 → 21 → 45 → 90 days); due cards are more likely to come up |
| `learning/Game.kt` | Every game, with Free/Plus |
| `learning/GameEligibility.kt` | The five card games, and Name vs Find for geography |
| `learning/CardBuilder.kt` | `CardContent` (what each card shows) and `CardBuilder` (card → what the morning screen shows, per game; borrowed wrong answers; accent letters) |
| `learning/AnswerMatcher.kt` | Forgiving check for typed answers (accents, typos, articles) |
| `learning/SentenceGap.kt` | Fill the gap: the [bracketed] word in a sentence |
| `learning/GeoRegion.kt` | Map regions (Europe … World): continents and map bounds |
| `learning/Country.kt` | A country's facts (code, name, continent, size, nearby countries) |
| `learning/LearningRepositories.kt` | `DeckRepository`, `NoteRepository`, `ReviewRepository` (incl. `observeAllReviews` for Progress) interfaces |
| `account/Account.kt` | The optional account: `Profile`, `AvatarColor`, `Privacy` / `FindableBy`, `AccountState` (Unavailable, SignedOut, NeedsProfile, SignedIn), `AccountError` |
| `account/UsernameRules.kt` | `UsernameRules` (clean, the problems a username can have) and `EmailRules` |
| `account/AccountRepository.kt` | The account interface the screens use; implemented in `core:sync` |
| `backup/Backup.kt` | `BackupState` (Off, On, Running, Waiting, ChoicePending: waits for "Which one do you want to keep?"), `BackupError`, `backupWindow` (which rows the next run sends) |
| `backup/Restore.kt` | `RestoreRepository` (find, thisPhone, restore with or without replacing the phone, adopt, forget) and `BackupSummary`, for restore on a new phone and "Use my backup" |
| `backup/BackupRepository.kt` | The backup interface the screens use (implemented in `core:sync`); `BackupMarks` (where each person's last backup is remembered), `BackupOwner` (which account this phone backs up to), `BackupPause` (an alarm is ringing) |
| `friends/Friends.kt` | `Person` (name, username, avatar colour: all Sunup shows of someone), `FriendMorning` (a friend and today's note), `FriendRequest`, `Relation` (NONE, REQUESTED, INCOMING, FRIEND), `FoundPerson`, `FriendsOverview`, `FriendsError` |
| `friends/FriendsRepository.kt` | The friends interface the screens use (implemented in `core:sync`); `SunriseSharing` (sends the morning's wake-up note); `DeviceUnlocked` (Android: unlocked since it started) |
| `duel/Duel.kt` | The morning duel: `DuelCard` (a frozen card), `DuelPlay`, `Duel` (from the server, the caller's side), `LocalDuel` (the phone's copy), `DuelStatus`, send / answer outcomes, `DuelOutcome` |
| `duel/DuelRepositories.kt` | `DuelRepository` (Supabase, in `core:sync`), `LocalDuelRepository` (Room, in `core:data`), `DuelSync` (phone ↔ server), `DuelCardSource` (3 cards from a deck: the morning planner) |
| `duel/DuelScore.kt` | Who won (right first time, then time; a draw), "You lead 4–3 this month" |
| `duel/DuelCards.kt` | `isPlayable`: a friend's card the morning screen can show and solve (anything else falls back to the usual cards) |
| `wakeup/FirstAlarmOn.kt` | The first alarm ringing on a given day ("Plays in your 07:00 wake-up") |
| `friends/InviteLink.kt` | Invite codes and links: `linkFor`, `codeIn` (a `sunup://invite/…` link), `cleanCode`, `typedCode` (a code typed in the search, with its dash), `shareText`; `PendingInvite` (a link that opened the app, for `App.kt`) |
| `account/SignInLink.kt` | `sunup://login`, the address the sign-in email's link opens (also in Android's manifest, iOS's Info.plist and Supabase's Redirect URLs) |
| `wakeup/WakeAlarm.kt` | An alarm as the user sets it up (deck, `WakeMode`, label); `TEST_ALARM_ID` (onboarding's test ring) |
| `settings/AppSettingsRepository.kt` | Small app settings: whether onboarding is done, the "You're up!" weather and calendar switches |
| `morning/MorningInfo.kt` | "You're up!" extras: `WeatherToday`, `WeatherCondition`, `CalendarEvent`, the `WeatherSource` / `CalendarSource` interfaces, `MorningInfoSettings` |
| `wakeup/WakeAlarmRepository.kt` | Its repository interface |
| `wakeup/WakeSession.kt` | One morning (`WakeSession`, `WakeOutcome`: RINGING, UP, STOPPED_WITHOUT_CARD) and `WakeSessionRepository` |
| `wakeup/Streaks.kt` | The streak rules: `current`, `week` (`DayMark` per day), `cardsAnswered` |
| `wakeup/Progress.kt` | `DayRange` (a week or month) and the Progress tab's numbers: best streak, cards per day, average wake-up, mornings, learned, remembered |

## `core:alarm`: the alarm engine (Rule #1 lives here)

Nothing on the ring path may touch the network or the database. Alarms and the ring log are a JSON file in device-protected storage, readable before the first unlock after a reboot. `AlarmService` (used by the screens, never by the ring path) is the one place that also writes the database.

| File | What's in it |
|---|---|
| `commonMain/Alarm.kt` | The engine's small view of an alarm: id, time, repeat days |
| `commonMain/AlarmScheduler.kt` | The shared API: `schedule`, `cancel`, `onAlarmRang`, `rescheduleAll`, follow-ups (wake-up check); `RingOptions`; `PlatformAlarmClock`; `WakeUpScreenState` |
| `commonMain/DefaultAlarmScheduler.kt` | The scheduler: works out next ring times, logs every step |
| `commonMain/NextRingTime.kt` | Next ring time for an alarm, with repeat days and time zones |
| `commonMain/AlarmStore.kt`, `FileAlarmStore.kt` | The engine's copy of alarms plus the ring log, as one atomic JSON file |
| `commonMain/RingEvent.kt` | One ring log line (SCHEDULED, RANG, STOPPED, SKIPPED…) |
| `commonMain/RingingState.kt` | Which alarm is ringing right now (watched by the UI) |
| `commonMain/AlarmService.kt` | The one place the screens change alarms: save (engine first, then database), on/off, delete, sync the app's copy with the engine's, next ring time; `AlarmError`. Used by the alarm screens and onboarding |
| `androidMain/AndroidPlatformAlarmClock.kt` | `setAlarmClock()` with the alarm's extras |
| `androidMain/AlarmReceiver.kt` | Fires at ring time; skips wake-up-check rings while the phone is in use |
| `androidMain/AlarmRingingService.kt` | Foreground service: sound, vibration, full-screen notification, 15-minute timeout |
| `androidMain/AlarmSound.kt`, `AlarmVibration.kt` | Alarm-stream sound that gets louder (beeps as fallback); vibration |
| `androidMain/AlarmNotifications.kt` | The "ringing" notification channel and notification |
| `androidMain/SystemEventReceiver.kt` | Re-registers alarms after reboot, time or time zone change, app update |
| `androidMain/AlarmPermissions.kt` | What the phone allows (notifications, exact alarms, full screen, battery), where to fix it, and each phone maker's Autostart screen (`autostartSettings`) |
| `androidMain/AlarmIntents.kt` | Intent extras and the "show ringing screen" action |
| `androidMain/AlarmModule.kt` | Koin `alarmModule` (also `AlarmService`); device-protected file storage |
| `androidMain/AndroidManifest.xml` | Receivers, service, alarm permissions (and the one-tap battery prompt) |

## `core:database`: Room (credential-encrypted, never on the ring path)

| File | What's in it |
|---|---|
| `commonMain/SunupDatabase.kt` | The Room database and `buildSunupDatabase()` |
| `commonMain/RestoreWriter.kt` | Restore: writes decks, cards, progress, answers and mornings in one transaction; with `replace`, deletes the phone's own first, in the same transaction |
| `commonMain/entity/Entities.kt` | Tables: decks, notes, review_states, review_log, alarms, wake_sessions, duels (the duels this phone will play; version 4) (all with `updatedAt` / `deletedAt`) |
| `commonMain/duel/DuelCardJson.kt` / `DuelMappers.kt` | A duel's frozen cards and play as JSON (the same JSON the server keeps), refusing cards that can't be played; `LocalDuel` ↔ `DuelEntity` |
| `commonMain/dao/Daos.kt` | All DAOs; each has `changedSince` for the backup |
| `commonMain/mapper/Mappers.kt` | Entity ↔ domain model |
| `androidMain/DatabaseModule.kt` | Koin `databaseModule` (opened lazily) |
| `iosMain/IosDatabaseBuilder.kt` | iOS database location |
| `schemas/…/1.json`, `2.json`, `3.json` | Exported schemas. Version 2 added `game`, `isTrue`, `pairs` to notes; version 3 added `wake_sessions` (both auto-migrations). Changing an entity needs a new version and a migration |

## `core:data`: repository implementations

| File | What's in it |
|---|---|
| `RoomRepositories.kt` | Room-backed `Deck`, `Note`, `Review`, `WakeAlarm` and `WakeSession` repositories |
| `RoomLocalDuelRepository.kt` | The duels this phone will play: keeps what happened on the phone (started, played, sent) when the server's copy comes again; a started duel is never removed |
| `SafeLocal.kt` | Wraps database writes so failures become `DataError.Local` |
| `SampleDeckSeeder.kt` | The sample Spanish deck for the test bench: a card of every game |
| `GeoDeckSeeder.kt` | Builds a geography deck for a region from the map's country list |
| `DataStoreAppSettings.kt` | `AppSettingsRepository` on a DataStore file (`settings.preferences_pb`); `createSettingsDataStore` |
| `DataStoreBackupMarks.kt` | `BackupMarks` in the same file: when each person's last backup fully succeeded |
| `DataStoreBackupOwner.kt` | `BackupOwner` in the same file: which account this phone backs up to, kept across sign-out |
| `androidMain/SettingsStoreModule.android.kt` | Koin `settingsStoreModule`: the settings file in the app's files folder |
| `MetNorwayForecast.kt` | Reads MET Norway's Locationforecast JSON into `WeatherToday` (sky now, temperature, when rain starts today) |
| `androidMain/MetNorwayWeatherSource.kt` | Approximate location (last known, else a quick network fix) → MET Norway over HTTPS |
| `androidMain/AndroidCalendarSource.kt` | The next timed event later today from the phone's calendars |
| `androidMain/MorningInfoModule.android.kt` | Koin `morningInfoModule` (weather and calendar sources) |
| `androidMain/AndroidManifest.xml` | Internet, approximate location and calendar permissions |
| `DataModule.kt` | Koin `dataModule` (repositories, settings, seeders, `Clock`) |

## `core:design-system`: Sunup's look

| File | What's in it |
|---|---|
| `theme/SunupColors.kt` | Every color, including night/dawn/day, feedback and map colors |
| `theme/SunupTypography.kt` | Text styles (Nunito, passed in by `SunupTheme`) |
| `theme/SunupDimens.kt` | Spacing, shapes, sizes (touch targets, map circle sizes) |
| `theme/SunupTheme.kt` | `SunupTheme { }` and the `SunupTheme.colors / typography / spacing / shapes / sizes` accessors; loads Nunito and gives it to Material's text too |
| `composeResources/font/nunito.ttf` | Nunito from Google Fonts: the variable file, every weight in one. Licence (SIL OFL 1.1) in `core/design-system/NUNITO_OFL.txt` |
| `components/SunupButton.kt` | The chunky 3D button (Primary, Secondary, Danger for deleting) |
| `components/SunupSheet.kt` | `SunupSheet`: Sunup's panel from the bottom (handle, title, content; `close { }` slides it away first), and `SunupTextButton` for Cancel / Keep it |
| `components/SunupNavBar.kt` | The bottom bar (Alarm · Decks · Progress · Friends) with drawn icons; `NavBarItem.dot` for something waiting (a friend request) |
| `components/SunupFormParts.kt` | `SunupTopBar` (back + title), `SunupBackButton`, `SunupFieldLabel`, `SunupTextField` (labelled text box) |
| `components/SunupTimeParts.kt` | `SunupStepper` (hours or minutes with arrows and ticking digits), `SunupDayChip`, `SunupIconButton`, `SunupChevron`. Used by the alarm editor and onboarding |
| `components/SunupTimeSheet.kt` | `SunupTimeSheet`: the `SunupSheet` with an hour wheel and a minute wheel that opens when the time is tapped (mockup G1). Used by the alarm editor and onboarding |
| `components/SunupRaised.kt` | Any surface with the mockups' darker edge underneath (cards, chips, segments, the + button); tappable ones sink when pressed |
| `motion/SunupMotion.kt` | `reduceMotion()` (Android "Remove animations" / iOS "Reduce Motion", platform code in `androidMain` / `iosMain`), `Modifier.riseIn(index)` (slide up and fade in, staggered), `Modifier.wobbleWhenOn(on)` (squash and stretch when picked), `Modifier.bob()` (Pip floating), `Modifier.popIn(index)` (pop in from small, staggered) |
| `components/Pip.kt` | Pip the sun, with moods (today's drawing, used by every screen) |
| `components/pip/AnimatedPip.kt` | The new Pip, animated: `AnimatedPip(mood)`, `rememberPipState()` and `PipState.react(PipReaction)`; draws him as the Rive file stacks him; tapping him is a poke; holds still with reduced motion |
| `components/pip/PipMachine.kt` | `PipReaction`, and Pip's state machine as in the Rive file: a mood layer (sleepy, wake-up, awake, happy, with blends), a reaction layer that blends back out, the turning rays. Plain Kotlin, tested |
| `components/pip/PipTimeline.kt` | Keys, eases (hold, linear, cubic, Rive's elastic) and timelines (`PipClip`) |
| `components/pip/PipProp.kt` | Everything about Pip that moves, its value as drawn and its value with reduced motion |
| `components/pip/PipOutline.kt` | Rive points paths (sharp, rounded and smooth vertices) built into Compose paths |
| `components/pip/PipClips.kt`, `components/pip/PipOutlines.kt` | Pip's timelines and outlines from the Rive file. Built by `tools/pip/`; don't edit by hand |
| `components/SunupAvatar.kt` | `SunupAvatar`: a person's coloured circle with their first letter, or a person outline before there's an account |

## `core:sync`: Supabase (accounts, backup, friends)

The only module that knows Supabase. Never on the ring path: Koin creates it lazily, when the app's own screens ask for it (the app's root does, when it is first shown, for the backup), never from the alarm receivers, the alarm service or the ringing screen. Server side: `supabase/` and [SUPABASE.md](SUPABASE.md).

| File | What's in it |
|---|---|
| `build.gradle.kts` | Writes `GeneratedSupabaseConfig` (URL, publishable key) from `local.properties` into the build folder |
| `SupabaseSettings.kt` | `SupabaseSettings` (is this build configured?), `createSupabase`, `SupabaseHolder` |
| `SyncModule.kt` | Koin `syncModule`: `AccountRepository`, backup, restore, `FriendsRepository` and `SunriseSharing` are the Supabase ones, or the Unavailable ones without keys |
| `account/SupabaseAccountRepository.kt` | Email code sign-in, the profile row, username check, privacy, sign out, delete; keeps a copy of the profile with the session for offline starts |
| `account/ProfileRow.kt` | The `profiles` row and its mapping to `Profile` |
| `account/AccountErrors.kt` | `accountErrorFor` (Supabase's codes → `AccountError`), `linkError` (why a sign-in link didn't work), `accountState` |
| `account/UnavailableAccountRepository.kt` | For builds without Supabase keys: no account features, no network |
| `backup/BackupRows.kt` | One row class per backed-up table (the server's column names), the mappers from the Room rows, `BackupTables` (reads what changed), batches of 500 |
| `backup/SupabaseRestoreRepository.kt` | Restore: downloads every table page by page (by primary key), `summaryOf`, writes through `RestoreTarget`, rebuilds map decks, sets the backup mark and owner (after `adopt` when replacing); `thisPhone` counts the phone's own rows; `forget` for Start fresh and Keep this phone's (tested in `RestoreRunTest`) |
| `backup/RestoreTarget.kt` | Where restore writes (`RoomRestoreTarget` around `RestoreWriter`; a pretend one in tests) |
| `backup/UnavailableRestoreRepository.kt` | For builds without Supabase keys: nothing to restore |
| `backup/SupabaseBackupRepository.kt` | The backup's rules: one run at a time, table by table, the mark moves only when everything arrived; follows sign-in and sign-out; stops for a ringing alarm; waits for the choice when the account's backup is another phone's (`BackupOwner`, `ChoicePending`) (tested in `BackupRunTest`) |
| `backup/BackupServer.kt` | `BackupServer` and its Supabase side: waits until requests can carry the sign-in (`ServerReady`), then upserts, or removes deleted decks, cards and alarms |
| `backup/UnavailableBackupRepository.kt` | For builds without Supabase keys: no backup |
| `friends/FriendRows.kt` | The rows the friends functions answer (`PersonRow`, `FriendMorningRow`, `RequestRow`) and `SunriseRow`, with their mapping (unknown colour → Sun, unknown relation → NONE) |
| `friends/SupabaseFriendsRepository.kt` | Each call is one of the server's functions (`friends_this_morning`, `friend_requests_for_me`, `find_people`, `person_for_invite`, `send_friend_request`…), after the same "requests can carry the sign-in" wait as the backup |
| `friends/UnavailableFriendsRepository.kt` | For builds without Supabase keys: every call answers "not signed in" |
| `friends/SupabaseSunriseSharing.kt` | Sends the wake-up note (`sunrises`, one row per day): only once the phone was unlocked, signed in and sharing on; `catchUp` sends today's when the app opens. Never throws (tested in `SunriseSharingTest`) |
| `androidMain/AndroidManifest.xml` | The `INTERNET` permission |
| `duel/DuelRows.kt` | `my_duels`' rows (`DuelRow`, `PlayRow`) and `send_duel`'s answer, with their mapping (a row whose cards can't be read is left out) |
| `duel/SupabaseDuelRepository.kt` | Each call is one of the duel functions (`send_duel`, `my_duels`, `answer_duel`, `cancel_duel`, `record_duel_play`, `duel_received`, `send_gg`, `report_duel`, `set_always_accept`) |
| `duel/UnavailableDuelRepository.kt` | For builds without Supabase keys: no duels |
| `duel/SupabaseDuelSync.kt` | After a duel morning and when the app opens: sends plays not sent, brings accepted duels for today and tomorrow onto the phone (only with an alarm that day) and tells the server they arrived, removes withdrawn ones not started. Only once unlocked and signed in; never throws (tested in `DuelSyncTest`) |
| `supabase/migrations/*.sql` (repo root) | The database: `profiles` and `username_available`; the seven backup tables; a removed card's progress goes with it; friends (invite codes, requests, friendships, blocks, wake-up notes, and the functions for everything about other people); the morning duel (`duels`, `duel_plays`, `duel_auto_accept`, `reports`, and its functions); Row Level Security on all of them |
| `supabase/functions/delete-account/index.ts` (repo root) | The Edge Function behind "Delete my account" |

## `core:geo`: the country map

| File | What's in it |
|---|---|
| `composeResources/files/geo/countries.json` | The map file (outlines, names, continents, nearby countries). Built by `tools/geo/build_countries.py`; don't edit by hand |
| `GeoAtlas.kt` | `GeoShape` (one outline, hit test), `GeoAtlas` (all shapes, countries per region, what's under a tap), file parsing |
| `GeoAtlasSource.kt` | Loads the bundled map once and caches it |
| `MapProjection.kt` | Lon/lat ↔ screen, pinch/drag limits, zooming in on a country |
| `CountryMap.kt` | The interactive map composable: colors, tiny-country circles, labels, taps |

## `feature:account`: the optional Sunup account

| File | What's in it |
|---|---|
| `presentation/SignInViewModel.kt` / `SignInScreens.kt` | `SignInRoot`: what an account gives (M2), the email (K3), then "check your email": tap the link (now, `CONFIRM_BY_LINK`) or the 6-digit code (K4, later); `AccountFrame` (scrolling content, buttons at the bottom) |
| `presentation/ProfileSetupViewModel.kt` / `ProfileSetupScreen.kt` | `ProfileSetupRoot` (M3): name, @username checked while typing, avatar colour; also "Edit profile" |
| `presentation/YouViewModel.kt` / `YouScreen.kt` | `YouRoot` (M4): profile, streak and sunrises, the Backup card (K5), sign out, the delete panel (K6). `PrivacyViewModel` / `PrivacyRoot` (M6): who can reach me |
| `presentation/AccountText.kt` | Error and username-problem texts, avatar colours, `AccountMessage` (a problem) and `AccountNotice` (good news) |
| `presentation/BackupText.kt` | `backupUi`: the Backup card's texts for each state ("Last backup: 2 minutes ago") |
| `presentation/BackupGate.kt` | `BackupWhenOpenedOrLeft`: asks for a backup when the app is opened and when it is left; `BackupChoiceAfterSignIn` opens the choice after a later sign-in; `rememberBackupChoicePending` for the account button (all placed in `App.kt`) |
| `presentation/AccountModule.kt` | Koin `accountModule` |

## `feature:friends`: the Friends tab

| File | What's in it |
|---|---|
| `presentation/FriendsViewModel.kt` / `FriendsScreen.kt` | `FriendsRoot`: signed out (the example, M8), no profile, no friends yet (M9), the list (12): requests, this morning (order, lines, the crown), the friend's menu (Remove friend, Block) |
| `presentation/AddFriendViewModel.kt` / `AddFriendScreen.kt` | `AddFriendRoot` (M5): your invite code and Share invite link, the username search (0.4 s pause, from 3 characters), Add / Requested / Friends; a typed code opens the invite |
| `presentation/InviteViewModel.kt` / `InviteScreen.kt` | `InviteRoot`: whose code it is, Add / Not now; own code, unknown code, already friends, signed out |
| `presentation/ChallengeViewModel.kt` / `ChallengeScreen.kt` | `ChallengeRoot` (mockup 17, the duel only): pick a deck, the 3 cards, which alarm plays it, send (the phone keeps the cards) |
| `presentation/IncomingDuelViewModel.kt` / `IncomingDuelScreen.kt` | `IncomingDuelRoot` (mockup 18): the questions, Accept for tomorrow / Not tomorrow (Undo), Always accept, Block, Report |
| `presentation/DuelResultViewModel.kt` / `DuelResultScreen.kt` | `DuelResultRoot` (mockup 19): both scores, the month's lead, each card, Rematch tomorrow, Send GG |
| `presentation/DuelText.kt` | A card's question and answer as text, the result's headline, weekday names |
| `presentation/FriendsGate.kt` | `FriendsWhenOpened` (sends today's note and a duel's play, brings accepted duels onto the phone, when the app opens), `rememberFriendsDot` (the tab's dot: a request or a challenge) and `FriendRequestsSeen` (shared between the view models) |
| `presentation/FriendsText.kt` | Error texts, times ("06:41"), avatars with the up dot, the crown, cards, pill buttons, `FriendsMessage` |
| `presentation/ShareText.kt` (+ `androidMain`, `iosMain`) | `rememberShareText`: the phone's share sheet |
| `presentation/FriendsModule.kt` | Koin `friendsModule` |

## `feature:alarms`: Home, the alarm list and editor

Saving goes through `AlarmService` in `core:alarm`.

| File | What's in it |
|---|---|
| `presentation/HomeViewModel.kt` | Home state (`HomeAlarmUi`, `DeckProgressUi`, `WeekDayUi`, `HomeAccountUi` for the account button), actions, events: the alarm shown on the card, its deck's progress, streak and week from `Streaks`; the duel card (`duel`, read when Home is shown, signed in only) |
| `presentation/HomeDuel.kt` | `homeDuel`: a challenge to answer, else a duel result from today or yesterday |
| `presentation/HomeScreen.kt` | `HomeRoot` / `HomeScreen`: streak and cards chips, the alarm card with its switch and "All 3 ›", the floating New alarm button, deck card, This week, Preview button, the "On You're up!" weather and calendar switches |
| `presentation/MorningPermissions.kt` (+ `androidMain` / `iosMain`) | `rememberMorningPermissions()`: location and calendar allowed?, and the prompts |
| `presentation/AlarmScreenWarning.kt` (+ `androidMain` / `iosMain`) | `rememberAlarmScreenCheck()` and Home's "Your alarm can't open its screen" card: notifications or show-over-lock-screen off on Android, with the button to the setting |
| `presentation/AlarmListViewModel.kt` | List state (`AlarmItemUi`), actions, events; runs the sync when the list opens; ticks every minute for "Rings in…" |
| `presentation/AlarmListScreen.kt` | `AlarmListRoot` / `AlarmListScreen`: Back, title and +, next-alarm banner, alarm cards with switches, empty state, test bench link |
| `presentation/AlarmEditorViewModel.kt` | Editor state and actions: time, days, mode, deck, save, delete |
| `presentation/AlarmEditorScreen.kt` | `AlarmEditorRoot` / `AlarmEditorScreen`: time steppers and the time wheels (`SunupTimeSheet`), the Repeat card (switch and day chips, mockup J4), mode segments, deck list, Delete alarm and its confirm panel (`SunupSheet`) |
| `presentation/AlarmText.kt` | "Mon–Fri", "Rings in 8 h 19 min", mode names and hints |
| `presentation/AlarmErrors.kt` | Messages for `AlarmError` |
| `presentation/AlarmsModule.kt` | Koin `alarmsModule` (Home, list, editor) |

## `feature:decks`: making decks and cards

| File | What's in it |
|---|---|
| `domain/DeckImport.kt` | Import: `DeckImport.PROMPT` (what the user copies into their AI), `DeckImport.parse` (the AI's JSON → `ImportedDeck` with `CardDraft`s and `SkippedCard`s), `ImportError` |
| `domain/CardDraft.kt` | `CardDraft` (what a card form holds, one shape for every game), `CardProblem` (why it can't be saved), `CardDrafts.check` / `toNote` (form → card) |
| `presentation/DeckListViewModel.kt` / `DeckListScreen.kt` | The Decks tab (mockup D1): My decks with card counts and alarms, New deck; Browse packs with the map regions (add = load the region, remove = delete its deck) |
| `presentation/NewDeckScreen.kt` | New deck (D2): name, Language / Study / Trivia. ViewModel in the same file |
| `presentation/DeckDetailViewModel.kt` / `DeckDetailScreen.kt` | Deck detail (D3): card count, alarms using it, Add a card, filter by game, card rows (with "can't play yet"), the ⋯ panel (`DeckSheet`, mockup H1: rename, delete after asking). Also `GamePickerScreen` (D4) |
| `presentation/CardEditorViewModel.kt` / `CardEditorScreen.kt` | The card form for each game (E1–E5), new or editing; Save & add another, Done, Delete card |
| `presentation/ImportViewModel.kt` / `ImportScreen.kt` | Import a deck (D5): copy the prompt, paste or upload, preview with an editable name and skipped cards, create |
| `presentation/FilePicker.kt` (+ `androidMain` / `iosMain`) | `rememberTextFilePicker`: the system file picker for the .json file (Android's document picker; Apple's Files picker on iOS) |
| `presentation/DeckText.kt` | Game and deck-kind names, badges and colours, card summaries, `CardProblem` messages |
| `presentation/DecksModule.kt` | Koin `decksModule` |

## `feature:onboarding`: the first-run screens

| File | What's in it |
|---|---|
| `presentation/OnboardingNavigation.kt` | `OnboardingRoute` and `onboardingGraph()`: Welcome → Goal → Time → Promise → Permissions → Mode, one shared ViewModel on the graph's back stack entry; `RestoreRoute` / `restoreScreen()` and `continueOnboarding()` for restore (App.kt joins them with sign-in); `BackupChoiceRoute` / `backupChoiceScreen()` for "Which one do you want to keep?" |
| `presentation/OnboardingViewModel.kt` | `LearnGoal`, State / Actions / Events for the whole flow; the test alarm; finishing (adds the map pack, saves the first alarm with `AlarmService`, sets the onboarding flag) |
| `presentation/OnboardingScreens.kt` | The seven screens (mockups 1–4, C1, C2, with the motion of row Q, and All set, Q6); Welcome has "I already have an account" (M7) |
| `presentation/OnboardingMotion.kt` | `TypingBubble` (text types itself in), `SkyScene` (sky colour, stars, drifting clouds, a hill Pip rises from behind), `HoldButton` (press and hold, a ring fills) |
| `presentation/RestoreViewModel.kt` / `RestoreScreens.kt` | Restore (mockups L2, L3): find, restore, the permission checklist, alarms set again through `AlarmService`, Start fresh; `MapRebuilder`. `RestoreMode.REPLACE`: "Which one do you want to keep?" after a later sign-in (Use my backup swaps the alarms before `adopt`; Keep this phone's) |
| `presentation/OnboardingParts.kt` | `OnboardingFrame` (back + progress bar, scrolling body, buttons at the bottom), the animated Pip with a speech bubble, the progress bar (also the permissions meter), choice cards, ticks, pills |
| `presentation/PhonePermissions.kt` (+ `androidMain` / `iosMain`) | `rememberPhonePermissions()`: which permissions this phone needs, which are allowed, and how to ask (prompts and Settings screens on Android; nothing yet on iOS) |
| `presentation/OnboardingGate.kt` | `rememberOnboardingDone()`, which `App.kt` uses to pick the first screen |
| `presentation/OnboardingText.kt` | Day names, goal and mode texts, what Pip says to each goal, the rise-time sky's stages, "Your morning" steps |
| `presentation/OnboardingModule.kt` | Koin `onboardingModule` |

## `feature:progress`: the Progress tab

| File | What's in it |
|---|---|
| `presentation/ProgressViewModel.kt` | `ProgressState` (stats, `BarUi`, `MonthCellUi`, `MilestoneUi`), `Period`, actions; reads every morning and every answer |
| `presentation/ProgressScreen.kt` | `ProgressRoot` / `ProgressScreen`: Week/Month toggle, the streak card with Pip and two stat tiles, cards-per-morning bars, month grid with ‹ ›, the milestone list with progress bars (mockup I1) |
| `presentation/ProgressModule.kt` | Koin `progressModule` |

## `feature:wakeup`: the morning flow

| File | What's in it |
|---|---|
| `domain/WakeSessionPlanner.kt` | Picks this morning's cards: random, weighted toward due cards, per mode; geography plans; Preview all games; Quick math fallbacks; a duel's 3 cards as the silencing cards on a real alarm (`plan(alarm, withDuel)`), and picking 3 cards for a challenge (`DuelCardSource`) |
| `domain/DuelPlayTracker.kt` | A duel being played: right first time per card, the time from the first card to the last answer |
| `presentation/WakeUpState.kt` | MVI State, `CardUi` (Choice, Typing, Match, FindOnMap), Actions, Events; `PREVIEW_ALARM_ID`, `PREVIEW_ALARM_PREFIX` |
| `presentation/WakeUpViewModel.kt` | Answers, grading, saving reviews, stopping the alarm, the wake-up check, loading the map; plays `TEST_ALARM_ID` as Gentle; `preview:<alarm id>` as practice; writes this morning's `WakeSession` and the "Up at 07:03" streak line |
| `presentation/WakeUpScreen.kt` | `WakeUpRoot`, the phase switch, the card page, the wake-up check chip, "Still with me?", palettes |
| `presentation/WakeUpBonus.kt` | The bonus round screen (improvement A3, phase BONUS_OFFER): Pip floating, the cards waiting (`BonusItemUi`), Let's go / Not today |
| `presentation/WakeUpDone.kt` | "You're up!" (improvement A4 + mockup 8's tiles, phase DONE): confetti, Pip jumping in the sky, weather and next-event tiles, Correct / Cards / Streak tiles, This morning, Start my day |
| `presentation/WakeUpRinging.kt` | The ringing screen (mockup 6, phase RINGING): stars, Pip rising with pulsing rings, the message, "I'm up, let's go" |
| `presentation/WakeUpCards.kt` | Card pieces: prompt card, options, match grid, typing input, map areas, feedback panel |
| `presentation/WakeUpModule.kt` | Koin `wakeUpModule` (planner, ViewModel, map source) |

## `androidApp` and `shared`

| File | What's in it |
|---|---|
| `androidApp/.../SunupApplication.kt` | Starts Koin with every module (also runs before first unlock) |
| `androidApp/.../MainActivity.kt` | Shows `App()`; opens the ringing screen while an alarm rings, and for Home's preview; hands the sign-in email's link (`sunup://login`) to the account and a friend's invite (`sunup://invite/…`) to `PendingInvite` |
| `androidApp/.../alarm/AlarmRingingActivity.kt` | Shows `WakeUpRoot` over the lock screen; also opens Preview all games and Home's preview of one alarm |
| `androidApp/.../alarm/AlarmTestBench.kt` | Temporary debug panel: the Pip playground, permissions, sample decks, modes, test alarms, ring log |
| `androidApp/.../alarm/PipPlayground.kt` | Temporary: the new animated Pip with buttons for each mood and reaction, to compare with the Rive preview |
| `androidApp/src/main/AndroidManifest.xml` | Activities; `MainActivity` also opens for `sunup://login` (the sign-in link) and `sunup://invite` (a friend's invite); Android's own app backup off (`res/xml/data_extraction_rules.xml`) |
| `shared/.../App.kt` | Root composable and navigation: onboarding on first run (otherwise Home), the Alarm (Home), Decks, Progress and Friends tabs with the bottom bar (the Friends tab's dot), an invite link opening the invite screen, every inner screen, the test bench. `from(entry)`: a screen that's no longer in front ignores taps (no double opens). `tabEnter` / `tabExit`: tab to tab is a 120 ms fade, not the page slide |
| `shared/.../MainViewController.kt` | iOS entry into Compose: the app, with the morning flow on top when one is open (its own ViewModel store per morning) |
| `shared/src/iosMain/.../ios/IosApp.kt` | `startSunup(alarmKit, sound)`: iOS Koin (engine, database, settings, the features), then registers every alarm with AlarmKit again; `openLink` for the sign-in email's link and friends' invites |
| `shared/src/iosMain/.../ios/AlarmKitBridge.kt` | The Swift-facing interface to AlarmKit (plain types) |
| `shared/src/iosMain/.../ios/IosPlatformAlarmClock.kt` | The engine's `PlatformAlarmClock` on iOS: one-off and weekly alarms, and the "stop follow-ups": five set ahead, 3 minutes apart; set again from now on every dismissal (30 seconds apart after Stop, 3 minutes after "Wake up with Pip") |
| `shared/src/iosMain/.../ios/IosMorning.kt` | Which morning is open (from "Wake up with Pip" or Home's preview); starts Sunup's own sound for a real alarm; once the card is answered, stops it and cancels the stop follow-ups; `stopped` and `wakingUp` set the follow-ups again when Apple's Stop or "Wake up with Pip" is used |
| `shared/src/iosMain/.../ios/MorningSoundBridge.kt` | The Swift-facing interface to Sunup's own alarm sound (start, stop) |
| `shared/src/iosMain/.../ios/IosStorage.kt` | `IosStateFile` (the engine's JSON file, written atomically) and the app's folders |
| `core:data/iosMain/IosWeatherSource.kt` | Weather on iOS: approximate location (Core Location), then MET Norway over `NSURLSession`; parsed by `MetNorwayForecast` like Android |
| `core:data/iosMain/IosCalendarSource.kt` | Next timed event today on iOS (EventKit) |
| `core:data/iosMain/MorningInfoModule.ios.kt` | iOS `morningInfoModule` (the two above) |
| `feature:alarms:presentation/iosMain/MorningPermissions.ios.kt` | Apple's location and calendar prompts behind Home's "On You're up!" switches |
| `core:alarm/iosMain/IosAlarmAuthorization.kt` | AlarmKit allowed? / ask: filled in at start-up, read by onboarding |
| `iosApp/iosApp/iOSApp.swift` | `SunupStartup.run()` (calls `startSunup` once with the AlarmKit bridge and the sound player), then shows Compose; `onOpenURL` passes `sunup://` links on (sign-in and invites; the `sunup` scheme is in `Info.plist`) |
| `iosApp/iosApp/StopAlarmIntent.swift` | The App Intent behind Apple's Stop: tells Kotlin, which sets the alarm to come back 30 seconds from now |
| `iosApp/iosApp/MorningSoundPlayer.swift` | Sunup's own alarm sound after "Wake up with Pip": a chime made in code, heard in silent mode, soft to loud, rings again when Sunup comes back on screen; keeps the phone's volume up while it rings (hidden `MPVolumeView` slider) and puts it back after |
| `iosApp/iosApp/AlarmKitBridgeImpl.swift` | AlarmKit in Swift: authorization, fixed and weekly schedules, Apple's alarm screen with "Wake up with Pip", stable UUIDs from Sunup's ids |
| `iosApp/iosApp/OpenMorningIntent.swift` | The App Intent behind "Wake up with Pip": opens Sunup on that alarm's card |
| `iosApp/iosApp/Info.plist` | `NSAlarmKitUsageDescription`. Deployment target iOS 26 (AlarmKit) |

## Key flows

**First run**: `App.kt` → `rememberOnboardingDone()` (DataStore) → false: `onboardingGraph` → the mode screen's "Set my alarm" → `OnboardingViewModel.finish`: `GeoDeckSeeder` (geography) → `AlarmService.save` → `AppSettingsRepository.setOnboardingDone` → `App.kt` opens Home (or the Decks tab). The test alarm: `AlarmScheduler.scheduleFollowUp(TEST_ALARM_ID, now + 10 s)`.

**Streaks**: `WakeUpViewModel` saves a `WakeSession` when the morning screen opens (RINGING), marks it UP when the last silencing card is answered (or STOPPED_WITHOUT_CARD on Emergency stop), and counts bonus cards → `WakeSessionRepository` → `HomeViewModel` reads them all and asks `Streaks` for the streak and the week.

**Setting an alarm**: `AlarmEditorViewModel` → `AlarmService.save` → `AlarmScheduler.schedule` (engine store + `setAlarmClock`) → then `WakeAlarmRepository.save` (database). Opening the list runs `AlarmService.syncWithEngine`.

**Importing a deck**: Decks tab → `ImportScreen` (copy `DeckImport.PROMPT`) → user's AI → paste or file → `DeckImport.parse` → preview → `DeckRepository.saveDeck` + `CardDrafts.toNote` + `NoteRepository.saveNote` per card → the new deck opens.

**Making a card**: Decks tab → `DeckDetailScreen` → `GamePickerScreen` → `CardEditorScreen` → `CardDrafts.toNote` → `NoteRepository.saveNote` (creates its review state). The deck detail and the morning planner read it back through `NoteRepository`.

**Alarm rings**: `DefaultAlarmScheduler.schedule` → `AndroidPlatformAlarmClock` (`setAlarmClock`) → at ring time `AlarmReceiver` → `AlarmRingingService` (sound first) → full-screen notification → `AlarmRingingActivity` → `WakeUpRoot`. After a reboot: `SystemEventReceiver` → `rescheduleAll`.

**Morning flow**: `WakeUpViewModel` asks `WakeSessionPlanner.plan(alarm, withDuel)` → cards built by `CardBuilder` (games chosen with `GameEligibility`) → shown as `CardUi` in `WakeUpScreen` / `WakeUpCards` → answers graded in the ViewModel → `SpacedRepetition.review` → saved through `ReviewRepository`. The last silencing card stops the alarm and starts the wake-up check (`AlarmScheduler.scheduleFollowUp`).

**Friends**: Friends tab → `FriendsViewModel` → `FriendsRepository.overview(today)` → `SupabaseFriendsRepository` → the functions `friends_this_morning` and `friend_requests_for_me`. A wake-up note: `WakeUpViewModel.markUp` → `SunriseSharing.shareMorning` (lazy, after the alarm stopped) → `sunrises`; again on opening the app through `FriendsWhenOpened` → `catchUp`. An invite link: `MainActivity` / `IosApp.openLink` → `PendingInvite` → `App.kt` opens `InviteRoute`.

**Duel**: Challenge → `DuelCardSource.pick` (the morning planner) → `DuelRepository.send` → the phone's copy (`LocalDuelRepository`, Room table `duels`). The friend: Friends tab / Home → `IncomingDuelViewModel` → `answer` → their phone's copy. The morning: `WakeSessionPlanner.plan(alarm, withDuel)` → `waitingOn(today)` → the duel's cards as silencing cards → `WakeUpViewModel` (`DuelPlayTracker`) → `savePlay` → `DuelSync.afterMorning` → `record_duel_play`. The result: `DuelResultViewModel` → `my_duels` → `DuelScore`.

**Geography data**: Natural Earth GeoJSON → `tools/geo/build_countries.py` → `countries.json` → `BundledGeoAtlasSource` → `GeoAtlas`. Decks: test bench → `GeoAtlas.countries(region)` → `GeoDeckSeeder` (one note per country, neighbours as wrong answers).

## Where to look for common changes

| To change… | Open |
|---|---|
| How or when an alarm rings | `core:alarm` (ring path: Receiver → Service). Read Rule #1 in `CLAUDE.md` first |
| Which cards appear in the morning, counts per mode | `WakeSessionPlanner.kt`, then `docs/HOW_IT_WORKS.md` |
| When a card comes back | `SpacedRepetition.kt` |
| Which games a note can use, the level-up path | `GameEligibility.kt` |
| Wrong options in a game | `CardBuilder.kt` |
| A screen in the morning flow | `WakeUpScreen.kt` / `WakeUpCards.kt` (+ State and ViewModel for behaviour) |
| Colors, text sizes, spacing | `core:design-system/theme/*` (feature code never uses raw hex or dp) |
| The 3D look or an animation | `SunupRaised.kt`, `motion/SunupMotion.kt`; check `reduceMotion()` in anything that moves |
| The animated Pip's look or motion | Change the Rive file in `design/rive/pip`, run the `tools/pip/` scripts; the state machine is `PipMachine.kt` |
| The map's look or touch handling | `CountryMap.kt`, `MapProjection.kt` |
| Map data (names, regions, neighbours) | `tools/geo/build_countries.py`, then rebuild `countries.json` |
| Database tables | `Entities.kt`, `Daos.kt`, `Mappers.kt`, then a schema version and migration |
| Home, or how streaks count | `HomeViewModel.kt` / `HomeScreen.kt`; rules in `core:domain`'s `Streaks.kt`, then `docs/HOW_IT_WORKS.md` |
| The alarm list or editor | `feature:alarms` (saving and syncing: `core:alarm`'s `AlarmService.kt`) |
| The first-run screens or the permission checklist | `feature:onboarding` (Android checks: `PhonePermissions.android.kt`, `AlarmPermissions.kt`) |
| The deck screens or a card form | `feature:decks` (form rules: `CardDraft.kt`) |
| Friends: who's found, requests, blocks, what friends see | `supabase/migrations/20261123000002_friends.sql` (the rules live in its functions), then `feature:friends` and `docs/HOW_IT_WORKS.md` |
| Screens and navigation between them | `shared/.../App.kt` |
| Test tools on the phone | `AlarmTestBench.kt` (opened from the alarm list) |
| A version or library | `gradle/libs.versions.toml` |

**Adding a new game** touches: `Game.kt` → `Note.kt` (which fields it uses; a database version if it needs new ones) → `CardContent` + a builder in `CardBuilder.kt` (and `build()`) → `GameEligibility.CARD_GAMES` → `WakeUpState.kt` (`CardUi`) → `WakeUpViewModel.kt` (`toUi`, answer handling, grade) → `WakeUpCards.kt` / `WakeUpScreen.kt` (UI) → tests in `core:domain` and `feature:wakeup:domain` → `docs/HOW_IT_WORKS.md` (games table, which game when, grading).

**Adding a new module**: see the checklist under "How modules are wired".

## Tests

Each module's tests sit in its `src/commonTest`: alarm scheduling and the store (`core:alarm`), mappers (`core:database`), spaced repetition, eligibility, card building, answer checking and streaks and progress (`core:domain`), the forecast reader (`core:data`), map parsing and projection (`core:geo`), the morning planner (`feature:wakeup:domain`), the alarm service (`core:alarm`), alarm list text (`feature:alarms:presentation`), invite links (`core:domain`), the friends rows and wake-up notes (`core:sync`), the Friends tab, Add a friend and invites (`feature:friends:presentation`), the animated Pip's timelines and state machine (`core:design-system`). All run with `./gradlew testAndroidHostTest`.
