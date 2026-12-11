# How Sunup works

The current rules of the app, in plain words. Keep this in sync with the code: when a rule changes, change it here in the same commit. What's built vs. planned lives in [ROADMAP.md](../ROADMAP.md); why things are this way is under "Decisions since the PRD" there.

## First run

The first time the app opens (nothing saved yet says it's done), it shows seven screens before anything else. Back goes one screen back. Pip on these screens is the new, animated Pip (mockup row Q); with reduced motion he holds still and only his face changes.

1. **Welcome**: Pip pops up from behind a hill in a dawn sky and waves, "Good morning!" types itself in, then **Get started**, and **I already have an account** ("Signing in brings back your decks, alarms and streak."), which leads to restore instead of the screens below (see Account).
2. **What should we wake up with?** (pick one to continue; picking one makes Pip cheer and answer, and Continue wakes up):
   - **World geography**: pick a region to start with (Europe by default). Finishing adds that map pack, and the first alarm uses it.
   - **My own cards**: after the last screen, the Decks tab opens to make or import a deck. The alarm uses the first deck (Quick math until there is one).
   - **Quick mental math**: no deck; the alarm uses Quick math (or the first deck, once one exists).
3. **When should I wake you?**: time (hours by 1, minutes by 5, tap to type) and repeat days (Monday to Friday by default; none = once). The sky above follows the time: night (from 20:00), before sunrise (to 05:30) and first light (to 06:30) with stars and a sleepy Pip low behind the hill; sunrise (to 07:30) and bright morning with Pip up and awake (moving later wakes him up).
4. **This is for you**: no ads while you wake up; one card stops the alarm; a gentle check makes sure you stay up. **Hold to promise**: press and hold the round button for about 1.6 seconds (a ring fills and Pip stretches up; letting go early drains it). When it's full the phone buzzes, Pip celebrates with confetti, and **Let's go** appears. Screen readers get a plain "Promise" action.
5. **Let's make sure I can wake you** (mockup C1): one row per thing this phone has to allow, each with **Allow** (or **Show me**) until it's **Done**, and "N of M ready" with a green bar. Pip cheers each time one more row is done, and is happy once all are. The rows are checked again whenever the user comes back to the app.
   - **Notifications**: the system prompt the first time; after that, the app's notification settings.
   - **Exact alarms** (Android 12+): the "Alarms & reminders" setting. Android 13+ allows it for alarm clocks by itself.
   - **Show over lock screen** (Android 14+): the full-screen setting, so the card opens when it rings.
   - **Battery: no limits**: a one-tap system prompt (or the battery list if the phone has none).
   - **Autostart** (Xiaomi, Redmi, Poco, Samsung, Oppo, Realme, OnePlus, Vivo, Huawei, Honor only): opens the maker's screen, or Sunup's app info if it moved, with a hint of what to switch on. Android can't check this one, so it counts as done once opened.
   - **Try a test alarm**: rings softly in 10 seconds (it needs Exact alarms). It plays as Gentle: one card stops it, no wake-up check, nothing saved except that card's review.
   - **Continue** always works, even with rows not done.
6. **How hard is it to get you up?** (mockup C2): Gentle, Normal (Recommended) or Heavy sleeper, with "Your morning" step by step. **Set my 07:00 alarm** saves the first alarm (the chosen time, days and mode, no label), remembers that onboarding is done, and opens All set. If exact alarms aren't allowed it says so and stays.
7. **You're all set!** (mockup Q6): Pip celebrates, the alarm card flies into place and switches on, "See you at 07:00". **Go to Home** (or **Make my first cards**, which opens the Decks tab, for My own cards) ends onboarding; so does Back, since the alarm is already saved.

Onboarding shows again only if the app's data is cleared. If remembering "done" fails, it shows again next time (the alarm is already set).

## Home

After the first run the app opens on **Home**, the Alarm tab (the original Home mockup):

- **"Your alarms won't ring"** (Android, a yellow card above the alarm card) when notifications are off for Sunup, with **Turn on notifications** (Sunup's notification settings). For now **no notifications means no alarm** (see Setting alarms). Once they're on, the card asks instead for **show over the lock screen** on Android 14+ if that isn't allowed ("Your alarm can't open its screen", **Allow it**): there the alarm still rings and shows a notification to tap. The card is checked again each time the app comes back, and goes away by itself once the setting is on. Not on an iPhone, where AlarmKit shows the alarm.

- **Top:** "sunup", the streak (Pip and "12": sunrises in a row), the number of cards answered in every morning (bonus cards included), and the **account button**: your avatar (first letter, in your colour) when signed in, a person outline otherwise. It opens the account screens (see Account). On a build without Supabase keys the button isn't there.
- **Alarm card** (big, indigo): the alarm that rings next, with "Today", "Tomorrow" or the weekday, its time, days, deck and mode, and an on/off switch. Switching it off on Home keeps it on the card as "Off · enjoy the sleep-in" (so it doesn't jump to another alarm under your finger) until you leave Home; when you come back, the card shows the next alarm to ring again. With every alarm off, it shows the earliest one, off. (The alarm list is sorted by time of day; Home picks by the next ring, so days matter.) Tapping the card opens the **alarm list**; "All 3 ›" in its corner says so ("Alarms ›" with one alarm). No alarms at all: "No alarm set" and **Add alarm**.
- **New alarm** (yellow, floating in the bottom right corner, mockup F3): opens the editor on a new alarm. It stays in place while Home scrolls. Hidden while there are no alarms: the "No alarm set" card has **Add alarm** then.
- **Deck card:** the deck that alarm uses (Any deck = the first deck), with "24 of 60 cards learned" (countries for a map). Learned = answered right and not forgotten since. Tapping it opens the deck. No decks: "No deck yet", **Go to Decks**.
- **This week:** Monday to Sunday: a sun for a sunrise, a dash for a missed morning, a glowing ring for today, a dashed ring for no alarm or days still to come; "3 sunrises".
- **Preview tomorrow's wake-up** (a white button, so New alarm is the yellow one): plays that alarm's morning (its deck and mode) on the ringing screen, without sound, without the wake-up check, saving nothing.
- **On "You're up!":** two switches, both off at first. **Today's weather** asks for the phone's approximate location; **Next event today** asks for the calendar. The phone's prompt only appears when a switch is turned on; if the user says no, the switch stays off with a note about the phone's settings. A switch shows on only while the setting is on *and* the phone allows it.

## Streaks

Every time the morning screen opens for a real alarm, Sunup keeps a record of that morning: when it rang, how it ended, how many cards. The test alarm, previews, test bench "Preview all games" and the wake-up check's re-rings don't make one.

| The day | Streak |
|---|---|
| An alarm stopped by answering (a **sunrise**) | +1 |
| An alarm rang and wasn't answered: **Emergency stop**, or left ringing | back to 0 |
| No alarm rang (a day off, e.g. a weekend) | unchanged, never breaks it |
| Today, before its sunrise | unchanged until the alarm is answered |

One sunrise is enough for a day, even if another alarm that day was missed. If the ringing screen never opened (e.g. full-screen alarms not allowed and the user never tapped the notification), that morning isn't recorded, so it counts as no alarm. **"You're up!"** shows "07:03 · day 13" and a Streak tile with "+1" floating up. No streak freezes yet.

## Progress

The third tab (mockup 11, laid out as mockup I1). A **Week / Month** toggle sets what the two tiles count:

- **Streak:** the same as Home, on its own yellow card with Pip: "12 days", then "in a row · your best yet" or "in a row · best: 20 days"; "No streak yet" at 0.
- **Cards learned** ("+18 cards learned, this week"): new cards answered right for the first time in that week or month.
- **Remembered** ("86% remembered, of cards seen before"): of the cards that came back, the share answered right the first time; "–" until one has.
- **Week: Cards per morning:** a bar per day (bonus included; "–" for none) and "Avg wake-up 7:02", the average time the alarm was answered this week.
- **Month: November sunrises:** every day as a sun (woke up), beige (missed), blue (day off, no alarm), a ring (today) or pale (still to come); "17 of 20 mornings" = sunrises out of the days an alarm rang. ‹ › go to earlier months (the stat boxes follow).
- **Milestones:** a list. Each row has a medal, the name, what it asks and, until it's earned, a bar with "12 / 30": **First week** (wake up 7 days in a row), **100 cards** (answer 100 cards in your mornings), **A month of sunrises** (wake up 30 days in a row). The streak ones are earned once the best streak ever gets there, so a broken streak never takes a medal back; until then their bar shows today's streak. Earned rows show a yellow medal with a tick and "· earned".

Pip's tip from the mockup ("try 5 cards by default") isn't there: card counts are fixed by the wake-up mode.

## Account (optional; sign-in and backup tested on Android)

Sunup works the same without an account. An account is for backup and friends. Nothing about alarms, decks or the morning ever waits on it or on the internet. Mockups: row M (and K3, K4, K6) on the main canvas. Setup of the server side: [SUPABASE.md](SUPABASE.md).

- **Getting one** (Home's account button): "Your Sunup account" says what it gives, then **Continue with email** or **Not now**. Sign-in is by email, no password; Apple and Google come later. **For now the email has a link** (`CONFIRM_BY_LINK` in `SignInViewModel.kt`): after **Send link**, "Check your email" asks to open the email on this phone and tap the link; that opens Sunup again (the address `sunup://login`, handed over by Android's `MainActivity` or iOS's `onOpenURL`), the account signs in, and the screen moves on by itself. An expired or already used link says so and offers to send again. **Later, with Sunup's own email sender, the email has a 6-digit code** instead: the code screen confirms by itself on the 6th digit, and a wrong code keeps the keyboard open. Either way: **Send again** works after 60 seconds; **Change email** goes back, and so does the phone's own Back (check your email → email → first page); going back and sending for the same email within that minute returns to the same screen without sending another; if Android closes the app while the email is read, sign-in comes back on the same screen with the same email.
- **Profile** (right after the first sign-in, or **Edit** on You): a name (up to 40 characters, starts as the letters before the @ of the email), a **username** and an avatar colour (Sun, Sky, Indigo, Leaf, Peach). The username is required and unique: 3 to 20 characters, lowercase letters, digits, "." and "_", starting and ending with a letter or digit, no "..". It is checked while typing (after a 0.4 s pause); **Done** only works once it's known to be free. If someone takes it in between, saving says so. The first profile has **Not now**: it goes back to Home, and the account button opens the profile again.
- **You** (the account button, once signed in): avatar, name and @username, the streak and the number of sunrises, **Who can find me and send cards**, the email signed in with, **Sign out** and **Delete my account**. The **Backup** card is described below.
- **Who can reach me:** who can find you by username (Anyone, Friends of friends, No one; starts on Friends of friends), **Ask me the night before** for friends' cards (on) and **Share my sunrises with friends** (on; friends see when you woke up, never whether you're on the app). Each choice is saved as soon as it's made; if saving fails it flips back with a message. Friends follow them (see Friends below); cards from friends come later.
- **Sign out** signs out this phone, even without internet (the row says "Signing out…" meanwhile). Everything on the phone stays.
- **Delete my account** asks first in a panel. It deletes the account and everything stored with it on the server; everything on the phone stays and alarms keep ringing. If anything goes wrong (no internet, the server not answering) the panel stays open and says why (or, if the panel was closed meanwhile, You says why); the app only says the account is deleted when the server confirmed it.
- **Signed in but no profile yet** (the app was closed between the code and the profile, or **Not now** was tapped): the account button opens the profile screen, from the moment the app starts and without internet too. If a profile turns out to exist once the server answers, the screen becomes **Edit profile** with it filled in.
- **Backup** (signed in, with a profile): the phone's decks, cards, card progress, answers, mornings, alarms and the two "You're up!" switches are copied to the account. There is no switch: signing in turns it on. A backup is asked for **when the app is opened and when it is left**, and sends only what changed since the last backup that fully succeeded (rows changed from a minute before that moment, 500 at a time; a deck, card or alarm deleted on the phone is removed from the account, and a removed card takes its progress with it; the countries of map decks are not sent, they come with the app). With nothing changed, nothing is sent. **Limits for now:** the phone pauses an app that was left, so on leaving only a small backup gets through (on an iPhone, usually none) and the rest goes up at the next open; and a morning answered from the alarm screen is backed up the next time the app is opened. A background job that removes both limits is on the roadmap. It never starts while an alarm rings or the morning is on screen, an alarm that starts ringing stops a run, and nothing about alarms waits for it. If a run stops anywhere, nothing is marked as backed up and the next run sends the same rows again; if the phone's clock was moved back, everything is sent again; signing out forgets the mark, so the next sign-in sends everything. **One phone per person:** the account holds one phone's data, never a mix. The phone remembers which account it backs up to (kept across sign-out); a run for any other account first asks the server whether that account already has a backup. None: the account becomes this phone's and the run goes on. One (from another phone): nothing is sent, You says "Backup is paused · Choose between your backup and this phone's." with **Choose**, and the choice below decides. Someone already signed in with a backup made from this phone when this rule came in is treated as decided. What the phone sends replaces what the account holds (a restored phone starts from the backup and sends only what changes after). **Known limit:** an old phone that is still signed in, after the person chose another phone, still backs up into the account; sign out on the old phone. **You** shows it: "Backup is on · Last backup: 2 minutes ago" with **Back up now**; "Backing up… · 3 changes to send"; "Waiting for internet" (or "Backup didn't finish") with "Tries again the next time you open Sunup" and **Try again**. No backup runs before the first run is finished (on a new phone, sign-in comes before restore). Android's own app backup and phone-to-phone transfer are off for Sunup, so a reinstall really starts fresh and restore comes from the account.
- **Restore** (a new phone, or after reinstalling: the welcome screen's **I already have an account**): sign in, then **Found your backup** (mockup L2) with what it holds (decks with their cards, alarms, the streak, sunrises), **Restore** or **Start fresh instead**; "No backup yet" for an account with nothing backed up, with **Start fresh** or **Try another email** (signs out, back to sign-in). Restore downloads everything once (1,000 rows a request, page by page) and writes it into the phone all or nothing: decks, cards, card progress, answers, mornings; map decks are rebuilt from the map file (their countries aren't in the backup) and get their settings and progress back; the "You're up!" switches come back too. Then the first run's **permission checklist**, and only then the **alarms are set again**, through the alarm engine like any alarm: one that can't be set (a permission refused, or no notifications on Android) is kept switched off. **Welcome back!** (mockup L3) lists them, then Home. The new phone's first backup sends only what changes from then. **Start fresh** with a backup asks first ("This deletes the backup from your old phone"), deletes it, then the first run's questions start. Without internet: "No internet. Connect, then try again.", with **Try again**; nothing is written until everything has arrived, and **Start fresh** there signs out first (whether a backup exists isn't known, so this phone mustn't back up into it). The phone's Back: before restoring it signs out and returns to the welcome screen; while restoring, on the checklist and while the alarms are set it does nothing; on Welcome back! it goes on to Home.
- **Signing in later** (a phone already set up, signed in from Home's account button, Friends or an invite), when the account's backup came from another phone: once the first backup check finds it, **Which one do you want to keep?** opens (in the look of Found your backup), with **Your backup** and **This phone** side by side (decks, cards, alarms, streak). **Use my backup** downloads everything first, then replaces this phone's decks, cards, card progress, answers and mornings with the backup's in one transaction (all or nothing; the only place rows are deleted outright), rebuilds map decks, sets the backup's alarms through the alarm engine, and only then removes this phone's other alarms (never the test alarm), so there is never a moment with no alarm set; if one of the backup's alarms can't be set on this phone, or the backup has none switched on, this phone's alarms are kept (listed on Welcome back!, and the first backup then sends everything so they're in it); no permission checklist (the phone is set up); **Welcome back!** lists the alarms. Only after the alarms are swapped does the account become this phone's backup: if the app stops half-way, the question comes back. **Keep this phone's** asks first ("This deletes the backup from your old phone"), clears the backup in the account (the seven backup tables only; the profile, username, friends, wake-up notes and duels stay), and this phone sends everything it has. **Sign out instead** signs out and changes nothing. No question when the account has no backup, when signing back in as the same person, or during the first run (restore asks there). Without internet: "No internet. Connect, then try again." with **Try again**; nothing changes. Back before choosing leaves it for later: the backup stays paused, and Home's account button and You's **Choose** open the question again.
- **Without internet:** every account screen shows a calm message and stays where it is. A phone that starts offline still knows who is signed in, from a copy of the profile kept with the sign-in.
- **Problems are said plainly:** a wrong or expired code ("That code isn't right, or it has expired…"; the server can't tell the two apart), too many tries, an email that doesn't look right.

## Friends (not tested yet: the list, adding, wake-up notes, the morning duel)

The fourth tab. Mockups 12, M5, M8, M9, without what comes later (duels, Cheer, Send a sun, squads). Nothing about alarms or the morning waits on it, and the tab only reads when it is opened: no live updates, no push.

- **Signed out** (mockup M8): an example list (Mia up at 06:52, Jonas not up yet, Sara up at 07:10, marked "Example"), "Wake up together", **Make an account** and **I already have one · Sign in** (both open sign-in). Signed in without a profile: **Set up my profile**.
- **No friends yet** (M9): the three steps and **Share invite link** / **Find by username**, which both open Add a friend.
- **The list** (12): requests on top ("Mia (@mia.k) wants to be friends" with **Accept** / **Decline**; one you sent says "Waiting for Jonas" with **Cancel**), then **This morning**: every friend with "Up at 06:41 · 34-day streak", "Not up yet", or only the name when they don't share their sunrises. Up first (earliest first), then not up yet, then those who don't share, each by name. A green dot on the avatar means up, grey not yet. A crown marks the up friend with the longest streak (2 days or more; nobody on a tie). **Refresh** reads again; so does coming back to the tab after more than a minute, after a failed read, or after sending a request from Add a friend or an invite. Tapping a friend: **Remove friend**, or **Block** after "Block Jonas? They won't be able to find you or add you, and won't be told."
- **The tab's dot**: a small red dot on the Friends icon while someone's request waits for an answer. Looked up when the app comes to the front (signed in only).
- **Add a friend** (M5): your invite code (`SUN-` and 6 characters, made by the server, without 0/O and 1/I) and **Share invite link**, which opens the phone's share sheet with "Wake up with me on Sunup! Code SUN-4K7Q9M · sunup://invite/SUN-4K7Q9M". Below, **find by username**: from 3 characters, 0.4 s after typing stops, a leading "@" is ignored, 20 results at most, each with "@mia.k · 2 friends in common" and **Add** (then **Requested**, or **Friends** if they had asked you too). Typing a code with its dash ("SUN-4K7Q9M") opens that invite instead. "They have to accept before you're friends."
- **Who shows up in a search** follows each person's "Who can find me": Anyone; Friends of friends (only with at least one friend in common); No one (never; only their invite works). A friend is always found. Blocked people never show up, either way.
- **An invite** (the link opens Sunup: Android's manifest, iOS's `sunup` scheme; or a code typed in the search): "Add Alex (@alex.sunrise) as a friend?" **Add** / **Not now**. Signed out: "Make an account to add a friend"; after signing in (and the profile, the first time) you're back on the invite. Your own code: "That's your own code". An unknown code: "No one has that code. Check it and try again." Already friends: "You're already friends". To keep codes from being guessed, one account can look up 30 codes an hour; after that every code answers "No one has that code".
- **Requests**: a request becomes a friendship when the other person accepts, or at once when both asked each other. Declining or cancelling is silent. Two people acting at the same moment are handled one after the other on the server, so a cancelled request can't turn into a friendship.
- **Blocking** ends the friendship and any request, and the blocked person is never told: their requests still look like they're waiting, but nobody ever sees them, they can't find you, and your invite code answers "No one has that code". There is no unblock yet.
- **Wake-up notes**: when a morning ends with you up (the last silencing card answered), one note goes to the account: the day, the time you were up and your streak. Never while it rings, and only once the phone has been unlocked since it started (Android); otherwise, or without internet, it goes the next time the app comes to the front, with today's streak. The earliest morning of the day is the one shared: a later alarm the same day (a nap) doesn't change "Up at 06:30". With **Share my sunrises with friends** off, nothing is sent, and friends see only your name even if a note was sent before. Friends see only today's note (the server allows a day either side for time zones), never earlier mornings.
- **Without internet**: "No internet. Try again when you're online." with **Try again**; nothing spins forever.

### The morning duel (mockups 17, 18, 19)

- **Challenge** (a friend's menu, or **Challenge a friend** on the tab): pick one of your decks or a map pack; the phone picks 3 cards from it the way morning cards are picked (**Other cards** picks again) and shows them. "Plays in your 07:00 wake-up" (your first alarm tomorrow), or "You have no alarm tomorrow" and no sending. **Challenge Andrei** sends it for tomorrow (a deck name is cut to 60 characters): "Arrives in Andrei's wake-up tomorrow · they accept it tonight" ("Andrei accepts challenges automatically" when they do). Your phone keeps the 3 cards at once: your morning plays them whether Andrei accepts or not. "Already dueling tomorrow" when your morning is taken.
- **One duel per person per morning, both ways.** Sending a challenge takes your morning (even if the friend says no: you still play it); accepting one takes theirs. A challenge you sent can be cancelled on the Friends tab until it's accepted.
- **Accepting** (the friend sees the challenge on the Friends tab, with its dot, and on Home, the next time they open Sunup: there's no push): "Andrei challenges you tomorrow · 3 cards · Spanish", the 3 questions (never the answers) with "answer at 07:00", **Always accept from Andrei**, **Accept for tomorrow** / **Not tomorrow**, **Block Andrei**, **Report**. Accepting brings the 3 cards onto the phone at once ("Added to your 07:00 wake-up"), so the morning needs no internet. **Not tomorrow** is silent ("No problem", with **Undo**): Andrei keeps seeing it as waiting until the day is over. An accepted duel can't be declined any more. With "Ask me the night before" off, or Always accept on, a challenge is accepted by itself (if that morning is free), and its cards come onto the phone the next time Sunup is opened (only if an alarm rings that day). A duel counts only once the friend's phone has the cards: if Sunup isn't opened before the morning, nothing counts ("Andrei didn't accept"). Only alarms still to come count: an alarm that already rang today doesn't make "today" acceptable. No alarm that day: "You have no alarm tomorrow", and Accept is off. Report sends the duel's cards to the app's owner (the `reports` table).
- **The morning:** on the duel's date, the first real alarm (not a preview, the test alarm or the wake-up check's re-ring) uses the duel's 3 cards as the cards that stop it, whatever the wake-up mode ("Good morning! Morning duel vs Andrei: 3 cards and the day is yours."). Showing the first card uses the duel up: a later alarm that day gets the usual cards. The bonus round and the wake-up check stay as they are. Anything wrong (the cards not on the phone, the database locked after a restart, a card the phone can't show, a map it can't draw) means the usual cards, and the duel counts as not played.
- **Score:** cards right on the first try, then the time from the first card shown to the last answer; the same both ways is a draw. The wake-up time is shown, never counted. Emergency stop during the duel counts as played, with the cards answered so far. The friend's duel cards aren't theirs: they don't change the friend's card progress, but count as cards answered and for the streak. The challenger's are from their own deck and count like any morning.
- **The result** (mockup 19), seen when the app opens (Home's card, or **Last duel** on the Friends tab): "Thursday · Spanish · same 3 cards", You vs Andrei ("3/3", "41 s · up at 07:00"), "You won" / "Andrei won" / "A draw" / "Waiting for Andrei" / "You won · Andrei didn't play" / "Andrei didn't accept", "You lead 4–3 this month" (wins this calendar month), each card with its answer (once you've played, or the duel is over) and ✓ / ✗ for each of you, **Rematch tomorrow** (a new challenge with the same deck, new cards) and **Send GG** ("Andrei sent GG" on theirs). Your play goes up after the alarm stops (once the phone was unlocked), or the next time Sunup opens; the other's play shows once you've played, or two days on. If Sunup is closed in the middle of a duel, that play is lost.


## Setting alarms

The **alarm list** (from Home's alarm card): each alarm's time, days, deck and mode, with a switch, and a banner saying when the next one rings ("Rings in 8 h 19 min"). Tap an alarm to edit it, or **+** to add one. Back returns to Home.

**The editor:** time (the arrows step hours by 1 and minutes by 5; tapping the time opens a panel from the bottom with an hour wheel and a minute wheel for any minute, then **Done** or **Cancel**, mockup G1; onboarding's time screen works the same), a **Repeat** switch (mockup J4): on, the day buttons show (a new alarm starts on Mon–Fri); off, the alarm rings once, the next time it's that hour, then switches itself off. Unticking the last day turns Repeat off; turning it back on brings back the days picked before, or Mon–Fri, wake-up mode, and the deck the cards come from (**Any deck** = the first deck). It shows when the alarm will ring. **Save alarm** always switches the alarm on. Existing alarms can be deleted: **Delete alarm** at the bottom asks first in a panel from the bottom ("The 07:00 alarm won't ring again"), with a red **Delete alarm** and **Keep it**, the same panel as deleting a deck.

**Two copies, engine first:** the alarm engine keeps its own small copy of each alarm (time, days, on/off) that works before the phone is unlocked; the app's database keeps the rest. Saving tells the engine first, so a failed database write never costs an alarm ("The alarm will ring, but its settings didn't save"). Opening the list brings the two in line: a one-off alarm that rang shows as off, and an alarm only the engine knows about is added to the list.

If Android doesn't allow exact alarms, saving fails with a message pointing to "Alarms & reminders" in the phone's settings.

**No notifications, no alarm (Android, for now):** the ringing screen is opened by a notification, and an alarm that only rang, with no screen until the app was opened, was a bad experience. So while notifications are off for Sunup, saving an alarm that is on, or switching one on, fails with "Sunup needs notifications to wake you", on Home, in the list, in the editor and at the end of the first run; switching one off always works. An alarm that was already set doesn't ring while they're off: the ring log says "notifications off: not rung", a repeating alarm is set for its next day as usual and rings again once they're back on, and a one-off one is used up. Home's yellow card says all this as soon as they're off. The iPhone is unaffected.

## The morning, step by step

1. **The alarm rings.** Starts soft and gets louder over about 50 seconds, on the alarm volume (rings in silent mode). Vibrates. Shows the ringing screen over the lock screen (mockup 6): the day and time, Pip rising from behind a hill with rings pulsing around it and stars twinkling, "Good morning! 1 quick card and the day is yours." (3 for Heavy sleeper), and **I'm up, let's go**, which opens the first card. No snooze. Previews and the test alarm show it too (previews say "no sound, nothing saved"); the wake-up check's re-ring skips it.
2. **Silencing card(s).** Answer right to stop the alarm. A wrong answer keeps it ringing; try again. On a duel morning these are the duel's 3 cards (see Friends, "The morning duel").
3. **Wake-up check** starts (Normal and Heavy sleeper only), shown as a chip on the next screens. See below.
4. **Bonus round** (Normal only), right after the card: the bonus round screen (improvement A3, dawn): Pip floating, "Quiet now. Two more while you stretch?", one row per card (its game, NEW CARD or PRACTICE, a hint), "No sound. No ads. Skip anytime.", **Let's go** or **Not today**.
5. **"You're up!"** (improvement A4 with mockup 8's tiles): confetti, Pip jumping in a bright sky with drifting clouds, "You're up!" with "07:03 · day 13", "3 cards before your feet hit the floor.", tiles **Correct** (right the first time / answered), **Cards** (+answered) and **Streak** (with "+1" floating up; not in previews), then "This morning" and **Start my day**, which closes it. After Emergency stop: no tiles, no confetti, "Stopped without a card. That's okay, see you tomorrow." With the Home switches on, two tiles sit under the title: **weather** ("☀️ 14°", "Sunny · rain after 18:00", "dry all day", or "take an umbrella" when it's wet now; with "Weather data from MET Norway" under it) and **next event** ("📅 09:30", "Biology lecture": the next timed event later today; all-day events are skipped). They're fetched only once the alarm has stopped (Rule #1), and each tile just doesn't show if it's off, offline (15 s at most), the location is unknown, or nothing is left today. Weather: MET Norway's forecast for the phone's approximate location, rounded to about 1 km; the calendar is read on the phone only. Not built: Share.

There is **no snooze**. The only other way to stop the alarm is **Emergency stop** (small button under the first card): stops it at once, goes to "You're up!", no wake-up check. Whether to add a real snooze is an open question.

## Wake-up modes

| Mode | To stop the alarm | Wake-up check | Bonus round |
|---|---|---|---|
| Gentle | 1 card | no | no |
| Normal (default) | 1 card | yes | 2 cards, optional |
| Heavy sleeper | 3 cards | yes | no |

## The 60-second wake-up check

After the alarm stops, a soft re-ring (45% volume at most) is always scheduled 1 minute ahead. A chip on the screens after the card shows "Wake-up check · 0:42". (The A2 "Stay with me for a minute" screen was tried and dropped: it was one screen too many.) Only touches and typing count as moving; phone movement (the motion sensor) doesn't yet.

| What the user does | What happens |
|---|---|
| Touches or types in Sunup | Re-ring moves back to 1 minute from now |
| Leaves Sunup on screen, no touch for 1 minute | Soft ring and **"Still with me?"** |
| Locks the phone / screen turns off | Soft ring after 1 minute |
| Swipes Sunup away and puts the phone down | Soft ring once the screen is off |
| Swipes Sunup away and uses other apps | No ring; checks again every minute |
| Taps **I'm up** on "Still with me?" | Stops the soft ring and restarts the 1-minute check |

**It ends** when the user taps **Start my day**, or after using other apps (screen on, unlocked) for about 5 minutes.
**It never starts** in Gentle mode, after Emergency stop, or in Preview all games.

**No cap, on purpose:** someone who keeps tapping "I'm up" and falling asleep again gets a soft ring every minute until they tap Start my day (or use other apps for about 5 minutes).

## The games

Every card has **one game**, picked by the user when making it. Any card can stop the alarm.

| Game | How it plays | What the card holds |
|---|---|---|
| Pick from 4 | A question and 4 answers; tap the right one | Question, right answer, up to 3 wrong answers (missing ones are borrowed from other cards' answers) |
| True or false | The user's statement; tap True or False, then the "why" shows | Statement, true or false, optional "why" |
| Type it | Type the answer. Forgives capitals, punctuation, a leading article (el, la, le, der, the…), missing accents and small typos (with a note). Accent keys are the special letters used in that deck's cards. **Show answer** after one wrong try | Question, answer, other answers that also count The keyboard goes away on Enter, on **Check**, on a tap anywhere else on the screen, and once the answer is accepted; tapping the field brings it back. |
| Fill the gap | A sentence with one word missing; pick it from 4 | Sentence with the word in [brackets], optional translation, up to 3 wrong answers (missing ones borrowed) |
| Match pairs | Up to 4 words and their shuffled meanings; tap a word, then its meaning | 2 to 4 pairs |
| Name the country | Geography decks only. One country is shown in indigo and the map starts zoomed in on it; pick its name from 4. The wrong options are its **neighbours** (3 of the 4 closest in the deck; for islands, the nearest coasts). If the region has too few, countries of a similar size fill in. A wrong pick shows that country on the map in orange with its name; the right one turns green | Built in |
| Find on the map | Geography decks only. "Find: Portugal" above a map of the region; pinch to zoom, drag to move, tap the country. Wrong tap turns that country orange with its name ("That's Spain"); right turns it green. Tiny countries (Luxembourg and smaller) get a circle you can tap. After 3 wrong countries the right one glows | Built in |
| Quick math | "7 × 8", 4 options. Needs no deck | Generated (fallback only) |
| Build the sentence, Listen & pick, Say it | Not built yet (Plus) | |

Feedback in every game: wrong shakes and turns orange ("Not quite. Have another go."), right bounces and turns green, then a panel slides up with **Continue**. Never shaming.

## Which cards appear when

**Every morning:** random cards from the alarm's deck (**Any deck** = the first deck), never the same card twice in one morning: 1 to stop the alarm and 2 in the bonus round (Normal), 3 to stop it (Heavy sleeper), 1 and no bonus (Gentle).

**A hidden nudge:** cards that are due again come up 3 times as often as the rest. A card you got wrong is due the next day, so it tends to come back soon. Spaced repetition runs underneath only for this; the user never sees levels or due dates.

**As written:** cards are always asked the way the user wrote them. To be asked the other way round (meaning → word), make a second card.

**Skipped cards:** a card that can't be played yet is skipped, e.g. a Pick from 4 with no wrong answers of its own in a deck with too few other answers to borrow.

**Quick math instead** when: no deck, no playable card, or the database can't be read (e.g. right after a reboot, before the first unlock). If a deck has fewer playable cards than needed to stop the alarm, Quick math fills in the rest.

**Geography decks** (a region: Europe, Africa, Asia, North and Central America, South America, Oceania, or the World) play on the map, with the same counts. Countries are picked **at random** from the whole region, never twice in one morning. A country that is new, or was just forgotten, is **Name the country** (pick from 4); once it is known it becomes **Find on the map** (no options). Tapping the same wrong country twice counts as one mistake. If the map can't be read, map cards that would stop the alarm become Quick math and bonus map cards are skipped.

## How answers are graded

| Result | Grade |
|---|---|
| Right first try (Match pairs: no wrong pair) | GOOD |
| Type it: close (accent, typo) | HARD |
| Needed another try, or Show answer | AGAIN |
| Find on the map: one wrong country first | HARD |
| Find on the map: two or more wrong | AGAIN |

The grade feeds the hidden spaced repetition (1 → 3 → 8 → 21 → 45 → 90 days; AGAIN = tomorrow), which only decides which cards are a bit more likely to come up. For geography it also decides Name the country vs Find on the map.

## Decks and cards

Users don't write notes for Sunup to turn into games any more; they make **cards**, each with its own game.
- **In the app:** the **Decks** tab (bottom bar) lists your decks with their card count and how many alarms use them. **New deck** asks a name and a type (Language, Study, Trivia; no language). Tap a deck to see all its cards (filter by game), **Add a card**, tap a card to edit or delete it, or **⋯** in the corner, which slides up a panel with **Rename deck** and **Delete deck** (mockup H1); renaming and the delete question happen in that panel. Deleting a deck takes its cards too; alarms that used it fall back to the first deck.
- A card that can't be played yet is marked in the deck ("add wrong answers, or more cards to borrow them from").
- **Browse packs** lists the map regions: **+** loads one as a deck, **✓** removes it (asks first). A map deck's badge is a globe (🌍), and so is the badge of every country inside it: its game isn't fixed, each morning picks Name the country or Find on the map.
- **Import** (Decks tab, next to New deck) makes a whole deck with the user's own AI: **Copy prompt** (it explains the five games and shows a full example), paste it into ChatGPT, Claude or any AI with a topic or notes, then **Paste** the answer (or **Upload .json** on Android) and **Check**. The preview shows the card count per game, the first cards, an editable deck name and any skipped cards with why; **Create deck** saves it and opens it. Free, unlimited, nothing leaves the phone.
- **The importer is forgiving:** it ignores chat text and ``` fences around the JSON, fixes curly quotes, accepts other field names (front/back, distractors, explanation…) and game names (multiple choice, fill in the blank…), guesses the game from the fields when it's missing, accepts pairs as lists or as {"France": "Paris"}, and turns "The ___ is…" plus an answer into a [bracketed] gap. Cards it still can't make are skipped and listed. At most 500 cards, files up to 2 MB.
- **Making a card:** pick the game, then fill in its form (see the table above). **Save & add another** keeps the same game with an empty form; **Done** goes back to the deck. A form that can't be saved says why (e.g. "Put the missing word in [brackets]").
- Wrong answers are the card's own first, then borrowed from other cards in the same deck.
- Cards made before cards had games (the old word and question notes) became **Pick from 4** cards.
- **Geography decks** are built in: one card per country (name, its two-letter code, and its closest neighbours in the region as wrong answers). Loading a deck again updates the cards and keeps what was learned. The map comes with the app (Natural Earth, public domain), so it works offline.
- **Free limit: 5 decks** (made or imported). Built-in decks (sample, maps) don't count. My decks shows "3 of 5 free decks · maps don't count"; at 5, **New deck** and **Import** show "You have 5 decks, the most on the free plan. Delete one to make room." instead of opening. Plus (unlimited) isn't built yet, so the app doesn't mention it.

## Reliability rules

- A missed alarm is the one unforgivable bug.
- Exception, for now (Android): with notifications off no alarm is set or rung, and Home says so (see Setting alarms). If the phone can't tell whether they're allowed, the alarm rings.
- The sound starts first; nothing on the ring path waits for the database, the network or the UI.
- Alarms and the ring log live in storage readable before the first unlock after a reboot.
- Alarms are re-registered after reboot, time or time zone change, and app update. A one-off alarm missed while the phone was off is turned off, not moved to tomorrow.
- A ringing alarm stops on its own after 15 minutes (logged as TIMED_OUT).
- No ads, upsells or paywalls anywhere in the morning.

## iOS (builds and rings since 2026-11-21; most of it still to be tested on an iPhone)

- Alarms go through Apple's **AlarmKit** (iOS 26+). Weekly alarms are repeated by AlarmKit itself, so they keep ringing even if Sunup isn't opened; one-off alarms ring once. Every app start registers all alarms again (a one-off whose time has passed turns off).
- Apple shows its own alarm screen with **Stop** (can't be hidden) and **Wake up with Pip**, which opens Sunup on the morning flow for that alarm (ringing screen, card, bonus round, "You're up!").
- **Both of Apple's buttons silence Apple's sound.** Stop can't be removed, and "Wake up with Pip" also ends Apple's ringing as it opens Sunup. Two things make the card the only real way out:
  - **Sunup's own sound:** once "Wake up with Pip" opens the morning, Sunup rings itself (a chime, heard in silent mode, soft to loud) until the alarm is stopped in Sunup: the card answered, or the emergency stop. While it rings, Sunup keeps the phone's volume up: full on the phone's speaker, half on headphones or another speaker. A phone left at volume zero still rings, volume down is undone within half a second, and the volume goes back to where it was when the sound stops or Sunup leaves the screen. Leaving Sunup pauses it (no background audio); coming back with the card unanswered rings again.
  - **Stop follow-ups:** a dismissed alarm comes back, every time, until it's stopped in Sunup (the card, or the emergency stop): **30 seconds after Stop** (or slide to stop), then every 30 seconds; **3 minutes after "Wake up with Pip"**, which leaves time to unlock and answer. Each dismissal on Apple's screen runs Sunup's code, which sets five follow-ups counted from that moment, so they don't run out. As a safety net, five follow-ups are also set ahead with every ring (3 to 15 minutes later): if Sunup's code doesn't get to run (not yet confirmed for "Wake up with Pip" on a locked phone), those still ring. Stopping in Sunup cancels them all and sets the ones for the next ring; turning the alarm off cancels them too. Follow-ups that are already waiting are kept if the app is opened and closed without answering. A one-off alarm gets none after it's answered. The test alarm and the wake-up check have no follow-ups.
- AlarmKit may ignore "soft": follow-ups and the wake-up check can ring at the normal alarm volume. The wake-up check can't tell if the phone is in use, so it always rings.
- Onboarding's checklist has one row on iOS: **Alarms** (Apple's prompt).
- Import's file button opens Apple's Files picker (JSON or text files, up to 2 MB, as on Android).
- Weather and next event work as on Android, switched on from Home. Weather asks for location "while using the app", approximate by default; the next event asks for full calendar access (Apple has no read-only option). Apple asks only once: after "Don't Allow", Home says to turn it on in Settings.

## Testing without waiting for an alarm

Test bench (the **Test bench** link at the bottom of the alarm list): **Load sample Spanish deck** (12 cards, every game), or pick a **Map** region and **Load geography deck**. Choose the **Deck for test alarms** (loading a deck selects it) and a **Mode**, then **Ring in 1 minute**, or **Preview all games** (one card of each game in the first deck, plus Name the country and Find on the map when a geography deck exists; no alarm, saves nothing).

The map file (outlines, plus each country's nearby countries) is built from Natural Earth's countries file with `python tools/geo/build_countries.py <ne_50m_admin_0_countries.geojson>`; it writes `core/geo/src/commonMain/composeResources/files/geo/countries.json`. `--update-nearby` recomputes just the nearby countries in that file, without the download. The **ring log** shows scheduled vs. actual ring times, skips and cancels.
