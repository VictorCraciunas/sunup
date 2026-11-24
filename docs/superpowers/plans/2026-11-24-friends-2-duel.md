# Friends 2 · The morning duel: Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Challenge a friend for tomorrow with 3 cards from one of your decks; on the duel's morning both of you stop your alarm with those same 3 cards; afterwards both see who won.

**Architecture:** The challenger's phone freezes 3 `CardContent`s (picked by the morning planner, exposed through `DuelCardSource` in `:core:domain`) and sends them to Supabase with the challenge. Security-definer SQL functions enforce friendship, blocks, "Ask me the night before", "Always accept" and one duel per morning. Each phone keeps its duels in a new Room table; the morning planner swaps the duel's cards in as the silencing cards and falls back to the usual cards on any problem. Results go up after the alarm stops (once unlocked) and when the app opens, like wake-up notes.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform, Room KMP (auto-migration 3→4), kotlinx.serialization (in `:core:database`), supabase-kt 3.9.0 Postgrest RPC, Koin, kotlin.test + AssertK + Turbine.

**Spec:** `docs/superpowers/specs/2026-11-23-friends-design.md` — "The duel (part 2)", "Duel rules", "How part 2 is built".

**Branch:** `friends-duel`, from `supabase-integration` (which has Friends part 1).

## Global Constraints

- Rule #1: nothing on the path from "alarm scheduled" to "alarm rings" touches duels, the network or Supabase. The duel's cards are on the phone the night before; reading them happens in the morning planner after the sound started, inside its existing `try`, and any failure gives the usual plan.
- A duel never makes the alarm impossible to stop: the silencing cards are always 3 playable cards or the usual plan.
- Previews, the test alarm (`TEST_ALARM_ID`) and the wake-up check's re-ring (`:check`) never use or use up a duel (`countsForStreak` false).
- Score: right on the first try (`!CardUi.struggled`), then less time from the first duel card shown to the last answer; the wake-up time is shown, never counted. Same both ways is a draw.
- Friend's duel cards are not theirs: no `ReviewRecord` (note = null), but they count as cards answered and for the streak. Challenger's cards carry their `noteId`, so their progress moves as on any morning.
- No push: everything is read when the app or a screen opens. A challenge declined ("Not tomorrow") is never shown to the challenger as declined before the duel's day is over.
- Texts from the mockups (exact): "Arrives in Andrei's wake-up tomorrow · they accept it tonight", "Andrei challenges you tomorrow · 3 cards · Spanish", "Accept for tomorrow", "Not tomorrow", "Always accept from Andrei", "Block Andrei", "Report", "Added to your 7:00 wake-up", "Andrei's 3 cards replace your usual ones tomorrow. He'll see your score when you're up.", "No problem", "Andrei won't be told. Your usual Spanish cards stay on for tomorrow.", "Undo", "Good night", "Morning duel", "Thursday · Spanish · same 3 cards", "You lead 4–3 this month", "Rematch tomorrow", "Rematch set for tomorrow", "Send GG", "GG sent!". Spec texts: "Already dueling tomorrow", "You have no alarm tomorrow", "Andrei didn't play", "Andrei didn't accept". No Share result.
- Same rules as part 1: the executor never runs Gradle or tests; the user does. No commit until the user says so. `HOW_IT_WORKS.md`, `PROJECT_MAP.md` change with the code. SunupTheme tokens only; `safeDrawingPadding()`; MVI; `Result` not exceptions.

## Review Focus

1. **A broken or missing duel on the morning:** the alarm is still stopped with the usual cards. Test: `WakeSessionPlannerTest.aBrokenDuelFallsBackToTheUsualCards` (Task 5).
2. **Preview, test alarm, wake-check re-ring:** never use or use up the duel. Test: `WakeSessionPlannerTest.noDuelWhenNotAllowed` (Task 5) and the ViewModel passes `withDuel = countsForStreak` (reviewer reads it).
3. **A second alarm the same day:** usual cards (the duel was used up when its first card showed). Test: `WakeSessionPlannerTest.aStartedDuelIsNotUsedAgain` (Task 5).
4. **One duel per morning both ways, auto-accept included:** a friend whose morning is taken is not auto-accepted; accepting a second challenge says "Already dueling tomorrow". (SQL, Task 1; checked by the SQL review.)
5. **Emergency stop in the middle of a duel:** counts as played with the cards answered so far, no wake-up time. Test: `DuelPlayTrackerTest.stoppedHalfwayCountsWhatWasAnswered` (Task 5).

