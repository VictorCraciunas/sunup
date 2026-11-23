-- Sunup backup (M7, plan "Accounts 2"): a twin of each table on the phone, per person.
--
-- Run once in Supabase: SQL Editor → paste → Run (see docs/SUPABASE.md).
--
-- Every table has the same columns as the phone's (Room) table, in snake_case, plus user_id.
-- Times are kept exactly as the phone keeps them: whole numbers of milliseconds since 1970.
-- Ids are text: most are UUIDs, the built-in map decks have readable ones.
--
-- user_id fills itself in with the signed-in person (default auth.uid()), so the app never
-- sends it, and it is part of every primary key, so two people can hold the same id.
-- Deleting the account (auth.users) deletes all of that person's rows (on delete cascade).
--
-- What the phone sends replaces what is stored, whatever the times say: with one phone per
-- person the phone is always right, and a rule like "the newer one wins" would trust the
-- phone's clock (a clock set wrong would silently freeze rows in the backup). Which copy
-- wins when a second phone restores is decided with restore.

-- All or nothing: if anything below fails, nothing is created.
begin;

create table public.decks (
    user_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
    id text not null,
    name text not null,
    kind text not null,
    target_language text,
    native_language text,
    both_directions boolean not null,
    new_cards_per_day integer not null,
    -- Comma-separated game names.
    allowed_games text not null,
    exam_epoch_day bigint,
    built_in_pack_id text,
    created_at bigint not null,
    updated_at bigint not null,
    -- Rows are never removed on the phone; this marks them gone.
    deleted_at bigint,
    primary key (user_id, id)
);

-- Cards. The cards of built-in map decks are not sent: they come with the app.
create table public.notes (
    user_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
    id text not null,
    deck_id text not null,
    type text not null,
    front text not null,
    back text not null,
    -- JSON array of strings, as text.
    accepted_answers text not null,
    example text,
    example_translation text,
    hint text,
    explanation text,
    -- JSON array of strings, as text.
    wrong_answers text not null,
    game text not null,
    is_true boolean,
    -- JSON array of [left, right] arrays, as text.
    pairs text not null,
    created_at bigint not null,
    updated_at bigint not null,
    deleted_at bigint,
    primary key (user_id, id)
);

-- Card progress (spaced repetition), one row per card and direction.
create table public.review_states (
    user_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
    note_id text not null,
    direction text not null,
    step integer not null,
    level text not null,
    due_epoch_day bigint,
    reviews integer not null,
    lapses integer not null,
    updated_at bigint not null,
    deleted_at bigint,
    primary key (user_id, note_id, direction)
);

-- Every answered card, for the Progress tab.
create table public.review_log (
    user_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
    id text not null,
    note_id text not null,
    direction text not null,
    game text not null,
    grade text not null,
    context text not null,
    reviewed_at bigint not null,
    duration_millis bigint,
    updated_at bigint not null,
    deleted_at bigint,
    primary key (user_id, id)
);

-- One row per morning: the streak.
create table public.wake_sessions (
    user_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
    id text not null,
    alarm_id text not null,
    epoch_day bigint not null,
    rang_at bigint not null,
    outcome text not null,
    up_at bigint,
    silencing_cards integer not null,
    bonus_cards integer not null,
    updated_at bigint not null,
    deleted_at bigint,
    primary key (user_id, id)
);

create table public.alarms (
    user_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
    id text not null,
    minute_of_day integer not null,
    -- Bit 0 = Monday … bit 6 = Sunday. 0 = ring once.
    repeat_days integer not null,
    enabled boolean not null,
    label text not null,
    deck_id text,
    mode text not null,
    pre_alarm boolean not null,
    created_at bigint not null,
    updated_at bigint not null,
    deleted_at bigint,
    primary key (user_id, id)
);

-- The "You're up!" switches. One row per person.
create table public.app_settings (
    user_id uuid primary key default auth.uid() references auth.users (id) on delete cascade,
    show_weather boolean not null,
    show_calendar boolean not null,
    updated_at bigint not null
);

-- The same rules for all seven tables:
--   Row Level Security: a person reads and writes only their own rows.
--   Nothing for visitors without an account (anon); signed-in people get the four operations
--   (this project has "Grant API access to new tables automatically" off).
do $$
declare
    t text;
begin
    foreach t in array array['decks', 'notes', 'review_states', 'review_log', 'wake_sessions', 'alarms', 'app_settings']
    loop
        execute format('alter table public.%I enable row level security', t);

        execute format(
            'create policy %I on public.%I for select to authenticated using ((select auth.uid()) = user_id)',
            t || ': read own', t);
        execute format(
            'create policy %I on public.%I for insert to authenticated with check ((select auth.uid()) = user_id)',
            t || ': insert own', t);
        execute format(
            'create policy %I on public.%I for update to authenticated using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id)',
            t || ': update own', t);
        execute format(
            'create policy %I on public.%I for delete to authenticated using ((select auth.uid()) = user_id)',
            t || ': delete own', t);

        execute format('revoke all on table public.%I from anon', t);
        execute format('grant select, insert, update, delete on table public.%I to authenticated', t);
    end loop;
end;
$$;

commit;
