# Signing in later: your backup or this phone's

Short design, agreed 2026-12-11.

## Why

Restore is only offered on the welcome screen ("I already have an account"). Someone who skips that, sets up the phone, and signs in later (from Friends or Home) is never offered their backup. Worse, the first backup after that sign-in adds this phone's decks, alarms and mornings to the old backup, so the account ends up holding both phones mixed together, and a later restore brings back the mix. Rule kept from M7: one phone per person, so the account holds one phone's data, never a mix.

## What the person gets

After signing in on a phone that is already set up, if the account has a backup that isn't this phone's:

```
        Which one do you want to keep?

  ┌ Your backup ───────────┐  ┌ This phone ────────────┐
  │ 3 decks · 412 cards    │  │ 1 deck · 20 cards      │
  │ 2 alarms · 🔥 14 days  │  │ 1 alarm · 🔥 2 days    │
  └────────────────────────┘  └────────────────────────┘
      [ Use my backup ]          [ Keep this phone's ]
                    Sign out instead
```

- **Use my backup**: this phone's decks, cards, card progress, answers, mornings and alarms are replaced by the backup's. Then the restored alarms are set (as on a new phone) and **Welcome back!** lists them, then Home.
- **Keep this phone's**: asks first, "This deletes the backup from your old phone". Then the backup in the account is cleared (all seven backup tables) and this phone sends all of its own. The account itself (profile, @username, friends, wake-up notes, duels) is not touched.
- **Sign out instead**: signs out, changes nothing.

## Rules

1. **Backup waits for the choice.** The phone remembers which account it backs up to (`backupAccount`, kept across sign-out). A backup run for any other account doesn't start until the choice is made. This replaces nothing in the onboarding restore flow; that flow sets `backupAccount` too.
2. **No question when it isn't needed**:
   - the account has no backup: `backupAccount` becomes this account and backup runs as today;
   - signing back in as the same person on the same phone (`backupAccount` already this account);
   - updating the app while signed in with a backup already made from this phone (a backup mark exists): treated as decided.
3. **When it's asked**: right after the sign-in screens finish. If it's left (the app closed, no internet), the account button on Home opens it again (as it does for a missing profile), and You's Backup card says the backup is paused until you choose.
4. **Alarms first (Rule #1).** "Use my backup" downloads everything before changing anything. The phone's data is replaced in one transaction, all or nothing. The backup's alarms are set through the alarm engine before this phone's old alarms are removed, so there is never a moment with no alarm set. Any failure leaves the phone as it was, still ringing, with the reason and **Try again**.
5. **Without internet**: "No internet. Connect, then try again." with **Try again**; nothing changes and the backup stays paused. Sunup works as usual meanwhile.
6. The choice screen reuses the look of **Found your backup** (mockup L2); no new mockup.

## Approaches considered

- **Chosen: a gate in the backup plus a choice screen reachable until decided.** Covers the app being closed mid-way, no internet, and a backup run racing the sign-in.
- **Ask only inside the sign-in screens.** Simpler, but a closed app, no internet or an early backup run would bring the mixing back.
- **Merge both.** Rejected by the person: duplicate sample decks, alarms from two phones, two streak histories.

## Left to the builder

Where the choice screen lives (it belongs with Restore in `:feature:onboarding`, reached from `App.kt`); how the phone's own summary is counted (same fields as `BackupSummary`); whether "replace" is a flag on `RestoreWriter.write` or its own method; the permission checklist is skipped (this phone is already set up), and an alarm the phone can't set stays switched off as in restore today. The phone's duel copies are left alone.
