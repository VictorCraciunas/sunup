# Accounts 1 · Sign-in and profile Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** An optional Sunup account: sign in with an email code, set up a profile (name, @username, avatar colour), see it on a "You" screen with privacy choices, sign out, and delete the account.

**Architecture:** Supabase holds `profiles` (Row Level Security, one row per user). A new `:core:sync` module wraps `supabase-kt` behind `AccountRepository` from `:core:domain`, so features never see Supabase. A new `:feature:account:presentation` module draws mockups M2, K3, K4, M3, M4, M6 and K6; Home gets the avatar button (M1). Backup (plan 2) and restore with "I already have an account" (plan 3) come after, on their own branches.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform, Koin, `supabase-kt` 3.9.0 (`auth-kt`, `postgrest-kt`, `functions-kt`) on Ktor 3.6.1 (OkHttp on Android, Darwin on iOS), Supabase Postgres + one Edge Function (TypeScript).

**Spec:** [docs/superpowers/specs/2026-11-22-accounts-design.md](../specs/2026-11-22-accounts-design.md). Mockups: rows K and M on the main canvas.

**The three plans of M7:**
1. This plan: sign-in and profile. Branch `accounts-sign-in` from `supabase-integration`.
2. Backup (upload changed rows, the backup row on "You" with K5's states). Branch `accounts-backup`.
3. Restore ("I already have an account" on Welcome, L2, L3, alarms set again). Branch `accounts-restore`.

## Global Constraints

- Branch: `accounts-sign-in`, created from `supabase-integration`; merged back into `supabase-integration`, never straight into `main`.
- Never run Gradle or the emulator (CLAUDE.md). Every "Run" step below is for the user: tell them the command and what to check. Commit only when the user says so.
- Rule #1: nothing in this plan may be on the path from "alarm scheduled" to "alarm rings". No alarm, morning or onboarding code may wait on sign-in or the network.
- An account is optional. Without one, the app behaves exactly as today.
- Sign-in is **email code only** for now (6 digits, no password). No Apple or Google buttons yet.
- A username is **required** at sign-up: 3 to 20 characters, lowercase letters, digits, `.` and `_`, starting and ending with a letter or digit, no `..`. Unique, case-insensitive.
- Avatar colours: Sun, Sky, Indigo, Leaf, Peach (the mockup's five).
- Privacy defaults: findable by friends of friends, ask before friends' cards, share sunrises on.
- The Supabase URL and publishable key come from `local.properties` (`supabase.url`, `supabase.publishableKey`); never in Git. The secret key is never used by the app.
- Errors are `Result<T, AccountError>`; the repository catches every Supabase exception.
- UI follows CLAUDE.md: MVI, `SunupTheme` tokens only, `safeDrawingPadding()`, `SunupSheet` for panels, `reduceMotion()`.
- Versions only in `gradle/libs.versions.toml`.
- Update `docs/HOW_IT_WORKS.md`, `docs/PROJECT_MAP.md` and `ROADMAP.md` in the same commit as the change they describe.

## Review Focus

1. **No internet** while sending or checking the code, or while checking a username: a calm message ("No internet. Try again when you're online."), never a crash or an endless spinner. Test: `SignInViewModelTest.noInternetShowsMessageAndStaysOnScreen` (Task 6).
2. **Wrong or expired code:** "That code isn't right" / "That code has expired. We sent a new one?" with Resend; the screen keeps the email. Tests: `AccountErrorsTest.mapsOtpExpired`, `SignInViewModelTest.wrongCodeKeepsEmailAndClearsCode` (Tasks 4, 6).
3. **Username taken between checking and saving** (two people, same name): saving returns `USERNAME_TAKEN` and the field says so; nothing is half-saved. Tests: `AccountErrorsTest.mapsUniqueViolationToUsernameTaken`, `ProfileSetupViewModelTest.takenOnSaveShowsProblem` (Tasks 4, 7).
4. **App killed after the code but before the profile is saved:** next launch is `NeedsProfile`, and "You" opens on profile setup, not a broken profile. Test: `SupabaseAccountRepositoryTest` is not possible offline; covered by `AccountStateTest.userWithoutProfileNeedsProfile` on the pure state builder (Task 4).
5. **Supabase not configured** (empty `local.properties`, e.g. a fresh clone on the Mac): the avatar button is hidden and nothing calls the network. Test: `SupabaseConfigTest.blankValuesAreNotConfigured` (Task 2), and Home's button follows `AccountState.Unavailable` (Task 8).

---

### Task 1: The `profiles` table on Supabase, and the setup guide

**Files:**
- Create: `supabase/migrations/20261122000001_profiles.sql`
- Create: `docs/SUPABASE.md` (setup steps for the user: run the SQL, email template, auth settings)

**Interfaces:**
- Produces: table `public.profiles(user_id uuid pk → auth.users on delete cascade, name text 1–40, username text, avatar_color text, findable_by text, ask_before_cards bool, share_sunrises bool, created_at, updated_at)`; unique index on `lower(username)`; RPC `public.username_available(candidate text) returns boolean`.

- [ ] **Step 1: Write the migration**

Columns and defaults as above (`avatar_color` default `'SUN'`, `findable_by` default `'FRIENDS_OF_FRIENDS'` with a check for `ANYONE|FRIENDS_OF_FRIENDS|NO_ONE`, both booleans default `true`). Username check: `username ~ '^[a-z0-9][a-z0-9._]{1,18}[a-z0-9]$' and username !~ '\.\.'`. Enable RLS; four policies for `authenticated`, each `user_id = (select auth.uid())` (select, insert with check, update using + with check, delete). `grant select, insert, update, delete on public.profiles to authenticated` (automatic grants are off in this project). `username_available(candidate text)` is `language sql security definer set search_path = ''`, returns `not exists (select 1 from public.profiles p where p.username = lower(btrim(candidate)) and p.user_id is distinct from (select auth.uid()))` (the parameter must not be called `name`: inside a SQL function the `profiles.name` column would win); `revoke execute ... from public, anon`, `grant execute ... to authenticated`. A trigger sets `updated_at = now()` on update.

- [ ] **Step 2: Write `docs/SUPABASE.md`**

Plain steps for the user: (1) Supabase → SQL Editor → paste the migration → Run; (2) Authentication → Emails → "Magic Link" template: replace the link with the code, body `Your Sunup code is {{ .Token }}`, subject `Your Sunup code`; (3) Authentication → Sign In / Providers → Email: on, "Confirm email" on, email OTP expiry 600 seconds, OTP length 6; (4) before real users, a custom SMTP sender (Resend) because the built-in one only reaches the team; (5) the two `local.properties` lines, also on the Mac.

- [ ] **Step 3: User runs it**

User pastes the SQL in the SQL Editor. Expected: "Success. No rows returned", and Table Editor shows `profiles` with the lock icon (RLS on).

- [ ] **Step 4: Commit**

```bash
git add supabase/migrations/20261122000001_profiles.sql docs/SUPABASE.md
git commit -m "Accounts: profiles table and Supabase setup guide"
```

---

### Task 2: `:core:sync` module, Supabase client and config from `local.properties`

**Files:**
- Modify: `gradle/libs.versions.toml` (versions `supabase = "3.9.0"`, `ktor = "3.6.1"`; libraries `supabase-bom`, `supabase-auth` (`io.github.jan-tennert.supabase:auth-kt`), `supabase-postgrest` (`postgrest-kt`), `supabase-functions` (`functions-kt`), `ktor-client-okhttp`, `ktor-client-darwin`)
- Modify: `settings.gradle.kts` (`include(":core:sync")`)
- Create: `core/sync/build.gradle.kts` (`sunup.kmp.library`, `kotlinSerialization`; `api(projects.core.domain)`; supabase libs via the BOM; OkHttp in `androidMain`, Darwin in `iosMain`; a task that writes `SupabaseConfig.kt` into `build/generated/supabaseConfig/commonMain/kotlin` from `local.properties`, registered as a `commonMain` source dir)
- Create: `core/sync/src/commonMain/kotlin/dev/victorc/sunup/core/sync/SupabaseSettings.kt`
- Create: `core/sync/src/commonMain/kotlin/dev/victorc/sunup/core/sync/SyncModule.kt`
- Modify: `androidApp/build.gradle.kts`, `androidApp/.../SunupApplication.kt` (add `syncModule`), `shared/build.gradle.kts`, `shared/src/iosMain/.../ios/IosApp.kt` (add `syncModule`)
- Test: `core/sync/src/commonTest/kotlin/dev/victorc/sunup/core/sync/SupabaseConfigTest.kt`

**Interfaces:**
- Produces: `data class SupabaseSettings(val url: String, val publishableKey: String) { val isConfigured: Boolean }` (both non-blank and url starts with `https://`); generated `internal object GeneratedSupabaseConfig { const val URL: String; const val PUBLISHABLE_KEY: String }` (empty strings when missing); `fun createSupabase(settings: SupabaseSettings): SupabaseClient?` (null when not configured; installs `Auth`, `Postgrest`, `Functions`); Koin `val syncModule` providing `SupabaseSettings` and `SupabaseClient?`.

- [ ] **Step 1: Write the failing test**

```kotlin
class SupabaseConfigTest {
    @Test fun blankValuesAreNotConfigured() {
        assertThat(SupabaseSettings("", "").isConfigured).isFalse()
        assertThat(SupabaseSettings("https://x.supabase.co", " ").isConfigured).isFalse()
    }
    @Test fun httpsUrlAndKeyAreConfigured() {
        assertThat(SupabaseSettings("https://x.supabase.co", "sb_publishable_abc").isConfigured).isTrue()
    }
    @Test fun plainHttpIsNotConfigured() {
        assertThat(SupabaseSettings("http://x.supabase.co", "sb_publishable_abc").isConfigured).isFalse()
    }
}
```

- [ ] **Step 2: Implement the module, `SupabaseSettings`, `createSupabase` and the config task**

The Gradle task reads `rootProject.file("local.properties")` (missing file = empty values), escapes quotes, and is wired so `compileKotlin*` tasks depend on it. Add `local.properties`' two keys to `docs/SUPABASE.md` if not there.

- [ ] **Step 3: User runs** `./gradlew :core:sync:testAndroidHostTest` and `./gradlew :androidApp:assembleDebug`. Expected: tests pass; the app builds; nothing changes on screen.

- [ ] **Step 4: Commit** (`git commit -m "Accounts: core:sync module with the Supabase client"`), with `docs/PROJECT_MAP.md` gaining the module and its files.

---

### Task 3: Account rules in `:core:domain`

**Files:**
- Create: `core/domain/src/commonMain/kotlin/dev/victorc/sunup/core/domain/account/Account.kt` (models)
- Create: `core/domain/src/commonMain/kotlin/dev/victorc/sunup/core/domain/account/UsernameRules.kt`
- Create: `core/domain/src/commonMain/kotlin/dev/victorc/sunup/core/domain/account/AccountRepository.kt`
- Test: `core/domain/src/commonTest/kotlin/dev/victorc/sunup/core/domain/account/UsernameRulesTest.kt`

**Interfaces:**
- Produces:
  - `enum class AvatarColor { SUN, SKY, INDIGO, LEAF, PEACH }`, `enum class FindableBy { ANYONE, FRIENDS_OF_FRIENDS, NO_ONE }`
  - `data class Privacy(val findableBy: FindableBy = FindableBy.FRIENDS_OF_FRIENDS, val askBeforeCards: Boolean = true, val shareSunrises: Boolean = true)`
  - `data class Profile(val userId: String, val name: String, val username: String, val color: AvatarColor, val privacy: Privacy)`
  - `sealed interface AccountState { data object Unavailable; data object SignedOut; data class NeedsProfile(val userId: String, val email: String); data class SignedIn(val profile: Profile, val email: String) }`
  - `enum class AccountError : Error { NO_INTERNET, INVALID_EMAIL, WRONG_CODE, CODE_EXPIRED, TOO_MANY_TRIES, USERNAME_TAKEN, NOT_SIGNED_IN, UNKNOWN }`
  - `enum class UsernameProblem { TOO_SHORT, TOO_LONG, BAD_CHARACTERS, BAD_START_OR_END, DOUBLE_DOT }`
  - `object UsernameRules { const val MIN = 3; const val MAX = 20; fun clean(raw: String): String; fun problem(username: String): UsernameProblem? }` (`clean` lowercases, trims, drops a leading `@`)
  - `object EmailRules { fun looksValid(email: String): Boolean }` (one `@`, a dot after it, no spaces)
  - `interface AccountRepository { val state: StateFlow<AccountState>; suspend fun sendCode(email: String): EmptyResult<AccountError>; suspend fun verifyCode(email: String, code: String): EmptyResult<AccountError>; suspend fun isUsernameFree(username: String): Result<Boolean, AccountError>; suspend fun saveProfile(name: String, username: String, color: AvatarColor): EmptyResult<AccountError>; suspend fun savePrivacy(privacy: Privacy): EmptyResult<AccountError>; suspend fun signOut(): EmptyResult<AccountError>; suspend fun deleteAccount(): EmptyResult<AccountError> }`

- [ ] **Step 1: Write the failing tests** (`UsernameRulesTest`)

`cleanLowercasesAndDropsAt`: `clean(" @Alex.Sun ")` == `"alex.sun"`. `acceptsValid`: `problem("alex.sunrise")`, `problem("a_1")` are null. `tooShort`: `problem("ab")` == `TOO_SHORT`. `tooLong`: `problem("a".repeat(21))` == `TOO_LONG`. `badCharacters`: `problem("alex!")` == `BAD_CHARACTERS`. `badStartOrEnd`: `problem(".alex")`, `problem("alex_")` == `BAD_START_OR_END`. `doubleDot`: `problem("al..ex")` == `DOUBLE_DOT`. `emailLooksValid`: true for `you@example.com`, false for `you@example`, `you example@x.com`, `@x.com`.

- [ ] **Step 2: Implement** the models, rules and interface (check order: length, characters, start/end, double dot).

- [ ] **Step 3: User runs** `./gradlew :core:domain:testAndroidHostTest`. Expected: PASS.

- [ ] **Step 4: Commit** (`"Accounts: account models, username rules, AccountRepository"`).

---

### Task 4: `SupabaseAccountRepository`

**Files:**
- Create: `core/sync/src/commonMain/kotlin/dev/victorc/sunup/core/sync/account/ProfileRow.kt` (`@Serializable` with `@SerialName` snake_case columns from Task 1)
- Create: `core/sync/src/commonMain/kotlin/dev/victorc/sunup/core/sync/account/AccountErrors.kt`
- Create: `core/sync/src/commonMain/kotlin/dev/victorc/sunup/core/sync/account/AccountStates.kt`
- Create: `core/sync/src/commonMain/kotlin/dev/victorc/sunup/core/sync/account/SupabaseAccountRepository.kt`
- Create: `core/sync/src/commonMain/kotlin/dev/victorc/sunup/core/sync/account/UnavailableAccountRepository.kt` (when not configured: state `Unavailable`, every call `UNKNOWN`)
- Modify: `SyncModule.kt` (bind `AccountRepository`)
- Test: `core/sync/src/commonTest/.../account/ProfileRowTest.kt`, `AccountErrorsTest.kt`, `AccountStateTest.kt`

**Interfaces:**
- Consumes: Task 2's `SupabaseClient?`, Task 3's models and interface.
- Produces: `fun ProfileRow.toProfile(): Profile`, `fun Profile.toRow(): ProfileRow`; `fun accountErrorFor(code: String?, httpStatus: Int?, noInternet: Boolean): AccountError`; `fun accountState(userId: String?, email: String?, row: ProfileRow?): AccountState`; `class SupabaseAccountRepository(client: SupabaseClient, scope: CoroutineScope) : AccountRepository`.

- [ ] **Step 1: Write the failing tests**

`ProfileRowTest.roundTrips`: a `Profile` with `PEACH`, `NO_ONE`, `askBeforeCards = false` survives `toRow().toProfile()`; `unknownColorFallsBackToSun`: row with `avatar_color = "TEAL"` maps to `SUN`.
`AccountErrorsTest`: `mapsOtpExpired` (`"otp_expired"` → `CODE_EXPIRED`); `mapsWrongCode` (`"invalid_credentials"` or HTTP 403 on verify → `WRONG_CODE`); `mapsRateLimit` (`"over_email_send_rate_limit"` or 429 → `TOO_MANY_TRIES`); `mapsUniqueViolationToUsernameTaken` (`"23505"` → `USERNAME_TAKEN`); `noInternetWins` (`noInternet = true` → `NO_INTERNET` whatever the code); anything else → `UNKNOWN`.
`AccountStateTest`: `noUserIsSignedOut`; `userWithoutProfileNeedsProfile` (`accountState("u1", "a@b.co", null)` is `NeedsProfile("u1", "a@b.co")`); `userWithProfileIsSignedIn`.

- [ ] **Step 2: Implement**

`state`: built from `client.auth.sessionStatus` — `Authenticated` → load the `profiles` row for `currentUserOrNull().id` (`from("profiles").select { filter { eq("user_id", id) } }.decodeSingleOrNull<ProfileRow>()`), then `accountState(...)`; `NotAuthenticated` → `SignedOut`; `Initializing` keeps the last value (start `SignedOut`). `sendCode`: `auth.signInWith(OTP) { email = it; createUser = true }`. `verifyCode`: `auth.verifyEmailOtp(type = OtpType.Email.EMAIL, email, token = code)`. `isUsernameFree`: `postgrest.rpc("username_available", buildJsonObject { put("candidate", username) }).decodeAs<Boolean>()`. `saveProfile` / `savePrivacy`: `upsert` of the row, then refresh `state`. `signOut`: `auth.signOut()`. `deleteAccount`: `functions.invoke("delete-account")`, then `auth.signOut(SignOutScope.LOCAL)`. Every call: `try` / `catch` (rethrow `CancellationException`), `HttpRequestException` → `noInternet = true`, `AuthRestException.error` / `RestException.code` + status into `accountErrorFor`.

- [ ] **Step 3: User runs** `./gradlew :core:sync:testAndroidHostTest`. Expected: PASS.

- [ ] **Step 4: Commit** (`"Accounts: Supabase account repository"`).

---

### Task 5: The `delete-account` Edge Function

**Files:**
- Create: `supabase/functions/delete-account/index.ts`
- Modify: `docs/SUPABASE.md` (deploying it: Dashboard → Edge Functions → Deploy a new function → "Via Editor", name `delete-account`, paste, Deploy; "Verify JWT" on)

**Interfaces:**
- Consumes: the caller's JWT (`Authorization` header, sent by `functions.invoke`).
- Produces: `POST /functions/v1/delete-account` → `200 {"deleted": true}`; `401` without a valid user.

- [ ] **Step 1: Implement**

Deno: read the user from the JWT with a client made from `SUPABASE_URL` and `SUPABASE_ANON_KEY` (or the publishable key env) plus the request's `Authorization` header (`auth.getUser()`); then an admin client from `SUPABASE_SERVICE_ROLE_KEY` (set automatically inside Supabase, never in the app) calls `auth.admin.deleteUser(user.id)`. The profile row goes by `on delete cascade`; plan 2's backup tables will use the same cascade.

- [ ] **Step 2: User deploys and checks**: deploy as in `docs/SUPABASE.md`; Expected: the function shows "Active".

- [ ] **Step 3: Commit** (`"Accounts: delete-account Edge Function"`).

---

### Task 6: Sign-in screens (M2, K3, K4)

**Files:**
- Modify: `settings.gradle.kts` (`include(":feature:account:presentation")`)
- Create: `feature/account/presentation/build.gradle.kts` (`sunup.kmp.compose`; `core.domain`, `core.designSystem`, lifecycle, Koin as in `:feature:progress:presentation`)
- Create: `feature/account/presentation/src/commonMain/kotlin/dev/victorc/sunup/feature/account/presentation/SignInViewModel.kt`, `SignInScreens.kt` (Join, Email, Code), `AccountText.kt` (error texts), `AccountModule.kt`
- Test: `feature/account/presentation/src/commonTest/.../SignInViewModelTest.kt`, `FakeAccountRepository.kt`

**Interfaces:**
- Consumes: `AccountRepository`, `EmailRules`, `AccountError`.
- Produces: `data class SignInState(val step: SignInStep = SignInStep.JOIN, val email: String = "", val code: String = "", val busy: Boolean = false, val message: String? = null, val canResendInSeconds: Int = 0)`; `enum class SignInStep { JOIN, EMAIL, CODE }`; actions `OnContinueWithEmail, OnEmail(text), OnSendCode, OnCode(text), OnResend, OnChangeEmail, OnBack`; events `SignedIn(needsProfile: Boolean)`, `Close`; `SignInRoot(onDone: (needsProfile: Boolean) -> Unit, onClose: () -> Unit)`.

Copy: M2 title "Your Sunup account", subtitle "Free. Alarms work without one, always.", perks Backup / Friends / "Duels and squads, later", buttons "Continue with email", "Not now". K3: "What's your email?", hint "We'll send you a 6-digit code. No password to remember.", "Send code". K4: "Check your email", "We sent a 6-digit code to {email}. It's good for 10 minutes.", "Resend code" (after 60 s), "Change email", "Confirm" (auto-submits at 6 digits). Errors: NO_INTERNET "No internet. Try again when you're online."; WRONG_CODE "That code isn't right. Check the email and try again."; CODE_EXPIRED "That code has expired. Send a new one."; TOO_MANY_TRIES "Too many tries. Wait a minute, then try again."; INVALID_EMAIL "That email doesn't look right."; others "Something went wrong. Try again."

- [ ] **Step 1: Write the failing tests** (`SignInViewModelTest`, with `FakeAccountRepository` returning scripted results and `StandardTestDispatcher` / Turbine)

`sendCodeMovesToCodeStep`; `invalidEmailDoesNotCallRepository` (fake records no calls, message = INVALID_EMAIL text); `noInternetShowsMessageAndStaysOnScreen` (step stays EMAIL, `busy` false); `sixDigitsVerifiesAutomatically` (`OnCode("123456")` calls `verifyCode` once); `wrongCodeKeepsEmailAndClearsCode`; `verifiedWithoutProfileEmitsSignedInNeedsProfile` (fake state becomes `NeedsProfile` → event `SignedIn(true)`); `resendWaits60Seconds` (`canResendInSeconds` = 60 after sending, counts down with `advanceTimeBy`).

- [ ] **Step 2: Implement** the ViewModel and the three screens from the mockups (SunupButton, SunupTextField with `KeyboardType.Email` / `KeyboardType.NumberPassword`, the six code boxes drawn from one hidden field).

- [ ] **Step 3: User runs** `./gradlew :feature:account:presentation:testAndroidHostTest`. Expected: PASS.

- [ ] **Step 4: Commit** (`"Accounts: sign in with an email code (M2, K3, K4)"`).

---

### Task 7: Profile setup and edit (M3)

**Files:**
- Create: `feature/account/presentation/src/commonMain/.../ProfileSetupViewModel.kt`, `ProfileSetupScreen.kt`
- Modify: `AccountModule.kt`, `AccountText.kt` (username problem texts)
- Test: `.../ProfileSetupViewModelTest.kt`

**Interfaces:**
- Consumes: `AccountRepository.isUsernameFree`, `saveProfile`, `UsernameRules`, `AccountState`.
- Produces: `data class ProfileSetupState(val name: String, val username: String, val color: AvatarColor, val usernameStatus: UsernameStatus, val saving: Boolean, val message: String?, val isEdit: Boolean)`; `sealed interface UsernameStatus { Empty; Checking; Free; Taken; Invalid(problem: UsernameProblem); Offline }`; `ProfileSetupRoot(onDone: () -> Unit)`. Starts from the signed-in profile when editing, else name from the email's part before `@` (letters only, capitalised) and an empty username.

Copy: title "Hi! Who's waking up?" (setup) / "Edit profile" (edit); "Friends see this. You can change it any time."; labels "Your name", "Username"; "✓ @{username} is free. Friends can find you with it."; "@{username} is taken. Try another."; TOO_SHORT "At least 3 characters."; TOO_LONG "20 characters at most."; BAD_CHARACTERS "Only letters, numbers, . and _"; BAD_START_OR_END "Start and end with a letter or number."; DOUBLE_DOT "No two dots in a row."; button "Done" (enabled only when name is not blank and status is `Free`).

- [ ] **Step 1: Write the failing tests**

`typingCleansUsername` (`"@Alex.Sun"` → `"alex.sun"`); `checksAfterAPause` (two keystrokes within 400 ms → one `isUsernameFree` call, after `advanceTimeBy(400)`); `invalidSkipsTheNetwork`; `doneDisabledUntilFree`; `takenOnSaveShowsProblem` (`saveProfile` → `USERNAME_TAKEN` → status `Taken`, no `onDone`); `offlineCheckShowsOffline`.

- [ ] **Step 2: Implement** (400 ms debounce with a cancelled `Job`; the big avatar circle shows the name's first letter in the chosen colour; five colour circles as `Role.RadioButton`).

- [ ] **Step 3: User runs** `./gradlew :feature:account:presentation:testAndroidHostTest`. Expected: PASS.

- [ ] **Step 4: Commit** (`"Accounts: profile setup and edit (M3)"`).

---

### Task 8: "You", privacy, sign out, delete; Home's avatar; wiring (M1, M4, M6, K6)

**Files:**
- Create: `feature/account/presentation/src/commonMain/.../YouViewModel.kt`, `YouScreen.kt` (M4 without the Friends section; backup row reads "Backup comes in the next update" until plan 2), `PrivacyScreen.kt` (M6), `DeleteAccountSheet` inside `YouScreen.kt` (K6, `SunupSheet`, `SunupButtonStyle.Danger`)
- Modify: `feature/alarms/presentation/.../HomeViewModel.kt` (`HomeState.account: HomeAccountUi?`, from `AccountRepository.state`), `HomeScreen.kt` (avatar button after the stat chips; hidden when `Unavailable`), `HomeRoot(onOpenAccount: () -> Unit)`
- Modify: `shared/src/commonMain/kotlin/dev/victorc/sunup/App.kt` (routes `AccountRoute` → `SignInRoot`, `ProfileSetupRoute(isEdit: Boolean)`, `YouRoute`, `PrivacyRoute`; Home's avatar opens `YouRoute` when signed in or `NeedsProfile` → profile setup, else `AccountRoute`), `shared/build.gradle.kts`, `androidApp/build.gradle.kts`, `SunupApplication.kt` and `IosApp.kt` (`accountModule`)
- Modify: `docs/HOW_IT_WORKS.md` (new "Account" section), `docs/PROJECT_MAP.md` (module, files, routes), `ROADMAP.md` (M7 sign-in and profile items ticked "(untested)")
- Test: `.../YouViewModelTest.kt`, `feature/alarms/presentation/src/commonTest/.../HomeAccountTest.kt`

**Interfaces:**
- Consumes: everything above.
- Produces: `data class HomeAccountUi(val initial: Char?, val color: AvatarColor?)` (`initial == null` → person icon); `YouState(profile, email, privacy, confirmingDelete, busy, message)`; actions `OnEdit, OnPrivacy, OnSignOut, OnDelete, OnConfirmDelete, OnCancelDelete`; `PrivacyState(privacy, saving, message)` with `OnFindableBy(FindableBy)`, `OnAskBeforeCards(Boolean)`, `OnShareSunrises(Boolean)` saving at once.

Copy: M4 title "You"; rows "Who can find me and send cards" (sub: Anyone / Friends of friends / No one), "Signed in as {email}", "Sign out" (sub "Everything stays on this phone"), "Delete my account" in red. K6 sheet: title "Delete your account?", "Your backup and your account are deleted from Sunup's server. This can't be undone.", "Everything on this phone stays: decks, alarms, streak. Your alarms keep ringing.", red "Delete my account", "Keep it". M6: as the mockup, with "Share my sunrises with friends" / "Friends see when you woke up, never when you're on the app."

- [ ] **Step 1: Write the failing tests**

`HomeAccountTest`: `unavailableHidesTheButton` (`account == null`); `signedOutShowsPersonIcon` (`initial == null`); `signedInShowsInitialAndColor` (`'A'`, `PEACH`).
`YouViewModelTest`: `deleteAsksFirst` (`OnDelete` → `confirmingDelete`, no call); `confirmDeleteCallsRepositoryThenCloses`; `deleteOfflineKeepsSheetWithMessage`; `signOutClosesYou`.

- [ ] **Step 2: Implement** the screens, Home's button (44 dp circle, `SunupTheme` colours mapped from `AvatarColor`), routes guarded with `from(entry)`, and the docs.

- [ ] **Step 3: User runs** `./gradlew testAndroidHostTest` and `./gradlew :androidApp:installDebug`, then on the phone: avatar → Continue with email → code from the inbox → profile (try a taken username: make two accounts) → You → Privacy (change, leave, come back: kept) → Sign out (Home shows the person icon) → sign in again (goes straight to You) → Delete my account (Supabase → Authentication → Users: gone; `profiles`: row gone). With Wi-Fi off: messages, no crash; alarms still ring.

- [ ] **Step 4: Commit** (`"Accounts: You, privacy, sign out, delete account; Home avatar (M1, M4, M6, K6)"`).

---

## After this plan

Merge `accounts-sign-in` into `supabase-integration` once the user has tested Task 8 on Android and the iPhone (the Mac needs the two `local.properties` lines). Then plan 2 (backup) and plan 3 (restore), each written when its branch starts.
