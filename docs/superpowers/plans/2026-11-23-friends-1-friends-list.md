# Friends 1 · The Friends tab: Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A fourth tab, Friends, where a signed-in person sees their friends and when each woke up this morning, adds friends by username, invite code or invite link, answers requests, and removes or blocks someone.

**Architecture:** Supabase tables (friend requests, friendships, blocks, one wake-up note per person per day) with Row Level Security, and security-definer SQL functions for every step that looks at someone else (search, invite, request, accept, the morning list). The phone calls those through a `FriendsRepository` (interface in `:core:domain`, Supabase side in `:core:sync`). Wake-up notes are sent after a morning ends (never while ringing, never before the phone is unlocked) and again when the app opens. Screens in a new `:feature:friends:presentation`.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform, supabase-kt 3.9.0 (Postgrest RPC), Koin, kotlin.test + AssertK + Turbine.

**Spec:** `docs/superpowers/specs/2026-11-23-friends-design.md` (part 1 only: no duel).

**Branch:** `friends-list`, from `supabase-integration`.

## Global Constraints

- Rule #1: nothing on the path from "alarm scheduled" to "alarm rings" touches friends, the network or Supabase. The morning's wake-up note is sent only after the alarm stopped, and only when the phone is unlocked (Android: `UserManager.isUserUnlocked`); otherwise it goes when the app next opens.
- No push, no live updates: the Friends tab reads when it opens and on pull-to-refresh (a Refresh button is enough).
- Nobody reads another person's `profiles` row directly; everything about other people comes from SQL functions that return only name, username, avatar colour (and the morning note when shared).
- "Who can find me by username": `ANYONE`, `FRIENDS_OF_FRIENDS` (only when searcher and person share an accepted friend), `NO_ONE` (never in search; only the invite works). Blocks hide both ways and are never revealed.
- "Share my sunrises with friends" off: friends see the name only, never a time or streak.
- Follow mockups 12, M5, M8, M9 without what isn't built: no squad banner, no Cheer, no Send a sun, no Wake a friend / Last duel buttons (part 2).
- Invite link: `sunup://invite/<CODE>` until the domain exists. Codes look like `SUN-4K7Q9M`: `SUN-` plus 6 characters from `23456789ABCDEFGHJKLMNPQRSTUVWXYZ`.
- The executor never runs Gradle or tests; the user does. No commit until the user says so. `HOW_IT_WORKS.md`, `PROJECT_MAP.md`, `CLAUDE.md` (new module) change with the code. Versions only in `libs.versions.toml`. SunupTheme tokens only; `safeDrawingPadding()`.

## Review Focus

1. **Search privacy:** a person set to No one never appears; Friends of friends appears only with a shared accepted friend; a blocked person (either way) never appears and can't send a request or use an invite. (SQL, Task 1; checked by the SQL review and on phones.)
2. **Sharing off:** a friend who turned "Share my sunrises" off shows only their name, even if a note exists. (SQL, Task 1.)
3. **Locked phone or signed out when the morning ends:** nothing is sent and Supabase isn't touched; the note goes out when the app opens. Tests: `SunriseSharingTest.lockedPhoneSendsNothing`, `catchUpSendsToday`, `signedOutSendsNothing` (Task 3).
4. **No internet on the Friends tab:** "No internet. Try again when you're online." with **Try again**, never a spinner forever. Test: `FriendsViewModelTest.noInternetShowsTryAgain` (Task 5).
5. **Both people send each other a request:** they become friends at once. (SQL `send_friend_request`, Task 1; test `FriendsRpcTest` maps the `FRIEND` answer, Task 3.)

---

### Task 1: The server

**Files:** Create `supabase/migrations/20261123000002_friends.sql`; modify `docs/SUPABASE.md` (section 2 table and what to check).

