# Supabase setup

Sunup's accounts and backup run on one Supabase project. The app only ever holds the project's **URL** and **publishable key**; the secret key and the database password never leave Supabase or your password manager.

Everything here is done once, in the Supabase dashboard, unless it says otherwise.

## 1. The two values the app needs

In `local.properties` at the root of the project (Git ignores this file), on **every computer that builds the app** (Windows and the Mac):

```properties
supabase.url=https://YOUR-PROJECT.supabase.co
supabase.publishableKey=sb_publishable_...
```

Where to find them: the URL is on the project's home page; the publishable key is under **Project Settings → API Keys**.

Without these two lines the app still builds and works; the account button on Home just stays hidden.

## 2. Database tables

Each file in `supabase/migrations/` is run once, in order, oldest first:

1. Open **SQL Editor** in the dashboard.
2. Paste the whole file.
3. Click **Run**. It should say "Success. No rows returned".

A file is meant to run once. Running it a second time fails with "relation ... already exists" and changes nothing. If the app later answers that a table can't be found, run `notify pgrst, 'reload schema';` once.

| File | What it creates |
|---|---|
| `20261122000001_profiles.sql` | `profiles` (name, @username, avatar colour, privacy choices), its privacy rules, and the "is this username free?" check |
| `20261122000002_backup.sql` | The backup: `decks`, `notes` (cards), `review_states` (card progress), `review_log` (answers), `wake_sessions` (mornings), `alarms`, `app_settings`. Each is a twin of the phone's table, per person, with the same privacy rules |
| `20261123000001_backup_remove_deleted.sql` | A deleted card's progress goes with it, and removes the decks, cards and alarms an earlier backup kept marked as deleted |
| `20261123000002_friends.sql` | Friends: an invite code for every profile (`SUN-` and 6 characters), `friend_requests`, `friendships`, `blocks`, `sunrises` (one wake-up note per person per day), `invite_lookups` (the limit on trying codes), and the functions the app calls for everything about other people |
| `20261124000001_duels.sql` | The morning duel: `duels` (a challenge with its 3 frozen cards), `duel_plays` (each person's score), `duel_auto_accept` ("Always accept from …"), `reports` (reported duels, for you to read in the Table Editor), and the functions the app calls (`send_duel`, `answer_duel`, `my_duels`…) |

After running it, **Table Editor** shows `profiles` and does not mark it "Unrestricted", and **Authentication → Policies** lists four policies for it.

A quick check in the SQL Editor: `select public.username_available('some.name');` answers `true` while nobody has that username.

After the friends file, **Table Editor** shows five more tables, none marked "Unrestricted", and `profiles` has an `invite_code` column filled for every row. In the SQL Editor, `select invite_code from public.profiles;` lists codes like `SUN-4K7Q9M`. The app reads none of these tables directly except its own `sunrises`: everything about another person goes through the functions (`find_people`, `person_for_invite`, `friends_this_morning`…), which check friendship, blocks and that person's privacy choices. The Security Advisor warns that signed-in users can run these "security definer" functions: that is on purpose, like `username_available`.

After the duels file, **Table Editor** shows four more tables (`duels`, `duel_plays`, `duel_auto_accept`, `reports`), none marked "Unrestricted" and none with the globe: the app reaches them only through the functions. Reported duels appear in `reports`.

After the backup file, **Table Editor** shows seven more tables, none marked "Unrestricted". They fill up by themselves once someone is signed in on a phone: open the app, then look at `decks` or `alarms`. The Table Editor shows everyone's rows (you are the project's owner); the app only ever sees the signed-in person's.

## 3. Sign-in by email

Sunup signs people in by email, no password. There are two ways to confirm the email, and the app has both:

- **Now: the link.** Supabase's built-in email has a link. Tapping it on the phone opens Sunup, signed in. Needs the **Redirect URLs** step below, nothing else.
- **Before real users: the 6-digit code.** Needs your own email sender (section 5) and the email texts further down. Then change `CONFIRM_BY_LINK` to `false` in `feature/account/.../SignInViewModel.kt`; the code page is already built.