---

### Task 1: The server

**Files:** Create `supabase/migrations/20261124000001_duels.sql`; modify `docs/SUPABASE.md` (section 2 row and checks).

**Produces (all `public`, security definer, `set search_path = ''`, execute to `authenticated` only, one transaction, style of `20261123000002_friends.sql`):**
- Tables with RLS and no grants to `anon`/`authenticated`: `duels(id uuid pk default gen_random_uuid(), challenger uuid, friend uuid, day date, deck_name text check (char_length ≤ 60), cards jsonb check (jsonb_array_length(cards) = 3), status text check in ('SENT','ACCEPTED','DECLINED','CANCELLED'), gg_challenger bool default false, gg_friend bool default false, created_at)`, `duel_plays(duel_id, user_id, right_count int 0..3, millis int ≥ 0, up_at timestamptz null, per_card boolean[], played_at, pk (duel_id, user_id))`, `duel_auto_accept(user_id, from_user, pk both)`, `reports(id, reporter, reported, duel_id, deck_name, cards jsonb, created_at)`. All user columns `references auth.users on delete cascade`.
- Helper `morning_taken(who uuid, on_day date) returns boolean`: a duel on that day with `who` as challenger in SENT/ACCEPTED/DECLINED, or as friend in ACCEPTED. (A declined challenge still takes the challenger's morning: they play it.)
- `send_duel(friend uuid, on_day date, deck_name text, cards jsonb) returns table(duel_id uuid, outcome text)`: friends and not blocked, else exception; `on_day` between UTC today and today + 2; caller's morning taken → `(null, 'BUSY')`; lock the pair (`lock_pair`); insert SENT; then auto-accept (status ACCEPTED, outcome 'ACCEPTED') when the friend's `ask_before_cards` is false or `duel_auto_accept(friend, caller)` exists, **and** the friend's morning isn't taken; else 'SENT'.
- `answer_duel(duel uuid, accept boolean) returns text`: only the friend; day not past (UTC today − 1); accept from SENT or DECLINED → 'BUSY' if the friend's morning is taken by another duel, else ACCEPTED/'ACCEPTED'; decline from SENT or ACCEPTED-not-played → DECLINED/'DECLINED'; anything else 'GONE'. Takes `lock_pair`.
- `cancel_duel(duel uuid)`: challenger, status SENT → CANCELLED.
- `set_always_accept(other uuid, on boolean)`: friends only.
- `record_duel_play(duel uuid, right_count int, millis int, up_at timestamptz, per_card boolean[])`: a party; challenger with any status but CANCELLED, friend only ACCEPTED; `on conflict do nothing` (first play counts).
- `send_gg(duel uuid)`: sets the caller's side.
- `report_duel(duel uuid)`: the friend reports the challenger: copies `deck_name` and `cards` into `reports`.
- `my_duels(from_day date) returns table(duel_id, opponent_id, opponent_name, opponent_username, opponent_color, i_challenged bool, day date, deck_name, cards jsonb, status text, my_play jsonb, their_play jsonb, gg_from_them bool, gg_sent bool, always_accept bool)`: duels where the caller is a party, `day >= from_day`, not CANCELLED, not blocked either way. To the challenger a DECLINED duel reads 'SENT' while `day >= UTC today − 1`. `their_play` only when `my_play` exists or `day < UTC today − 1`. Plays as `{"right":2,"millis":41000,"up_at":"…","per_card":[true,false,true]}`. `always_accept`: whether the caller auto-accepts from the opponent.

- [ ] **Step 1:** Write the migration.
- [ ] **Step 2:** SUPABASE.md section 2: the file's row; checks (four new tables, none Unrestricted, no globe on any of them).
- [ ] **Step 3:** Review by a fresh reviewer: privacy (strangers, blocks, decline not revealed, plays not visible early), the one-duel-per-morning rule both ways under races, Review Focus 4.

### Task 2: The domain

**Files:** Create `core/domain/src/commonMain/kotlin/dev/victorc/sunup/core/domain/duel/Duel.kt`, `.../duel/DuelRepositories.kt`, `.../duel/DuelScore.kt`, `.../wakeup/FirstAlarmOn.kt`; tests `core/domain/src/commonTest/.../duel/DuelScoreTest.kt`, `.../wakeup/FirstAlarmOnTest.kt`.

**Produces:**
```kotlin
data class DuelCard(val content: CardContent, val label: String, val noteId: String? = null)
data class DuelPlay(val right: Int, val millis: Long, val upAt: Instant?, val perCard: List<Boolean>)
enum class DuelStatus { WAITING, ACCEPTED, DECLINED }
data class Duel(
    val id: String, val opponent: Person, val iChallenged: Boolean, val day: LocalDate, val deckName: String,
    val cards: List<DuelCard>, val status: DuelStatus, val mine: DuelPlay?, val theirs: DuelPlay?,
    val ggFromThem: Boolean, val ggSent: Boolean, val alwaysAccept: Boolean,
)
/** The phone's copy. [startedAt]: its first card was shown (used up). */
data class LocalDuel(
    val id: String, val day: LocalDate, val deckName: String, val opponentName: String, val iChallenged: Boolean,
    val cards: List<DuelCard>, val startedAt: Instant? = null, val play: DuelPlay? = null, val playSent: Boolean = false,
)
enum class SendOutcome { SENT, ACCEPTED, BUSY }
data class SentDuel(val duelId: String?, val outcome: SendOutcome)
enum class AnswerOutcome { ACCEPTED, DECLINED, BUSY, GONE }

interface DuelRepository {   // Supabase, in :core:sync
    suspend fun send(friendId: String, day: LocalDate, deckName: String, cards: List<DuelCard>): Result<SentDuel, FriendsError>
    suspend fun duels(fromDay: LocalDate): Result<List<Duel>, FriendsError>
    suspend fun answer(duelId: String, accept: Boolean): Result<AnswerOutcome, FriendsError>
    suspend fun cancel(duelId: String): EmptyResult<FriendsError>
    suspend fun setAlwaysAccept(userId: String, on: Boolean): EmptyResult<FriendsError>
    suspend fun recordPlay(duelId: String, play: DuelPlay): EmptyResult<FriendsError>
    suspend fun sendGg(duelId: String): EmptyResult<FriendsError>
    suspend fun report(duelId: String): EmptyResult<FriendsError>
}
interface LocalDuelRepository {   // Room, in :core:data
    suspend fun save(duel: LocalDuel): EmptyResult<DataError.Local>      // an existing row keeps startedAt, play, playSent
    suspend fun waitingOn(day: LocalDate): LocalDuel?                    // not started
    suspend fun markStarted(id: String, at: Instant): EmptyResult<DataError.Local>
    suspend fun savePlay(id: String, play: DuelPlay): EmptyResult<DataError.Local>
    suspend fun unsentPlays(): List<LocalDuel>
    suspend fun markPlaySent(id: String): EmptyResult<DataError.Local>
    suspend fun all(): List<LocalDuel>
    suspend fun remove(id: String): EmptyResult<DataError.Local>
}
/** Never suspends, never throws; does nothing before the first unlock or signed out. */
interface DuelSync { fun afterMorning(); fun whenOpened() }
/** 3 cards from a deck, picked like morning cards; null when the deck can't give 3. */
fun interface DuelCardSource { suspend fun pick(deckId: String): List<DuelCard>? }

enum class DuelOutcome { WAITING, WON, LOST, DRAW, NOT_ACCEPTED, NOBODY_PLAYED }
object DuelScore {
    fun outcome(duel: Duel, today: LocalDate): DuelOutcome
    /** Wins only (mine to theirs) against [opponentId] in [today]'s calendar month. */
    fun lead(duels: List<Duel>, opponentId: String, today: LocalDate): Pair<Int, Int>
}
/** The earliest enabled alarm ringing on [day] (repeating on its weekday, or a one-off whose next ring falls on it); never the test alarm. */
fun firstAlarmOn(alarms: List<WakeAlarm>, day: LocalDate, now: LocalDateTime): LocalTime?
```
`outcome` rules: not ACCEPTED → `NOT_ACCEPTED` once `day < today` or after I played, else `WAITING`; ACCEPTED and both played → more `right` wins, then less `millis`, same both → `DRAW`; one played → that one wins once `day < today`, else `WAITING`; none and `day < today` → `NOBODY_PLAYED`, else `WAITING`.

- [ ] **Step 1: Failing tests.** `DuelScoreTest`: `moreRightWins` (3/3 41 s vs 2/3 58 s → WON); `timeBreaksATie` (2/3 40 s vs 2/3 50 s → WON; reversed → LOST); `sameBothWaysIsADraw`; `theirsOnlyAfterTheDay` (accepted, only I played, day = today → WAITING; day = yesterday → WON); `notAcceptedNeverCounts` (status WAITING, I played, yesterday → NOT_ACCEPTED; declined → NOT_ACCEPTED); `nobodyPlayed`; `leadCountsWinsThisMonth` (Nov: 2 won, 1 lost, 1 draw, an Oct win, another opponent's win → 2 to 1). `FirstAlarmOnTest`: `repeatingOnThatWeekday` (Mon–Fri 07:00, day Thursday → 07:00; Saturday → null); `earliestOfSeveral` (07:30 and 06:45 → 06:45); `oneOffRingsTomorrowWhenItsTimePassed` (one-off 07:00, now 22:00 Wed, day Thu → 07:00; now 06:00 Thu, day Thu → 07:00; day Fri → null); `offAndTestAlarmIgnored`.
- [ ] **Step 2:** User runs: FAIL. **Step 3:** Implement. **Step 4:** User runs: PASS.

### Task 3: The phone's copy

**Files:** Create `core/database/.../duel/DuelCardJson.kt`; modify `entity/Entities.kt` (`DuelEntity`), `dao/Daos.kt` (`DuelDao`), `SunupDatabase.kt` (entity, `version = 4`, `AutoMigration(from = 3, to = 4)`), `androidMain/.../DatabaseModule.kt` and `IosApp.kt`'s `iosDatabaseModule` (DAO single); create `core/data/.../RoomLocalDuelRepository.kt`, modify `DataModule.kt`; tests `core/database/src/commonTest/.../duel/DuelCardJsonTest.kt`, `core/data/src/commonTest/.../LocalDuelRepositoryTest.kt` (with a fake `DuelDao`, as other `core:data` tests do; if none exist, test `DuelCardJson` and the entity mappers only and say so in the ledger).

**Interfaces:**
- `object DuelCardJson { fun encode(cards: List<DuelCard>, withNotes: Boolean): String; fun decode(text: String): List<DuelCard> }`: one private `@Serializable` class per `CardContent` type, tagged by `game`; enums by name; `decode` throws on bad input (callers catch).
- `@Entity(tableName = "duels") DuelEntity(@PrimaryKey id, epochDay: Long, deckName, opponentName, iChallenged: Boolean, cardsJson: String, startedAt: Long?, playJson: String?, playSent: Boolean, updatedAt: Long, deletedAt: Long? = null)`, index on `epochDay`.
- `DuelDao`: `upsert`, `get(id)`, `waitingOn(epochDay)` (`startedAt IS NULL AND deletedAt IS NULL`, first by id), `unsentPlays()`, `all()`.
- `RoomLocalDuelRepository(dao: DuelDao, clock: Clock) : LocalDuelRepository` with `safeLocal`; `save` merges with an existing row (keeps `startedAt`, `play`, `playSent`); `remove` sets `deletedAt`.

- [ ] **Step 1: Failing tests.** `DuelCardJsonTest`: `everyCardTypeComesBack` (one of each `CardContent` type incl. `NameOnMap` with `optionIds` and `FindOnMap`, labels and note ids → equal after encode/decode); `withoutNotesDropsNoteIds`; `badTextThrows`. Repository (if testable): `saveKeepsStartedAndPlay`, `waitingOnSkipsStartedAndRemoved`.
- [ ] **Step 2:** User runs: FAIL. **Step 3:** Implement; the build writes `core/database/schemas/…/4.json` (commit it). **Step 4:** User runs: PASS.

### Task 4: The Supabase side

**Files:** Create `core/sync/.../duel/DuelRows.kt`, `SupabaseDuelRepository.kt`, `UnavailableDuelRepository.kt`, `SupabaseDuelSync.kt`; modify `SyncModule.kt`; tests `core/sync/src/commonTest/.../duel/DuelRowsTest.kt`, `DuelSyncTest.kt`.

**Interfaces:**
- `DuelRow` (snake_case keys of `my_duels`; `cards: JsonElement`; plays as `PlayRow?(right, millis, up_at: String?, per_card)`) `.toDomain(): Duel?` (null when cards don't decode; status 'SENT' → WAITING).
- `SupabaseDuelRepository(client)`: copies `SupabaseFriendsRepository`'s `call`/`attempt`; `send` passes `cards` as `Json.parseToJsonElement(DuelCardJson.encode(cards, withNotes = false))`; parameters `friend`, `on_day`, `deck_name`, `cards`, `duel`, `accept`, `other`, `on`, `right_count`, `millis`, `up_at`, `per_card`, `from_day`.
- `SupabaseDuelSync(server: Lazy<DuelRepository?>, account: Lazy<AccountRepository>, local: Lazy<LocalDuelRepository>, unlocked: DeviceUnlocked, scope, clock, timeZone) : DuelSync`. `afterMorning()`: uploads `unsentPlays()` then marks them sent. `whenOpened()`: the same, then `duels(today − 1)`: saves every ACCEPTED duel (and my own WAITING/DECLINED ones) for today or tomorrow not yet on the phone; removes a local duel not started when the server says it's gone (friend side: not ACCEPTED; challenger side: missing from the list). Both: nothing before `unlocked`, nothing unless SignedIn (5 s wait like `SupabaseSunriseSharing`), never throws.
- `syncModule`: `single<DuelRepository>` (Supabase or Unavailable), `single<DuelSync>`.

- [ ] **Step 1: Failing tests.** `DuelRowsTest`: `aDuelDecodes` (JSON as `my_duels` returns it → `Duel` with 3 cards, plays, `Instant` up time); `sentReadsAsWaiting`; `badCardsGiveNull`. `DuelSyncTest` (pretend server, local, account): `anAcceptedDuelForTomorrowIsSaved`; `aLocalDuelKeepsItsPlay` (already local with `startedAt` → not reset); `aPlayIsSentOnceAndMarked`; `lockedPhoneDoesNothing` (account never asked); `signedOutDoesNothing`; `aWithdrawnChallengeIsRemoved`; `aFailureNeverThrows`.
- [ ] **Step 2:** User runs: FAIL. **Step 3:** Implement. **Step 4:** User runs: PASS.
- [ ] **Step 5:** Fresh reviewer for Tasks 3–4 (supabase-kt calls, direct boot, the Room auto-migration).

### Task 5: The morning

**Files:** Modify `feature/wakeup/domain/.../WakeSessionPlanner.kt` (implements `DuelCardSource`; `duels: LocalDuelRepository` parameter; `plan(alarm, withDuel)`; `WakePlan.duel`), create `.../DuelPlayTracker.kt`; modify `feature/wakeup/presentation/.../WakeUpViewModel.kt`, `WakeUpModule.kt` (planner gets `duels = get()`; `factory<DuelCardSource> { get<WakeSessionPlanner>() }`; ViewModel gets `duels = get()`, `duelSync = lazy { get() }`), `WakeUpScreen.kt` (ringing text for a duel); tests in `feature/wakeup/domain/src/commonTest/`: `WakeSessionPlannerTest.kt` (add), `DuelPlayTrackerTest.kt`.

**Interfaces:**
- `suspend fun plan(alarm: WakeAlarm?, withDuel: Boolean = false): WakePlan`; `WakePlan(…, val duel: LocalDuel? = null)`. With `withDuel` and `duels.waitingOn(today)` → silencing = its 3 cards as `MorningCard(content, label = "Duel vs ${opponentName} · ${deckName}")`, with `note`/`state` loaded (`notes.getNote(noteId)`, state from `reviews.statesInDeck(note.deckId)` FORWARD, or a new `ReviewState`) only when `noteId` is set; bonus as the usual plan's; anything thrown → the usual plan.
- `override suspend fun pick(deckId: String): List<DuelCard>?`: 3 cards from that deck like `planFromDeck` / `geographyPlan` (no Quick math padding), with `noteId`; null under 3.
- `class DuelPlayTracker(cardCount: Int, startedAt: Instant) { fun answered(index: Int, rightFirstTry: Boolean); fun finish(at: Instant, upAt: Instant?): DuelPlay }` (`perCard` false for unanswered; `millis = at − startedAt`).
- `WakeUpViewModel(…, duels: LocalDuelRepository, duelSync: Lazy<DuelSync>, timeZone)`: `planner.plan(alarm, withDuel = countsForStreak)`; on `startPhase(SILENCING)` with `plan.duel`: `duels.markStarted`, tracker; in `solve` during SILENCING: `tracker.answered(position, !solved.struggled)`; at `stopsAlarm`: `duels.savePlay(id, tracker.finish(now, upAt = now))` then `runCatching { duelSync.value.afterMorning() }`; on Emergency stop during a duel: `finish(now, upAt = null)`, same save. The ringing screen says "Morning duel · 3 cards" in place of the card count line.

- [ ] **Step 1: Failing tests.** Planner: `aDuelReplacesTheSilencingCards` (Gentle mode, duel waiting → 3 silencing cards, its contents, labels "Duel vs Andrei · Spanish"); `noDuelWhenNotAllowed` (`withDuel = false` → usual plan, `waitingOn` never asked); `aStartedDuelIsNotUsedAgain`; `aBrokenDuelFallsBackToTheUsualCards` (`waitingOn` throws → usual plan); `challengerCardsCarryTheirNotes` / `friendCardsHaveNoNote`; `pickGivesThreeCardsWithNoteIds`; `aTinyDeckCantDuel`. Tracker: `rightAndTime` (answers true, false, true; 41 s → right 2, millis 41000, perCard [true,false,true]); `stoppedHalfwayCountsWhatWasAnswered` (one answered right, finish with `upAt = null` → right 1, perCard [true,false,false], upAt null).
- [ ] **Step 2:** User runs: FAIL. **Step 3:** Implement (existing planner tests get a pretend `LocalDuelRepository` whose `waitingOn` answers null). **Step 4:** User runs: PASS.
- [ ] **Step 5:** Fresh reviewer: Rule #1, previews/test/re-ring, the fallback, iOS (`MainViewController` path unchanged).

### Task 6: Challenge a friend (mockup 17, Duel only)

**Files:** In `feature/friends/presentation`: create `ChallengeViewModel.kt`, `ChallengeScreen.kt`, `DuelText.kt` (`CardContent.question(): String` — PickMeaning prompt, TrueFalse statement, FillTheGap sentence, TypeIt prompt, QuickMath question, MatchPairs "Match 4 pairs", FindOnMap "Find {name} on the map", NameOnMap "Which country is this? ({region})"; `DuelOutcome` texts; weekday names); modify `FriendsModule.kt`, `build.gradle.kts` if needed; test `ChallengeViewModelTest.kt`.

**Interfaces:** `ChallengeViewModel(friendId: String, friendName: String, deckName: String?, decks: DeckRepository, cards: DuelCardSource, alarms: WakeAlarmRepository, duels: DuelRepository, local: LocalDuelRepository, seen: FriendRequestsSeen, clock, timeZone)`. State: decks (name; geography decks too), selected deck (by `deckName` when given), the 3 questions, `alarmTime` (`firstAlarmOn(tomorrow)`), `sent`, message. `OnPickDeck(id)` → `cards.pick(id)` (null → "This deck needs 3 cards to duel."); `OnShuffle` → pick again; `OnSend` → `duels.send(friendId, tomorrow, deck.name, cards)` → SENT/ACCEPTED: `local.save(LocalDuel(id, tomorrow, deck.name, friendName, iChallenged = true, cards))`, `seen.changed()`, sent; BUSY → "Already dueling tomorrow". No alarm tomorrow → "You have no alarm tomorrow", Send disabled. Texts: title "Challenge {name}", "Pick a deck", "Same 3 cards for both of you", button "Challenge {name}", then "Challenge sent" with "Arrives in {name}'s wake-up tomorrow · they accept it tonight" (ACCEPTED: "{name} accepts challenges automatically") and "Plays in your {07:00} wake-up".

- [ ] **Step 1: Failing tests:** `picksThreeCardsFromTheDeck`; `aDeckWithTooFewCardsSaysSo`; `noAlarmTomorrowCantSend`; `sendingSavesTheDuelOnThePhone` (local saved with `iChallenged`, note ids kept); `busySaysAlreadyDueling`; `rematchPreselectsTheDeck`.
- [ ] **Step 2:** User runs: FAIL. **Step 3:** Implement. **Step 4:** User runs: PASS.

### Task 7: An incoming challenge, and the Friends tab's duel parts

**Files:** Create `IncomingDuelViewModel.kt`, `IncomingDuelScreen.kt` (mockup 18); modify `FriendsViewModel.kt` / `FriendsScreen.kt` (challenges, Challenge a friend, Last duel, friend menu "Challenge", the dot), `FriendsGate.kt` (`SunriseWhenOpened` becomes `FriendsWhenOpened`: sunrise `catchUp()` and `DuelSync.whenOpened()`; the dot also counts waiting challenges), `FriendsModule.kt`; tests `IncomingDuelViewModelTest.kt`, additions to `FriendsViewModelTest.kt`, `FriendsDotViewModelTest.kt`.

**Interfaces:**
- `IncomingDuelViewModel(duelId, duels: DuelRepository, local: LocalDuelRepository, friends: FriendsRepository, alarms: WakeAlarmRepository, seen, clock, timeZone)`: loads `duels(today)` and finds it. Shows "{name} challenges you tomorrow · 3 cards · {deck}", the 3 questions with "answer at {07:00}" (answers never shown), "Always accept from {name}" (switch → `setAlwaysAccept`), **Accept for tomorrow** → `answer(true)` → ACCEPTED: `local.save(LocalDuel(…, iChallenged = false, cards))`, "Added to your 7:00 wake-up" + the replace text + **Good night**; BUSY → "Already dueling tomorrow"; GONE → "This challenge isn't there anymore". **Not tomorrow** → `answer(false)` → "No problem" + "{name} won't be told. Your usual {deck} cards stay on for tomorrow." + **Undo** (→ accept). No alarm on the day → "You have no alarm tomorrow" and Accept disabled. **Block {name}** (confirm, `friends.block`, close), **Report** (`report`, "Thanks. We'll look at it.").
- `FriendsState` gains `challenges: List<ChallengeUi(duelId, text)>` (incoming WAITING for today/tomorrow), `myChallenge: MyChallengeUi?(duelId, text "Waiting for {name} · tomorrow")` with **Cancel** (`cancel` + `local.remove`), `lastDuel: LastDuelUi?(duelId, "vs {name}")`; actions `OnOpenChallenge(duelId)`, `OnCancelChallenge(duelId)`, `OnChallenge(person)`, `OnOpenLastDuel`; events `OpenIncoming(duelId)`, `OpenChallenge(friendId, name)`, `OpenResult(duelId)`. **Challenge a friend** opens a sheet listing friends.

- [ ] **Step 1: Failing tests.** Incoming: `showsQuestionsNotAnswers`; `acceptSavesTheCardsOnThePhone`; `busySaysAlreadyDueling`; `notTomorrowThenUndo`; `noAlarmCantAccept`; `alwaysAcceptIsSaved`. Friends: `incomingChallengesShow`; `cancellingMyChallengeRemovesItEverywhere`; `lastDuelLinksToTheResult`. Dot: `aWaitingChallengeShowsTheDot`.
- [ ] **Step 2:** User runs: FAIL. **Step 3:** Implement. **Step 4:** User runs: PASS.

### Task 8: The result, Rematch, GG, Home, navigation

**Files:** Create `DuelResultViewModel.kt`, `DuelResultScreen.kt` (mockup 19); modify `feature/alarms/presentation/.../HomeViewModel.kt`, `HomeScreen.kt`, `AlarmsModule.kt` (Home's duel card), `shared/.../App.kt` (`ChallengeRoute(friendId, name, deckName?)`, `IncomingDuelRoute(duelId)`, `DuelResultRoute(duelId)`, `FriendsWhenOpened()`, Home's `onOpenDuel`); tests `DuelResultViewModelTest.kt`, Home test if `HomeViewModelTest` exists (else note it in the ledger).

**Interfaces:**
- `DuelResultViewModel(duelId, duels: DuelRepository, clock, timeZone)`: "Morning duel", "{Thursday} · {deck} · same 3 cards", You vs {name}: "{2}/3", "{41} s · up at {7:00}" (no up time: "stopped"), `DuelScore.outcome` line ("You won", "{name} won", "A draw", "{name} didn't play", "{name} didn't accept", "Waiting for {name}"), "You lead 4–3 this month" (`lead`; "{name} leads 3–4", "4–4 this month"; hidden at 0–0), each card: question, right answer, ✓/✗ for each side; **Rematch tomorrow** → event `OpenChallenge(friendId, name, deckName)`; **Send GG** → `sendGg` → "GG sent!"; "{name} sent GG" when `ggFromThem`.
- `HomeViewModel` gains `duels: DuelRepository` (only read when signed in, once per start); `HomeState.duel: HomeDuelUi?(duelId, title, incoming)` — an incoming challenge ("{name} challenges you tomorrow") first, else a finished duel from today or yesterday ("Duel result · You won vs {name}"); event `OpenDuel(duelId, incoming)`; `HomeRoot(…, onOpenDuel: (String, Boolean) -> Unit = { _, _ -> })`; the card sits right under the alarm card.

- [ ] **Step 1: Failing tests:** Result: `aWinReadsRight` (3/3 41 s vs 2/3 58 s → "You won", "3/3", "41 s · up at 07:00"); `theirSideWaitsUntilTheyPlay`; `leadLine`; `ggOnce`; `rematchOpensChallengeWithTheDeck`. Home (if testable): `anIncomingChallengeShowsOnHome`.
- [ ] **Step 2:** User runs: FAIL. **Step 3:** Implement. **Step 4:** User runs: PASS.

### Task 9: Docs, review, trying it

- [ ] **Step 1:** `HOW_IT_WORKS.md` (the duel under Friends; the morning steps mention it), `PROJECT_MAP.md` (new files, key flow "Duel"), `ROADMAP.md` (M9 duel ticked, untested).
- [ ] **Step 2:** Whole-branch review by a fresh reviewer (most capable model) with the Review Focus; fix Critical and Important with a failing test first.
- [ ] **Step 3: User:** run the SQL file; build (the database goes to version 4); with two accounts: challenge, accept (and Not tomorrow / Undo), both play the next morning (also with Wi-Fi off), result on both phones, Rematch, Send GG; an alarm later the same day uses the usual cards; alarms ring with Wi-Fi off.
- [ ] **Step 4:** Commit when the user says so; merge into `supabase-integration` after testing.