**Produces (SQL, all in `public`, all functions `security definer`, `set search_path = ''`, execute granted to `authenticated` only):**
- `profiles.invite_code text unique not null`, filled for existing rows, default from `gen_invite_code()` (retries on collision).
- Tables, each with RLS and `on delete cascade` to `auth.users`: `friend_requests(from_user, to_user, created_at)` pk `(from_user, to_user)`; `friendships(user_a, user_b, created_at)` pk `(user_a, user_b)`, `check (user_a < user_b)`; `blocks(blocker, blocked, created_at)` pk `(blocker, blocked)`; `sunrises(user_id, day date, up_at timestamptz, streak int)` pk `(user_id, day)`. Policies: a person reads/writes only rows naming themselves; `sunrises` insert/update own only; no select of others' rows except through the functions.
- `are_friends(a uuid, b uuid) returns boolean`, `is_blocked(a uuid, b uuid) returns boolean` (either direction).
- `find_people(query text) returns table(user_id uuid, name text, username text, avatar_color text, mutual_friends int, relation text)`: username prefix match on `lower(btrim(query))`, at least 3 characters, max 20, excluding self and blocked, applying `findable_by`; `relation` is `NONE`, `REQUESTED` (I asked), `INCOMING` (they asked), `FRIEND`.
- `person_for_invite(code text)`: the same row shape for the code's owner (any `findable_by`), none for own code or blocked.
- `send_friend_request(other uuid) returns text`: `FRIEND` if a request from `other` already existed (it becomes a friendship) or they're friends; `REQUESTED` otherwise (also when blocked, so a block is never revealed); error for self.
- `accept_friend_request(other uuid)`, `forget_friend_request(other uuid)` (decline or cancel: deletes both directions), `remove_friend(other uuid)`, `block_person(other uuid)` (removes friendship and requests, adds the block).
- `my_invite_code() returns text`.
- `friends_this_morning(on_day date) returns table(user_id, name, username, avatar_color, shares boolean, up_at timestamptz, streak int)`: every friend; `up_at`/`streak` only when `shares_sunrises` and a note exists for `day`.
- `friend_requests_for_me() returns table(user_id, name, username, avatar_color, incoming boolean)`: requests to me and from me.

- [ ] **Step 1:** Write the migration in the style of `20261122000002_backup.sql` (one transaction).
- [ ] **Step 2:** Add it to `docs/SUPABASE.md` section 2, with what to check (four new tables, none Unrestricted; `select public.my_invite_code();` answers `SUN-….`).
- [ ] **Step 3:** Review by a fresh reviewer (privacy rules, functions, the five Review Focus items that are SQL).

### Task 2: The domain

**Files:** Create `core/domain/src/commonMain/kotlin/dev/victorc/sunup/core/domain/friends/Friends.kt`, `.../friends/FriendsRepository.kt`, `.../friends/InviteLink.kt`; test `core/domain/src/commonTest/kotlin/dev/victorc/sunup/core/domain/friends/InviteLinkTest.kt`.

**Produces:**
```kotlin
data class Person(val userId: String, val name: String, val username: String, val color: AvatarColor)
data class FriendMorning(val person: Person, val shares: Boolean, val upAt: Instant?, val streak: Int?)
data class FriendRequest(val person: Person, val incoming: Boolean)
enum class Relation { NONE, REQUESTED, INCOMING, FRIEND }
data class FoundPerson(val person: Person, val mutualFriends: Int, val relation: Relation)
data class FriendsOverview(val friends: List<FriendMorning>, val requests: List<FriendRequest>)
enum class FriendsError : Error { NO_INTERNET, NOT_SIGNED_IN, NOT_FOUND, UNKNOWN }

interface FriendsRepository {
    suspend fun overview(today: LocalDate): Result<FriendsOverview, FriendsError>
    suspend fun find(query: String): Result<List<FoundPerson>, FriendsError>
    suspend fun personForInvite(code: String): Result<FoundPerson, FriendsError>   // NOT_FOUND: no such code
    suspend fun sendRequest(userId: String): Result<Relation, FriendsError>
    suspend fun accept(userId: String): EmptyResult<FriendsError>
    suspend fun forgetRequest(userId: String): EmptyResult<FriendsError>
    suspend fun remove(userId: String): EmptyResult<FriendsError>
    suspend fun block(userId: String): EmptyResult<FriendsError>
    suspend fun myInviteCode(): Result<String, FriendsError>
}

/** After a morning ended with the person up, and when the app opens. Never suspends, never throws. */
interface SunriseSharing {
    fun shareMorning(day: LocalDate, upAt: Instant, streak: Int)
    fun catchUp()
}

/** Android: the phone has been unlocked since it started (credential storage readable). iPhone: true. */
fun interface DeviceUnlocked { fun isUnlocked(): Boolean }

object InviteLink {
    const val SCHEME = "sunup"; const val HOST = "invite"
    fun linkFor(code: String): String          // "sunup://invite/SUN-4K7Q9M"
    fun codeIn(link: String): String?          // the cleaned code, or null
    fun cleanCode(typed: String): String?      // "sun 4k7q9m" → "SUN-4K7Q9M"; null when it can't be one
    fun shareText(code: String): String        // "Wake up with me on Sunup! Code SUN-4K7Q9M · sunup://invite/SUN-4K7Q9M"
}
```
Also: a shared `object PendingInvite { val code: StateFlow<String?>; fun open(code: String); fun handled() }` in the same file as `InviteLink`, which the platform link handlers set and `App.kt` watches.

