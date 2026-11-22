# M7 · Sunup accounts and backup: design

Status: draft for approval (2026-11-22). Mockups: row M ("Another version · A normal account") on the main canvas, plus the backup states from rows K and L.

## Why

People should not lose their decks, alarms and streak when they change phones, and friends, duels and squads (M9, M10) need a real account to hang on. One account does both: a normal Sunup account with a profile, of which backup is one part.

## Goals

- An optional, free Sunup account: sign in, pick a name, an @username and an avatar colour.
- Automatic backup of everything that matters, and restore on a new phone, alarms set again.
- Sign out, and delete my account (both stores require it).
- The profile, username and privacy settings that friends (M9) will use.

## Non-goals (this milestone)

- Friends themselves: adding, requests, cheers, cards (M9). The Friends tab and the "Add a friend" screen come with M9; M7 only creates the profile they need.
- Live sync between two phones at the same time. One phone per person; the backup is a copy, restored on a new phone.
- Live "online" status (decided: never; friends will only see sunrises).

## Anti-goals (a failure even if it works)

- Anything on the path from "alarm scheduled" to "alarm rings" waiting on the network, sign-in or the backup (Rule #1).
- An account being required for alarms, decks or the morning.
- Anyone being able to read another person's rows.

## Approaches considered

1. **Backup only (rows K, L):** email code, a backup switch in Settings. Smallest, but friends would later need a second round of profile, username and privacy screens.
2. **Normal account (row M), chosen by you:** the same backup, plus a profile from day one, so M9 starts with accounts already in place.
3. **Whole-database file upload** (one blob per user): simplest code, but no per-row merging, big uploads, and nothing friends can query. Rejected.

Within approach 2, data goes **row by row** (each Room table mirrored in Postgres, with the owner's id), uploading only rows changed since the last backup. Every row already has a UUID, `updatedAt` and `deletedAt` for exactly this.

## How it works

### Signing in
- **Email code first** (6 digits, no password; screens K3, K4). Works on both phones with nothing more to set up.
- **Apple and Google buttons later in M7**, once you have the paid Apple Developer account ($99/year, needed for Sign in with Apple, which Apple requires if Google is offered on iPhone) and the Google keys. Until then M2 shows only "Continue with email".
- Before real users: a free email-sending account (for example Resend) connected to Supabase, because Supabase's built-in email only reaches the project's own team, a few times an hour.

### Screens (mockups)
- **M1 Home:** an avatar button top right (a person icon without an account). No Friends tab yet.
- **M2 Your Sunup account:** what an account gives, then "Continue with email" (Apple and Google later), "Not now".
- **K3, K4:** email and the 6-digit code.
- **M3 Set up your profile:** name, @username (checked free while typing; letters, digits, dot and underscore, 3 to 20 long), avatar colour.
- **M4 You:** profile, streak and sunrises, backup status (with the "backing up" and "no internet" states from K5), who can reach me, sign out, delete my account. The Friends section waits for M9.
- **M6 Who can reach me:** saved now, used by M9.
- **M7 Welcome:** "I already have an account" in onboarding, then L2 (what was found, Restore or Start fresh) and L3 (alarms set again, then the permissions screen).
- **K6:** delete my account, in the Sunup panel.

### What is backed up
decks, cards (`notes`), card progress (`review_states`), the answer log (`review_log`), mornings (`wake_sessions`), alarms, and the "On You're up!" settings. Built-in map decks are backed up as the deck row only; their countries come from the app.

### On the server (Supabase)
- `profiles`: user id, name, @username (unique, case-insensitive), avatar colour, privacy choices, created and updated times.
- One table per Room table, same columns plus `user_id`. Row Level Security on every table: a person can read and write only rows with their own id. Each table is opened to the app with its own grant (automatic grants are off in this project).
- An Edge Function `delete-account`: deletes the user and all their rows.
- All of it as SQL migration files in the repository (`supabase/migrations/`), so the database can be rebuilt.

### In the app
- A new `:core:sync` module with `supabase-kt` (Auth and Postgrest), behind interfaces in `:core:domain` (`AccountRepository`, `BackupRepository`), so features never touch Supabase directly.
- The URL and publishable key come from `local.properties` at build time (never in Git).
- **Upload:** after a change, and when the app opens, a background job sends every row whose `updatedAt` is newer than the last successful backup, table by table, then remembers the time. Android: WorkManager (only with internet). iOS: when the app is opened or sent to the background. Never while an alarm rings or the morning is on screen.
- **Restore:** download every row for the user, write them into Room in one go, then set each alarm again through `AlarmService.save`, then show the permissions screen.
- **Conflicts:** none in practice with one phone; if a row exists on both sides, the newer `updatedAt` wins.
- A new feature module `:feature:account:presentation` for M2 to M7 (MVI, as the other features).

## Decided by you

- The normal account (row M), not backup only.
- Friends see sunrises, never live online status.

## Left to decide

1. Email code first, Apple and Google when the paid Apple account is ready (my recommendation), or wait and launch M7 with all three.
2. Is a username required at sign-up (my recommendation: yes, it's what friends search for), or can it be added later?

## Left to the builder

Table and column details, retry and back-off for uploads, how often the "no internet" state retries, exact error texts, module wiring per the project map.

## Testing

Unit tests for "which rows changed since the last backup", restore ordering (decks before cards, alarms re-set last) and username rules. On phones: back up, delete the app, reinstall, restore, and check every alarm rings; turn off the internet and check alarms still ring and the backup catches up later.
