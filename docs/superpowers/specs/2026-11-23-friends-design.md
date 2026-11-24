# Friends and the morning duel: design

Roadmap M9, reduced to what matters now. Decided with Victor on 2026-11-23. Builds on the Sunup account (M7: profile, @username, "Who can reach me" choices, Supabase).

## Why

Victor sees friends as the most important part of the app: waking up is easier when people you know can see whether you did, and a morning race against a friend is a reason to get up on time. It is also what an account is for, beyond backup.

## What it is

1. **A Friends tab** (the fourth tab, after Progress): your friends, and for each one when they woke up this morning and their streak.
2. **Adding friends** by username, by invite code, and by invite link; the other person accepts or declines.
3. **The morning duel:** challenge a friend for tomorrow with three cards from one of your decks (or a map). Both of you get the same three cards as your wake-up cards. Afterwards both see who won.

## Goals

- See at a glance which friends are up this morning, and when they woke up.
- Make adding a friend easy, including someone who doesn't have Sunup yet (as far as possible without a domain, see Constraints).
- A duel that feels like a real morning race, and is fair to the person who has to wake up to it (they accept it the night before).

## Non-goals (not now; may come later)

- "Send a sun", nudging a sleeping friend, Cheer.
- Sending cards outside a duel ("Quiz them", "Surprise").
- Squads (M10), the Sleepyhead pet (mockups P1 to P6), Share result.
- Push notifications to other phones. Nothing reaches a phone that isn't open: requests, challenges and wake-up times appear when the app is opened.
- Live "online" status (decided before: never).

## Anti-goals (a failure even if it works)