**Authentication → URL Configuration** (for the link)
- **Redirect URLs**: add `sunup://login`. Without it the link ends on a page that doesn't exist instead of opening the app.
- **Site URL**: set it to `sunup://login` too.

While the link is used with Supabase's built-in sender:
- Emails only go to the email addresses of this Supabase organization's members (your own, plus anyone invited under **Organization → Team**). Any other address gets "Sunup can't send emails to this address yet".
- About 2 emails an hour for the whole project. Once signed in, stay signed in.
- Open the email **on the phone that has the app**; the link works once.

**Authentication → Sign In / Providers → Email**
- Email provider: **on**
- Allow new users to sign up: **on** (a first-time email gets its account when the code is confirmed)
- Confirm email: **on**
- Email OTP expiration: **600** seconds (10 minutes; the app says so)
- Email OTP length: **6**

**Authentication → Sign In / Providers → Anonymous sign-ins**: **off**. An anonymous visitor would count as signed in and could create a profile.

**For the 6-digit code: first set up your own email sender (section 5).** Since June 2026 a new project on the Free plan can't change the email texts while it uses Supabase's built-in sender ("Set up custom SMTP to edit templates"). The built-in text only has a link, and Sunup needs the code, so sign-in doesn't work until this is done.

**Authentication → Emails → Templates**: put the code in both of these, because a first-time sign-in uses "Confirm signup" and later ones use "Magic Link":

- **Confirm signup** and **Magic Link**
  - Subject: `Your Sunup code`
  - Body:
    ```html
    <h2>Your Sunup code</h2>
    <p>Type this code in the app:</p>
    <p style="font-size: 28px; letter-spacing: 4px;"><strong>{{ .Token }}</strong></p>
    <p>It works for 10 minutes. If you didn't ask for it, you can ignore this email.</p>
    ```

## 4. The "delete my account" function

Deleting an account needs the secret key, so it runs on Supabase, not in the app. The code is in `supabase/functions/delete-account/index.ts`.

1. **Edge Functions → Deploy a new function → Via Editor**.
2. Name it exactly `delete-account`.
3. Replace the example code with the whole of `index.ts`.
4. Turn **Verify JWT with legacy secret** **off**. The function checks who is calling by itself, and that switch can reject valid sign-ins on projects with the newer keys.
5. Click **Deploy**. The function should show as active.

Nothing else to set: Supabase gives the function its URL and secret key by itself (`SUPABASE_SECRET_KEYS` on newer projects, `SUPABASE_SERVICE_ROLE_KEY` on older ones; the function reads either). If its logs ever say `not_configured`, or deleting an account answers "not signed in" for someone who is, look under **Edge Functions → Secrets** to see which of the two exists.

Deploy it again whenever `index.ts` changes.

## 5. Your own email sender (needed for section 3)

Supabase's built-in email sender can't be used for Sunup: its text can't be changed on the Free plan (so it can't carry the code), it sends only to the project's own team members' addresses, and only about 2 emails per hour.

So the project needs its own sender, entered under **Authentication → Emails → SMTP Settings** ("Set up SMTP"). Once it is saved, the templates in section 3 can be edited.

With [Resend](https://resend.com) (free for a few thousand emails a month; needs a domain you own, verified in Resend with the DNS records it shows):

| Field | Value |
|---|---|
| Sender email | an address on your verified domain, e.g. `hello@your-domain` |
| Sender name | `Sunup` |
| Host | `smtp.resend.com` |
| Port | `465` |
| Username | `resend` |
| Password | a Resend API key (it stays in Supabase; never in the app or in Git) |

After saving, raise **Authentication → Rate Limits → emails per hour** from the low default if testing needs more. A new code can still only be asked for once every 60 seconds.

## 6. Plans

The Free plan is fine while building. A free project pauses after about a week with no activity; wake it from the dashboard. Before real users, switch the organization to Pro in **Billing** (no pausing, daily database backups).

## Never

- Never put the **secret key** (`sb_secret_…` / `service_role`) or the database password in the app, in Git, or in a chat.
- Never turn Row Level Security off on a table that holds people's data.
