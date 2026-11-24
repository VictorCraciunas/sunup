# Sunup roadmap

One codebase, released step by step. The MVP is the first public release, not a throwaway.

## M0 · Foundation
- [x] Project from the JetBrains KMP wizard (Android + iOS, shared Compose UI)
- [x] `build-logic` convention plugins and a cleaned-up version catalog
- [x] minSdk 26, Java 17, iOS bundle ID `dev.victorc.sunup`
- [x] `:core:domain` with `Result` / `DataError` and tests
- [x] `:core:design-system` with tokens from the mockups and `SunupButton`
- [x] `CLAUDE.md`, this roadmap, PRD copied into `docs/`
- [ ] Check the iOS build on the Mac
- [x] (untested) Nunito font in composeResources (Google Fonts' variable file, every weight in one), used by every text style
- [ ] CI on GitHub Actions, with a macOS runner for the iOS build

## M1 · Android alarm engine
Ticked once it has worked on a real phone (see the test results below); the rest is written but not checked on a phone yet.
- [x] `:core:alarm` with the shared `AlarmScheduler` interface and `NextRingTime` (weekdays, daylight saving)
- [x] `setAlarmClock()` scheduling, `USE_EXACT_ALARM` (Android 13+)
- [x] Foreground service (`systemExempted`) that starts the sound first. Not checked yet: the soft-to-loud ramp heard all the way, the beep fallback
- [x] Full-screen ringing screen over the lock screen. Not checked yet: ringing as a notification without that permission
- [x] Home warns when a ringing alarm can't open its screen (notifications off, or show over lock screen not allowed), with a button to the setting. Found on a phone: with notifications off the alarm rang with no screen
- [x] For now, no notifications means no alarm (Android): saving or switching one on fails, and an alarm already set stays silent (ring log: "notifications off: not rung"). Decided 2026-11-23: an alarm with no screen was a bad experience. Revisit with a ringing screen that doesn't need notifications ("Display over other apps")
- [ ] Reschedule after reboot, time or time zone change, and app update; a one-off alarm missed while the phone was off is turned off
- [ ] Direct boot: alarms and the ring log live in device-protected storage (one card for the ringing screen comes in M3)
- [x] Ring log of scheduled vs. actual ring time, shown in the temporary Alarm test bench
- [ ] Real-device test matrix (Xiaomi, Samsung): reboot, app killed, Doze, silent, Do Not Disturb
- [ ] Later: ring right away after a reboot if an alarm was missed in the last few minutes

### Device test results
| Date | Phone | Test | Result |
|---|---|---|---|
| 2026-11-11 | Samsung | Locked, app swiped away, 2 runs | ✅ Rang 0.1 s and 1.3 s late, ringing screen shown (battery not unrestricted) |
| 2026-11-11 | Samsung | Locked, app swiped away, with the M2 build | ✅ Rang and showed the ringing screen |
| | Samsung | Silent mode / Do Not Disturb | not yet |
| | Samsung | Reboot, left locked | not yet |
| | Samsung | Overnight | not yet |
| | Xiaomi | All of the above | not yet |

## M2 · Data and logic
- [x] Domain models in `:core:domain`: Deck, Note (Word / Question), ReviewState, ReviewRecord, Game, WakeAlarm
- [x] `:core:database` (Room KMP) with entities, DAOs and mappers; `sunup.room` convention plugin; schema exported to `core/database/schemas`
- [x] Spaced repetition: ladder 1 → 3 → 8 → 21 → 45 → 90 days, exam dates, level-up path, with tests
- [x] Forgiving answer checking (case, punctuation, articles, accents, small typos), with tests
- [x] Which games each note can play, and which can stop the alarm, with tests
- [x] Repositories: added with the first feature that uses them (M3 part 1, `:core:data`)
- [x] Streaks: built in M4 (see there)
- [ ] Built-in pack format and loading: waiting on the built-in pack decision

## M3 · Morning flow
- [x] Part 1: repositories (`:core:data`), card builder, wake session planner, sample Spanish deck
- [x] Part 1: silencing card → bonus offer → bonus round → "You're up!", brightening from night to day; Pip drawn in Compose
- [x] Part 1: Gentle (1 card), Normal (1 card + bonus), Heavy sleeper (3 cards); emergency stop
- [x] Part 1: games Pick the meaning, True or false, Quick math (fallback when nothing is learned yet)
- [x] Wrong-answer shake, right-answer bounce, result panel slides up
- [x] Part 2: 60 s wake-up check after the alarm stops, Normal and Heavy sleeper. Every touch pushes a soft follow-up alarm 60 s ahead. When it fires: soft ring and "Still with me?". "Start my day" ends it.
- [x] Part 2 fix: leaving Sunup no longer ends the check. When the check fires, if the user is busy in another app (screen on, unlocked) it looks again a minute later, for up to 5 minutes; screen off or locked rings. A re-ring after Sunup was swiped away shows "Still with me?", not a new card. Cancels and skips are in the ring log.
- [ ] Later: count phone movement (accelerometer) as activity, not only touches
- [ ] Later: a check that survives tapping "Start my day" and going back to bed
- [x] Part 3: Fill the gap (pick the missing word in the example sentence), Type it (forgiving check, accent keys, Show answer), Match pairs (4 words, each reviewed). Bonus cards follow the level-up path; silencing mixes Pick and True or false. A deck needs 4+ notes before alarms use it. Test bench: Preview all games.
- [x] Part 4: geography, Find on the map. `:core:geo` (map file loader, projection, pinch/drag/tap map), built-in region decks (Europe, Africa, Asia, North and Central America, South America, Oceania, World), map file from Natural Earth via `tools/geo/build_countries.py`. Test bench: region picker, Load geography deck, deck for test alarms.
- [x] Part 5: Name the country. One country highlighted and zoomed in on, pick its name from 4, the wrong ones being its neighbours (from the map file's nearby list). New countries are named, known ones are found.
- [ ] Later: Build the sentence → Listen & pick → Say it (Plus)
- [x] Ringing screen (mockup 6) before the first card: day and time, Pip rising from behind a hill and wiggling, rays turning, rings pulsing, twinkling stars, sound bars, "I'm up, let's go" (no snooze). Pip can turn its rays (`rayTurn`); `typography.clockHero`
- [x] ~~A2 wake-up check screen~~: built, then dropped (one screen too many); the check stays a chip
- [x] A3 bonus round screen (dawn, the cards waiting with NEW CARD / PRACTICE, Let's go / Not today) and A4 "You're up!" (confetti, Pip jumping in a bright sky, 07:03 · day N, Correct / Cards / Streak tiles with +1, This morning). Not built: A3's "+1 bonus sun for Pip's sky", A4's Share
- [x] A4 weather and next-event tiles, switched on from Home (location and calendar asked only then). Weather: MET Norway (free, credit shown) for the approximate location, fetched after the alarm stops; calendar read on the phone. iOS: see M5
- [ ] More motion: Pip rising between screens, new-card pop, haptics

## M4 · The rest of the app
- [x] Onboarding and permissions: `:feature:onboarding`. Welcome → what to learn (World geography with a region, My own cards, Quick math) → rise time and days → promise → permission checklist (mockup C1: notifications, exact alarms, lock screen, battery, Autostart on the phones that have it, test alarm in 10 s) → wake-up mode (C2) → saves the first alarm. Shown once (DataStore flag). `AlarmService` moved to `core:alarm` so onboarding can save alarms without depending on the alarms feature; the time stepper and day chips moved to the design system.
- [x] Alarm list and editor: `:feature:alarms`. List with switches and "Rings in…", editor with time, days, mode, deck, delete. Saves to the engine first, then the database; the list syncs one-off alarms that rang. The app now opens on the list; the test bench is behind a link. Mockup look: raised cards, chips and + button (`SunupRaised`), cards and sections rise in, ticking time digits, chips wobble when picked; all off with "Remove animations".
- [ ] Later in the editor: pre-alarm, sound, label (not built yet, so not shown)
- [x] (untested) iOS: Koin is started on iOS by `startSunup` (M5)
- [x] Home (original mockup): the Alarm tab's start screen. Streak and cards-answered chips, next-alarm card with a switch (opens the alarm list), the deck's progress (cards learned), this week's sunrises, Preview tomorrow's wake-up. The alarm list is now an inner screen with Back. Progress tab and the weather and calendar switches came later. Not built: Friends tab, Share, Pip's sky
- [x] Decks part 1: cards with one game each (database version 2: `game`, `isTrue`, `pairs`; old notes became Pick from 4), random morning cards weighted toward due ones, any card stops the alarm, True or false plays the user's statement, Match pairs holds its own pairs, Fill the gap uses [brackets], accent keys from the deck's letters, articles dropped for any language. Sample deck has every game.
- [x] Decks part 2: `:feature:decks`. Bottom bar (Alarm · Decks), My decks / Browse packs (map regions added and removed here), New deck, Deck detail with filter and settings (rename, delete), game picker, card forms for the five games (new and edit, Save & add another, delete). Import came in part 3. Free deck limit: 5 of your own decks (built-in packs don't count, `DeckLimits`). Exam date: dropped.
- [x] Decks part 3: Import a deck with your own AI (mockup D5). Import button on the Decks tab, the prompt to copy (five games + a full English example), paste or upload a .json file (Android), forgiving importer (chat text, fences, curly quotes, other field and game names, guessed games), preview with editable name and skipped cards, create. iOS file upload: see M5.
- [x] Streaks: one record per morning (`wake_sessions`, database version 3), written by the morning screen. A sunrise adds 1, a missed alarm (Emergency stop or left ringing) resets, days without an alarm are skipped; today can't break it. Shown on Home and "You're up!". Not yet: streak freezes, milestones

- [x] Progress tab (mockup 11): `:feature:progress`. Week/Month toggle; Streak, Learned (new cards right for the first time), Remembered (cards that came back, right first time); cards per morning with the average wake-up; the month's sunrises with ‹ › to earlier months; milestones (7-day and 30-day best streak, 100 cards). Not built: Pip's tip, Friends tab

## M5 · iOS
Written without a Mac, then built on one on 2026-11-21: it compiles (after three small fixes) and an alarm rings with Apple's screen. "(untested)" items still need checking on an iPhone.
- [x] (untested) The app starts on iOS: `startSunup` with Koin, the engine's file, the database, settings; the morning flow shown over the app
- [x] (untested) AlarmKit in Swift behind `AlarmScheduler` (`AlarmKitBridgeImpl.swift` via `IosPlatformAlarmClock`): one-off and weekly alarms, "Wake up with Pip" opens the card (`OpenMorningIntent`)
- [x] (untested) Follow-up alarms until the card is answered: back 30 seconds after Stop, 3 minutes after "Wake up with Pip" (`StopAlarmIntent`, `OpenMorningIntent`); five scheduled up front as a safety net
- [x] (untested) Sunup's own alarm sound after "Wake up with Pip" (Apple's stops there), until the card is answered
- [x] (untested) Onboarding asks for AlarmKit
- [x] On the Mac: the Xcode project builds and runs (iOS 26 deployment target)
- [x] (untested) Weather (Core Location + MET Norway) and next event (EventKit) on iOS
- [x] (untested) File upload for Import on iOS (Files picker)
- [ ] Test "starts soft, gets louder" (AlarmKit may only use the ringer volume)
- [ ] Testing on a real iPhone (iOS 26+)

## M6 · Release prep
- [ ] Crash reports with Sentry and analytics with PostHog (see decisions); neither may delay the ring
- [ ] Privacy policy and store listings
- [ ] Closed testing

## After the MVP
Planned 2026-11-21. Each milestone gets its own branch, a short design note first, and mockups where the canvas has none yet. Rule #1 holds in all of them: backup, Plus and friends never sit on the path from "alarm scheduled" to "alarm rings", and the morning never waits on the network.

### M7 · Accounts and backup (Supabase, v1.1)
"Don't lose my decks and streak when I change phones." One device per person; no live sync between phones.
Decided 2026-11-22: a normal account with a profile (mockup row M), not backup only; email code first, Apple and Google once the paid Apple Developer account exists; a username is required. Design and plans: `docs/superpowers/`. Work happens on `supabase-integration` (a branch per feature off it), merged into `main` when everything works. Server setup: [docs/SUPABASE.md](docs/SUPABASE.md).
- [x] Supabase project created (2026-11-22, Free plan, West EU)
- [x] `supabase-kt` in a new `:core:sync` module, keys from `local.properties`
- [x] Sign in by email; profile with name, @username and avatar colour; You; who can reach me; sign out (mockups M1 to M4, M6, K3, K4). Tested by the user on 2026-11-22 with the link; the 6-digit code page is built but not tried yet
- [ ] Apple and Google sign-in (needs the paid Apple Developer account and Google's keys)
- [x] For now, sign in by tapping the link in Supabase's built-in email (`sunup://login` opens the app; `CONFIRM_BY_LINK` in `SignInViewModel.kt`). Only the Supabase organization's own email addresses receive it, about 2 emails an hour
- [ ] Before real users: a domain and an email sender (for example Resend), the code in the email texts, then `CONFIRM_BY_LINK = false` (the 6-digit code page is built; commit 728ce71 is the code-only version). Since June 2026 a Free Supabase project can't change its email texts without its own sender; details in `docs/SUPABASE.md`, sections 3 and 5
- [x] Tables mirroring Room's (decks, cards, card progress, answers, mornings, alarms, the "You're up!" switches), each row with the user's id; row-level security so people only see their own rows (`supabase/migrations/20261122000002_backup.sql`)
- [x] Back up rows changed since the last upload (`updatedAt`; a deck, card or alarm deleted on the phone is removed from the account, decided 2026-11-23: one phone per person), when the app is opened and when it is left, never while an alarm rings; the Backup card on You (mockup K5's states). Not yet: a background job (Android WorkManager, iOS background task), so that a morning answered from the alarm screen and changes made just before leaving are sent without opening the app again
- [x] Restore on a new phone: sign in, download, then set every alarm again through `AlarmService.save`
- [x] "I already have an account" on onboarding's welcome screen (M7), then restore (L2, L3): downloads the backup, writes it all or nothing, rebuilds map decks, asks for permissions, then sets every alarm again through `AlarmService.save`; Start fresh deletes the old backup after asking. Not yet: hide "I already have an account" in builds without Supabase keys
- [x] (untested) Delete my account (the `delete-account` Edge Function deletes the user and, by cascade, their rows; required by both stores)
- [ ] Privacy policy updated for accounts
- [ ] Later in v1.1: Anki and CSV import, through the same importer as Import with your own AI

### M8 · Sunup Plus (mockup 13)
The alarm and the morning are never paywalled; upgrade prompts only in calm moments, never in the morning.
- [ ] RevenueCat on both stores (moved here from M6), its "bought Plus" webhook into Supabase through an Edge Function
- [ ] The Plus screen (mockup 13) and the calm-moment prompts (6th deck, after a 7-day streak)
- [ ] What Plus unlocks: unlimited decks (free stays at 5), more bonus cards, streak freezes, and the three Plus games
- [ ] The Plus games: Build the sentence, Listen & pick (native voice), Say it (speech recognition, with "Can't speak now")
- [ ] Decide the prices to test (PRD: €2.99/month, €19.99/year, €39.99 lifetime, 7-day trial)

### M9 · Friends and 1v1 (mockups 12, 17, 18, 19, v1.3)
Needs M7's accounts. Build order from the PRD: sending cards first, to see if people want it.
- [x] Friends part 1 (mockups 12, M5), built 2026-11-23 on `friends-list`, not tested yet: the fourth tab; add by username, invite code or invite link (`sunup://invite/SUN-…` until there's a domain); accept, decline, cancel; who woke up this morning (time and streak, the crown); remove and block; the tab's dot for a waiting request; wake-up notes sent after the morning ends (or when the app opens). Plan: `docs/superpowers/plans/2026-11-23-friends-1-friends-list.md`
- [x] The Friends tab before there are friends: without an account, an example list and Make an account / Sign in (mockup M8); with an account but no friends yet, Share invite link and Find by username (mockup M9). Built with part 1, not tested yet
- No live "online" status, on purpose: it needs a constant connection and adds nothing to an alarm app. Friends only see when someone woke up: one small note sent when a morning ends, with "Share my sunrises with friends" to turn it off (mockup M6)
- [x] Morning duel (mockups 17 duel only, 18, 19), built 2026-11-24 on `friends-duel`, not tested yet: challenge with 3 cards from a deck or map pack, accept / Not tomorrow / Always accept / Block / Report, the duel's cards stop both alarms the next morning, score and time, the result with the month's lead, Rematch, Send GG; a card on Home. Not built: Share. Plan: `docs/superpowers/plans/2026-11-24-friends-2-duel.md`

#### Nice to have (decided 2026-11-24: not planned for now)
- [ ] Wake a friend up (mockup 17): Quiz them (cards to learn) and Surprise (one fun card)
- [ ] Cards from a friend (mockup 18): accepted the night before (questions visible, answers hidden), "always accept from", silent decline, block and report on every card. Most of this already exists for the duel
- [ ] Friend cards download the night before and play offline in the morning, like the rest (done for the duel)
- [ ] Push to friends' phones: FCM on Android, APNs on iOS, sent from an Edge Function. Until then a challenge or request is seen when the friend opens Sunup
- [ ] Cheer and Send a sun (mockup 12)
- [ ] Invite links on a real domain (they open the store when Sunup isn't installed), with the email sender
- [ ] Share on the duel result (mockup 19)

### M10 · Squads (mockup 16, v1.4)
- [ ] Study squads: a shared card pool with authors and upvotes, the same cards for everyone each morning on their own alarm time
- [ ] Soft squad streak: holds while most members wake up (e.g. 4 of 5)
- [ ] Owner approves or removes cards; members flag wrong ones. Free: up to 5 members

### M11 · Pip extras (mockups B1, B2, B3, C4)
No backend needed, so any of these can come earlier if wanted.
- [ ] Evening tuck-in (B1): tomorrow's card at bedtime, with a reminder
- [ ] Pip's sky (B2): every sunrise adds something to the sky; a missed morning leaves a gap, nothing resets
- [ ] Widgets (B3): next alarm, tonight's card, the streak (Android widget, iOS widget in Swift)
- [ ] Alarm editor extras (C4): pre-alarm, alarm sound, label
- [ ] Decide: on iPhone, open "Wake up with Pip" straight on the card (mockups 14 and 15) instead of Sunup's ringing screen

Dropped: the AI deck generator (mockup 10) and "Fill in", replaced by Import with your own AI (see decisions).

## Decisions since the PRD
- **Cards, not notes (M4, replaces the level-up path):** each card has **one game**, picked by the user when making it (Pick from 4, True or false, Type it, Fill the gap, Match pairs, Map). No mastery levels. Every morning Sunup picks **random cards** from the deck, never twice in one morning; a hidden rule makes cards you got wrong a bit more likely to come up. Any card can stop the alarm, whatever its game. Pick from 4: the user may write 3 wrong answers; empty ones are borrowed from other cards in the deck. This changes the M2/M3 learning code (levels, `GameEligibility`, the planner) when the deck screens are built.
- **No "test both ways":** cards are always asked as written; to practise the other direction, make a second card. (The old `bothDirections` column stays, unused.)
- **Decks don't ask for a language.** Accent keys come from the special letters in the deck's own cards; a leading article (el, la, le, der, the…) is ignored for any known language. Language only matters later for the Plus speaking/listening games.
- **Import with your own AI, instead of a Sunup AI generator:** "Import deck" shows a ready prompt to copy into ChatGPT or Claude; the AI answers with the deck as JSON; the user pastes it (or uploads the .json file), sees a preview, and creates the deck. Free, no server, no AI cost. The same importer can read CSV and Anki later. Mockup 10 (AI generator) and "Fill in" (v1.2) are dropped.
- **Onboarding matches today's app (M4):** no "I already have an account" (no accounts yet); the goal choices are World geography, My own cards and Quick math (no language or fun-facts packs exist; import is with your own AI, not Anki/Quizlet/CSV); no "cards each morning" (the wake-up mode decides); the promise lists only what's built (no ads, one card stops the alarm, the wake-up check). The permission screen adds "Show over lock screen" (needed on Android 14+). The test bench stays, debug only, until before release.
- **Weather from MET Norway (M4):** free, no key, commercial use allowed with the credit "Weather data from MET Norway" (check their terms again before release, and add a contact URL to the User-Agent). Open-Meteo's free tier is non-commercial only. Location: the phone's approximate location, rounded to ~1 km; only that is sent.
- **Free limit = number of decks:** free users can have **5 decks** (for now; revisit later), however they're made; built-in packs don't count; Plus means unlimited decks. Enforced on the Decks tab (M4).
- **No exam date (M4):** decks don't get an exam date. (The spaced-repetition code can still take one; nothing sets it.)
- **No A1 card restyle (M4):** the card screen while ringing keeps its current look; mockup 6's ringing screen comes before it.
- **Preview:** only Home's "Preview tomorrow's wake-up" (from the Home mockup). A preview button per alarm was an idea, not in the mockups; not planned.
- Home vs. Alarms (two mockups): the original **Home** (next alarm, deck progress, this week's sunrises) is the Alarm tab's start screen; tapping its alarm card opens the **Alarms** list (Improvements A2), where alarms are added and edited.
- **Streak rules (M4):** a sunrise = an alarm stopped by answering. Emergency stop or an alarm left ringing resets the streak; days with no alarm never break it. Kept as one record per morning, not worked out from the card log, so Quick math mornings and Emergency stops count too.
- Morning flow: one easy card stops the alarm, then a 60 s check and an optional quiet bonus round (Normal mode).
- All 9 card games ship in the MVP. Build the sentence, Listen & pick and Say it stay Plus-only, as a test of whether they're worth paying for.
- Geography (inspired by map quizzes like Seterra, in Sunup's own look): built-in region decks played on the map: Name the country (pick from 4) while a country is new, Find on the map once it is known. Same counts as other decks (1 + 2 bonus, Heavy 3). Any country can stop the alarm. Countries are picked at random from the whole region, never twice in one morning; spaced repetition only decides which map game a country gets. Map data: Natural Earth, public domain. The region lives in the deck's built-in pack id, so no database change.
- Flip & rate is dropped: rating yourself is too easy to fake at 7 AM. Fill the gap replaces it (pick the missing word in the note's example sentence), so every game has a real right answer. Free games: Pick the meaning, True or false, Match pairs, Fill the gap, Type it, Quick math.
- The wake-up check has no cap on re-rings: it keeps ringing softly every idle minute until Start my day, or until the user has been busy in other apps for about 5 minutes.
- A deck needs at least 4 notes before alarms use it (the choice games take wrong answers from the deck). Below that the alarm uses Quick math, and the deck screen should say how many more to add (M4).
- Users write notes (Word or Question); the app turns each note into the games. Without AI, wrong answers come from other notes in the same deck, so Pick / True or false / Match unlock at 4 notes.
- Only Pick the meaning and True or false can stop the alarm. Say it always has a "Can't speak now" skip.
- **Backend, analytics, crashes (decided 2026-11-19):**
  - **Supabase** is the backend from v1.1 (accounts, backup and sync). Postgres matches Room's tables, Room stays the only database on the phone, and `supabase-kt` works from shared Kotlin. The few server jobs (deleting an account, RevenueCat's "bought Plus", later push to friends) are Supabase Edge Functions in TypeScript. No backend in the MVP.
  - **PostHog** for analytics: funnels, retention, per-user steps, surveys, feature flags. Official Kotlin Multiplatform SDK (`com.posthog:posthog-kmp`, still 0.x). Session replay, if used, masks card text and deck names and stays off the ringing and morning screens.
  - **Sentry** for crash reports: official Kotlin Multiplatform SDK (`io.sentry:sentry-kotlin-multiplatform`) with mature native crash reports, which matter most for alarm crashes. Its docs say Compose Multiplatform isn't fully tested and recommend CocoaPods on iOS (SPM is documented too); check both when adding it. If it's a poor fit, PostHog's own error tracking is the fallback.
  - Push to other people's phones (v1.3 friends) still needs FCM on Android and APNs on iOS, sent from an Edge Function. Firebase isn't used otherwise.
- "Fill in" for new words needs a server, so it moves to v1.2.
- SKIE and per-screen SwiftUI are dropped for the MVP; the Swift surface is just `AlarmScheduler`.
- Android ships first; iOS is built and tested on the Mac.

## Open questions
- Built-in packs: who writes them, and how big are they?
- Note types: are Word and Question enough, or add a True/false statement type?
- Paste a list: free or Plus?
- Snooze vs. emergency stop; pre-alarm in the MVP?
- Pricing, final name. (Free decks: 5 for now, see decisions.)