- [ ] **Step 1: Write the failing tests** `InviteLinkTest`: `linkFor("SUN-4K7Q9M") == "sunup://invite/SUN-4K7Q9M"`; `codeIn("sunup://invite/SUN-4K7Q9M") == "SUN-4K7Q9M"`; `codeIn("sunup://invite/sun-4k7q9m") == "SUN-4K7Q9M"`; `codeIn("sunup://login#x")` and `codeIn("https://x.com/invite/SUN-4K7Q9M")` null; `cleanCode(" sun 4k7q9m ") == "SUN-4K7Q9M"`, `cleanCode("4K7Q9M") == "SUN-4K7Q9M"`, `cleanCode("SUN-4K7Q9")` null, `cleanCode("SUN-4K7Q9O")` null (O isn't in the alphabet); `shareText` exactly as above.
- [ ] **Step 2:** User runs them: FAIL. **Step 3:** Implement. **Step 4:** User runs them: PASS.

### Task 3: The Supabase side

**Files:** Create `core/sync/src/commonMain/kotlin/dev/victorc/sunup/core/sync/friends/FriendRows.kt`, `SupabaseFriendsRepository.kt`, `UnavailableFriendsRepository.kt`, `SupabaseSunriseSharing.kt`; modify `SyncModule.kt`; modify `androidApp/.../SunupApplication.kt` and `shared/src/iosMain/.../ios/IosApp.kt` (bind `DeviceUnlocked`); tests `core/sync/src/commonTest/.../friends/FriendsRpcTest.kt`, `SunriseSharingTest.kt`.

**Interfaces:**
- `@Serializable internal data class PersonRow(user_id, name, username, avatar_color, mutual_friends = 0, relation = "NONE")`, `FriendMorningRow(…, shares, up_at: String?, streak: Int?)`, `RequestRow(…, incoming)`, with `toDomain()`; unknown colours fall back to `SUN`, unknown relations to `NONE`.
- `SupabaseFriendsRepository(client)`: each call is one `postgrest.rpc(name, params)`; errors through the existing `toAccountError()` mapped to `FriendsError` (`NO_INTERNET`, `NOT_SIGNED_IN`, else `UNKNOWN`); an empty `person_for_invite` answer is `NOT_FOUND`.
- `SupabaseSunriseSharing(server: SunriseServer, account: Lazy<AccountRepository>, sessions: Lazy<WakeSessionRepository>, unlocked: DeviceUnlocked, scope, clock, timeZone)` with `internal fun interface SunriseServer { suspend fun share(day: LocalDate, upAt: Instant, streak: Int) }` (Supabase: upsert into `sunrises` on `user_id,day`). Nothing is resolved until a call passes `unlocked.isUnlocked()`; then it needs `AccountState.SignedIn` with `privacy.shareSunrises`. `catchUp()` takes today's UP session from the sessions (latest `upAt` today) and the streak from `Streaks.current`.
- `syncModule`: `FriendsRepository` (Supabase or Unavailable), `SunriseSharing` (`getOrNull<DeviceUnlocked>() ?: DeviceUnlocked { true }`; with no Supabase client, a no-op).
- Android binds `DeviceUnlocked { context.getSystemService(UserManager::class.java).isUserUnlocked }`; iOS `DeviceUnlocked { true }`.

- [ ] **Step 1: Write the failing tests.** `FriendsRpcTest`: rows decode from the functions' JSON (snake_case keys, `up_at` ISO text → `Instant`, null when not shared); unknown colour → `SUN`; relation `FRIEND` → `Relation.FRIEND`. `SunriseSharingTest` with a pretend server, account and sessions: `sharesWhenSignedInAndSharing`; `sharingOffSendsNothing`; `signedOutSendsNothing`; `lockedPhoneSendsNothing` (and the account is never asked for); `catchUpSendsToday` (today's UP session, streak 3 from three UP days); `catchUpWithNoMorningTodaySendsNothing`; `aFailedSendNeverThrows`.
- [ ] **Step 2:** User runs: FAIL. **Step 3:** Implement. **Step 4:** User runs: PASS.
- [ ] **Step 5:** Review by a fresh reviewer (the RPC calls against supabase-kt 3.9.0, Rule #1 / direct boot, Koin on both platforms).

### Task 4: The morning sends its note

**Files:** Modify `feature/wakeup/presentation/.../WakeUpViewModel.kt` (`sunrises: Lazy<SunriseSharing>` parameter; after `markUp` computes the streak, `sunrises.value.shareMorning(local.date, now, streak)`), `WakeUpModule.kt` (`sunrises = lazy { get<SunriseSharing>() }`); create `feature/friends/presentation/.../FriendsGate.kt` (`SunriseWhenOpened()`: `LifecycleEventEffect(ON_START)` → `catchUp()`), called from `shared/.../App.kt` next to `BackupWhenOpenedOrLeft()`.

- [ ] **Step 1:** Wire it; check by reading that the morning's ring and card screens don't resolve anything from `:core:sync` before `markUp` (the `Lazy`).

### Task 5: The Friends tab

**Files:** Create module `feature/friends/presentation` (build file like `feature/account/presentation`, plus `:core:domain`, `:core:design-system`); `FriendsViewModel.kt`, `FriendsScreen.kt`, `FriendsText.kt`, `FriendsModule.kt`; test `FriendsViewModelTest.kt`, `FakeFriendsRepository.kt`. Modify `settings.gradle.kts`, `androidApp/build.gradle.kts`, `shared/build.gradle.kts`, `SunupApplication.kt`, `IosApp.kt` (register `friendsModule`); `core/design-system/.../SunupNavBar.kt` (`NavIcon.FRIENDS`: two heads and shoulders, as mockup 12's tab icon); `shared/.../App.kt` (fourth tab `FriendsRoute`).

**Interfaces:**
- `FriendsState(view: FriendsView, friends: List<FriendRowUi>, requests: List<RequestUi>, loading: Boolean, message: String?, confirming: Person?)`; `enum class FriendsView { SIGNED_OUT, NEEDS_PROFILE, NO_FRIENDS, LIST }`; `FriendRowUi(person, letter, line: String, crown: Boolean)` where `line` is `"Up at 06:41 · 34-day streak"` (`"1-day streak"`), `"Not up yet"`, or `""` when not shared.
- Order: up friends by `upAt` (earliest first), then not up yet, then not shared, each by name. Crown: the up friend with the longest streak (≥ 2); none on a tie.
- Actions: `OnRefresh`, `OnAccept(userId)`, `OnDecline(userId)`, `OnCancelRequest(userId)`, `OnFriendMenu(person)`, `OnRemove`, `OnBlock`, `OnCloseMenu`, `OnAddFriend`, `OnOpenAccount`; events `OpenAddFriend`, `OpenAccount(AccountState)`.
- `FriendsViewModel(friends: FriendsRepository, account: AccountRepository, clock: Clock, timeZone)`: follows `account.state` (signed out → `SIGNED_OUT`, no load; needs profile → `NEEDS_PROFILE`); loads on start and on `OnRefresh`.
- The tab's dot: `NavBarItem` gains `dot: Boolean = false` (a small `SunupTheme.colors.wrong` dot on the icon); `feature:friends` exposes `@Composable fun rememberFriendsDot(): Boolean` (a small view model that reads `overview` when the app comes to the front and is true while there's an incoming request); `App.kt` passes it to the Friends tab.
- Screens (exact texts): M8 (`SIGNED_OUT`): example rows "Mia · Up at 06:52", "Jonas · Not up yet", "Sara · Up at 07:10", the label "Example", "Wake up together", "See who's up this morning and race a friend in a morning duel. Friends need a free Sunup account.", **Make an account**, **I already have one · Sign in**. `NEEDS_PROFILE`: "Finish your profile so friends can find you", **Set up my profile**. M9 (`NO_FRIENDS`): "No friends yet", "Waking up is easier together. Invite someone who's learning too.", steps "Send them your invite link" / "They open it and make an account" / "Each morning you see who woke up", **Share invite link**, **Find by username** (both open Add a friend). 12 (`LIST`): "Friends", requests on top ("Mia (@mia.k) wants to be friends" · **Accept** · **Decline**; sent ones "Waiting for Jonas" · **Cancel**), "THIS MORNING", the rows, **Add a friend**. The friend menu is a `SunupSheet`: **Remove friend**, **Block** (confirm "Block Jonas? They won't be able to find you or add you, and won't be told.").

- [ ] **Step 1: Write the failing tests** `FriendsViewModelTest`: `signedOutShowsTheExample`; `needsProfileAsksForIt`; `noFriendsShowsTheInvite`; `friendsAreOrderedEarliestUpFirst` (up 06:58, 06:41, not up, not shared → 06:41, 06:58, not up, not shared); `theLongestStreakGetsTheCrown` and `aTieGetsNoCrown`; `linesReadRight` ("Up at 06:41 · 34-day streak", "Up at 07:10 · 1-day streak", "Not up yet", ""); `acceptingReloads`; `blockAsksFirst`; `noInternetShowsTryAgain`.
- [ ] **Step 2:** User runs: FAIL. **Step 3:** Implement the module, the tab, the icon. **Step 4:** User runs: PASS.

### Task 6: Adding a friend, and invite links

**Files:** Create in `feature/friends/presentation`: `AddFriendViewModel.kt`, `AddFriendScreen.kt` (mockup M5), `InviteViewModel.kt`, `InviteScreen.kt`, `ShareText.kt` (`expect fun rememberShareText(): (String) -> Unit`, Android: `ACTION_SEND` chooser; iOS: `UIActivityViewController` on the key window's root controller); tests `AddFriendViewModelTest.kt`, `InviteViewModelTest.kt`. Modify `androidApp/src/main/AndroidManifest.xml` (a second `VIEW` filter for `sunup://invite`), `MainActivity.kt` (an invite link → `PendingInvite.open(code)`), `iosApp/iosApp/iOSApp.swift` (`onOpenURL` passes any `sunup://` link to Kotlin), `shared/src/iosMain/.../ios/IosApp.kt` (`openLink(link)` → sign-in or invite), `shared/.../App.kt` (`AddFriendRoute`, `InviteRoute(code)`; watching `PendingInvite.code`).

**Interfaces:**
- `AddFriendViewModel(friends, account)`: state `code: String?`, `query`, `results: List<FoundRowUi>`, `searching`, `message`; typing searches after a 400 ms pause, from 3 characters; a typed code (`InviteLink.cleanCode` not null, starting `SUN-`) opens the invite instead (event `OpenInvite(code)`); `OnAdd(userId)` → `sendRequest`, the row turns **Requested** (or **Friends** when it became one).
- Screen texts (M5, adapted): "Add a friend", "Invite someone to wake up with you", the code big, "The link opens Sunup and asks them to add you.", **Share invite link** (shares `InviteLink.shareText`), "Or find them by username", rows "@mia.k · 2 friends in common" / "no friends in common" with **Add** / **Requested** / **Friends**, footer "They have to accept before you're friends."
- `InviteViewModel(code, friends, account)`: signed out → "Make an account to add a friend" with **Make an account**; else loads `personForInvite`: "Add Alex (@alex.sunrise) as a friend?" **Add** / **Not now**; own code → "That's your own code"; `NOT_FOUND` → "No one has that code. Check it and try again."; already friends → "You're already friends".

- [ ] **Step 1: Write the failing tests** `AddFriendViewModelTest`: `searchesAfterAPauseFromThreeLetters`; `aTypedCodeOpensTheInvite`; `addingMarksRequested`; `aMutualRequestMarksFriends`; `noInternetSaysSo`. `InviteViewModelTest`: `showsThePerson`; `ownCodeSaysSo`; `unknownCodeSaysSo`; `signedOutAsksForAnAccount`; `addSendsTheRequestAndCloses`.
- [ ] **Step 2:** User runs: FAIL. **Step 3:** Implement. **Step 4:** User runs: PASS.

### Task 7: Docs, review, trying it

- [ ] **Step 1:** `HOW_IT_WORKS.md` (a Friends section), `PROJECT_MAP.md` (module, files, wiring, `core:sync` friends), `CLAUDE.md` (module list), `ROADMAP.md` (M9 ticks, untested).
- [ ] **Step 2:** Whole-branch review by a fresh reviewer; fix Critical and Important.
- [ ] **Step 3: User:** run the SQL file; build; with two accounts (the second email must be a member of the Supabase organization while the built-in sender is used): add by username, by code and by link; accept, decline, cancel; after a morning on one phone, the other sees "Up at …"; turn sharing off, the time disappears; remove and block; alarms still ring with Wi-Fi off.
- [ ] **Step 4:** Commit when the user says so; merge into `supabase-integration` after testing.