- Anything on the path from "alarm scheduled" to "alarm rings" depending on the network, friends or Supabase (Rule #1). The duel's cards are on the phone the night before; if they aren't, the usual cards are used.
- A stranger being able to send you cards, or see your mornings.
- Seeing a friend's mornings when they turned "Share my sunrises with friends" off.
- A duel making the alarm impossible to stop.

## Constraints

- **No push:** no paid Apple Developer account yet (APNs), and Firebase isn't set up. Everything is read when the app or the Friends tab opens.
- **No domain yet:** a link that opens Sunup or the app store needs a domain the app owns (Android App Links, iOS Universal Links). Until then, invites are a code plus a `sunup://invite/<CODE>` link (opens Sunup when installed; some chat apps don't make it tappable, so the code is always in the message). When the domain exists, the link becomes `https://…/invite/<CODE>`, with the same handling in the app.
- **Supabase Free plan;** one phone per person; the existing privacy choices: "Who can find me by username" (Anyone, Friends of friends, No one; No one = only the invite works), "Ask me the night before" (cards from friends), "Share my sunrises with friends".
- Follow the mockups: 12 (Friends), M5 (Add a friend), M8 (no account), M9 (no friends yet), 17 (Wake a friend up, duel only), 18 (Cards from a friend), 19 (Morning duel). Leave out what isn't built now (the squad banner, Send a sun, Cheer, Quiz them, Surprise, Share result).

## Approaches considered

1. **Supabase tables with privacy rules, plus a few server-side functions for the sensitive steps (chosen).** Each table has Row Level Security so a person reads only their own rows and what a friend chose to share. Username search, accepting a request, and accepting a duel go through SQL functions that check the rules (friendship, block, "Who can find me"). The app reads on open. Fits the existing account and backup code, no extra servers.
2. **Edge Functions for every social action.** All rules in server code. More to deploy and keep running, for no gain at this size.
3. **Live updates (Supabase Realtime).** Changes appear instantly. Battery and complexity for something checked once a morning; and it leans toward "online status", which was ruled out.

Victor left the how to the builder; approach 1 is the builder's call, stated to him.

## How it works

### Built in two parts, each tested on a phone before the next

- **Part 1, Friends:** the tab, adding and removing friends, requests, wake-up times.
- **Part 2, Duel:** challenge, accept, the morning, the result.

### The Friends tab (mockup 12, adapted)

```
Friends
THIS MORNING
(A) Andrei   Up at 06:41 · 34-day streak
(I) Ioana    Up at 06:58 · 9-day streak
(E) Elena    Not up yet
[ Challenge a friend ]   [ Last duel · vs Andrei ]     (part 2)
[ Add a friend ]
```

- Each friend: avatar (their colour and letter), name, and either "Up at HH:MM · N-day streak" or "Not up yet". The longest streak gets the crown (mockup 12). Friends who don't share sunrises show their name only.
- **Requests** sent to you appear at the top: "Mia (@mia.k) wants to be friends · Accept · Decline". Declining is silent.
- **Remove a friend** and **Block** from a friend's row (long press or a small menu).
- **Without an account** (mockup M8): the example list, "Wake up together…", **Make an account** / **I already have one · Sign in** (both lead to the account flow that exists).
- **Account but no friends** (mockup M9): the three steps, **Share invite link**, **Find by username**.
- A badge on the tab when there is a request (part 1) or a challenge (part 2) waiting.

### Adding a friend (mockup M5)

- **Your invite code** (like `SUN-4K7Q9M`, one per person, made by the server) and **Share invite link**: the phone's share sheet with "Wake up with me on Sunup! Code SUN-4K7Q9M · sunup://invite/SUN-4K7Q9M".
- **Opening an invite link or typing a code** shows "Add Alex (@alex.sunrise) as a friend?" and sends a request. Someone who opens a link without an account is asked to make one first (the existing flow), then sees the same question.
- **Find by username:** type a username; results follow each person's "Who can find me" choice: Anyone; Friends of friends (only if you already share a friend); No one (never found: only their invite works). Each result shows "2 friends in common" when true (mockup M5).
- **"They have to accept before you can send them cards."** A request is pending until accepted; either side can cancel or decline. Blocked people can't find, add or challenge you, and never learn they were blocked.

### Wake-up times

- When a morning ends with the person up (the existing moment a morning is marked UP), the phone sends one small note: the day, the time they were up, and their current streak. Only when "Share my sunrises with friends" is on. Never while the alarm rings; best effort, and sent again when the app next opens if it failed.
- Friends see today's note. A note from an earlier day isn't "this morning".

### The duel (part 2)

- **Challenge** (mockup 17, the Duel mode only): pick a friend, pick one of your decks or a map pack, **Challenge Andrei**. Always for tomorrow morning. Three cards picked from the deck the way morning cards are picked today. Shown: "Arrives in Andrei's wake-up tomorrow · they accept it tonight".
- **Accepting** (mockup 18): the friend sees it when they next open Sunup (a card on Home and the Friends tab badge): "Alex challenges you tomorrow · 3 cards · Spanish", questions visible, answers hidden, **Accept for tomorrow** / **Not tomorrow** (silent), **Always accept from Alex**, **Block**, **Report**. With "Ask me the night before" turned off, or "Always accept from Alex" on, a challenge is accepted by itself, but the cards still only reach the phone when the app is opened before the morning.
- **One duel per morning.** Accepting one makes any other challenge for the same morning show "Already dueling tomorrow".
- **On accept, the three cards download to the phone at once.** The morning needs no internet.
- **The morning:** the duel's three cards replace the cards that stop the alarm (the usual silencing cards), whatever the wake-up mode; the bonus round and the wake-up check stay as they are. The challenger plays the same three cards on their own alarm. If the cards aren't on the phone, the usual cards are used and the duel counts as not played.
- **Score:** cards right on the first try; a tie is broken by the time taken to answer the three cards (from the first card shown to the last answer). The wake-up time is shown, but doesn't count.
- **Result** (mockup 19): once both have played (seen when the app opens), "You 3/3 · 41 s · up at 7:00" vs "Andrei 2/3 · 58 s · up at 6:41", each card with who got it right, "You lead 4–3 this month", **Rematch tomorrow** (a new challenge with the same deck, new cards) and **Send GG** (shown on their result). A duel not played by the end of that day expires: "Andrei didn't play".
- **Report** sends the duel's cards and the sender to a reports table the app's owner reviews (app stores require a way to report content people send each other).

### Duel rules (settled by the builder after a review; Victor checks them)

- **One duel per person per morning, both ways.** Sending a challenge or accepting one takes your morning. While a challenge you sent is waiting, you can't send or accept another for that morning, and you can cancel it. A challenge you received but haven't answered doesn't take your morning.
- **The challenger always plays.** The three cards are on the challenger's phone from the moment they send, and their next morning uses them whether or not the friend has accepted yet (nothing is pushed, so the phone can't know). If the friend declines or never accepts, the result says "Andrei didn't accept" and nothing counts.
- **Which alarm:** the first alarm that rings on the duel's date and is stopped with cards (not a preview, not the test alarm). Accept and Challenge show which one ("Arrives in your 7:00 wake-up"); with no alarm on that date they say so and can't be used ("You have no alarm tomorrow"). Any time of day counts; a later ring that day uses the usual cards.
- **Emergency stop during the duel** counts as played, with the cards answered so far.
- **Learning and stats:** for the friend, the duel's cards aren't theirs, so they don't enter their spaced repetition or "Learned/Remembered"; they do count as cards answered that morning and for the streak. For the challenger, the cards are from their own deck, so the duel morning counts like any morning (progress moves as usual).
- **Who wins:** both played: more right first, then less time; same both ways is a draw. Accepted and only one played: the one who played wins ("Andrei didn't play"). Not accepted, or the friend's cards never reached their phone: no result, not counted. "You lead 4–3 this month" counts wins only, per calendar month, between the two of you.
- **Each card is fixed when the challenge is sent:** the question, the answer, the wrong answers and, for maps, which game (Name the country or Find on the map), so both really play the same card.

### How part 2 is built (approved by Victor on 2026-11-24)

- **Cards are frozen when the challenge is sent.** The challenger's phone picks 3 cards from the deck the way morning cards are picked (the morning planner does it, behind an interface in `:core:domain`, so `:feature:friends` doesn't depend on `:feature:wakeup`) and stores what each card shows (question, choices, right answer, map and game). Supabase keeps that copy; the friend's phone downloads it on accept (or, auto-accepted, the next time the app opens). Only the challenger's own copy remembers which of their cards each one is, so their progress moves.
- **On the phone:** a local table of duels (a database version), never on the ring path: the morning planner reads it the way it reads decks, and anything missing or broken falls back to the usual cards. On Android before the first unlock after a restart, the database is locked: usual cards, duel not played.
- **The morning:** on the duel's date, the first real alarm stopped with cards (not a preview, the test alarm or the wake-up check's re-ring) uses the duel's 3 cards as its silencing cards whatever the mode; showing the first one uses the duel up. Bonus round and wake-up check unchanged.
- **The result** is kept on the phone and sent after the alarm stops (once the phone was unlocked), or the next time the app opens.
- **Screens:** Challenge (mockup 17, Duel only), Incoming challenge (18), Result (19), the Friends tab's challenge parts, and a card on Home. Without push, a friend only sees a challenge when they open Sunup.

## Decided by Victor

- Only: the Friends tab with wake-up times, adding friends (username, code, invite link), and the duel. The rest waits.
- Follow the mockups, leaving out what isn't built.
- The duel's cards: the challenger picks one of their decks, or a map pack.
- The duel's cards replace the cards that stop the alarm.
- Timing as in the mockup: answer time breaks a tie; wake-up time shown for fun.

## Calls made by the builder, stated to Victor

- Approach 1 (tables + privacy rules + a few server functions), no push, no live updates.
- Two parts, Friends then Duel.
- One duel per morning; an unplayed duel expires at the end of its day; Block and Report as above.
- Invite link as `sunup://` until the domain exists.

## Left to the builder

Table and column details, the server functions, how invite codes are made, how a duel's cards are stored and sent (they must carry every game, maps included), the phone's local copy of an accepted duel (a Room table, so a database version), how the morning planner picks the duel's cards, the "send it again when the app opens" queue for wake-up notes and duel results, time zones (the duel's day is a calendar date both play on their own clock), the tab icon, exact texts not in the mockups, module layout per PROJECT_MAP (likely `:feature:friends:presentation`, interfaces in `:core:domain`, Supabase side in `:core:sync`).

## Testing

Unit tests for: who can find whom (the three choices, blocks), the friends list (today's note vs older, sharing off), one duel per morning, the score (right first, then time), expiry. On phones (two accounts, which needs a second email the built-in sender accepts, see SUPABASE.md): add by username, by code and by link; accept and decline; wake-up time appears after a morning; challenge, accept, both play, result; alarms still ring with Wi-Fi off and a duel accepted.
