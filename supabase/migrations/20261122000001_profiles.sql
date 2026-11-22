-- Sunup accounts (M7, plan "Accounts 1"): one profile per signed-in user.
--
-- Run once in Supabase: SQL Editor → paste → Run (see docs/SUPABASE.md).
-- This project has "Grant API access to new tables automatically" off, so the table is
-- opened to the app by the explicit grants below, and Row Level Security decides which rows.

create table public.profiles (
    -- The Supabase Auth user. Deleting the user deletes the profile.
    user_id uuid primary key references auth.users (id) on delete cascade,
    name text not null check (char_length(name) <= 40 and char_length(btrim(name)) >= 1),
    -- 3 to 20 characters: lowercase letters, digits, "." and "_"; starts and ends with a letter
    -- or digit; no "..". The same rule as UsernameRules in :core:domain.
    username text not null check (
        username ~ '^[a-z0-9][a-z0-9._]{1,18}[a-z0-9]$' and username !~ '\.\.'
    ),
    avatar_color text not null default 'SUN' check (
        avatar_color in ('SUN', 'SKY', 'INDIGO', 'LEAF', 'PEACH')
    ),
    -- Who can find this person by username (used by friends, M9).
    findable_by text not null default 'FRIENDS_OF_FRIENDS' check (
        findable_by in ('ANYONE', 'FRIENDS_OF_FRIENDS', 'NO_ONE')
    ),
    -- Friends' cards are shown the night before, to accept or not.
    ask_before_cards boolean not null default true,
    -- Friends see when this person woke up (never whether they're "online").
    share_sunrises boolean not null default true,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

-- Usernames are stored lowercase (the check above), so this makes them unique whatever the case typed.
create unique index profiles_username_key on public.profiles (username);

-- Row Level Security: a person reads and writes only their own profile.
alter table public.profiles enable row level security;

create policy "profiles: read own" on public.profiles
    for select to authenticated
    using ((select auth.uid()) = user_id);

create policy "profiles: insert own" on public.profiles
    for insert to authenticated
    with check ((select auth.uid()) = user_id);

create policy "profiles: update own" on public.profiles
    for update to authenticated
    using ((select auth.uid()) = user_id)
    with check ((select auth.uid()) = user_id);

create policy "profiles: delete own" on public.profiles
    for delete to authenticated
    using ((select auth.uid()) = user_id);

-- Signed-in people only; nothing for visitors without an account (anon).
revoke all on table public.profiles from anon;
grant select, insert, update, delete on table public.profiles to authenticated;

-- The database, not the app, decides both timestamps: created_at once, updated_at on every change.
create function public.set_row_times() returns trigger
    language plpgsql
    set search_path = ''
as $$
begin
    if tg_op = 'INSERT' then
        new.created_at = now();
    else
        new.created_at = old.created_at;
    end if;
    new.updated_at = now();
    return new;
end;
$$;

revoke execute on function public.set_row_times() from public, anon, authenticated;

create trigger profiles_set_row_times
    before insert or update on public.profiles
    for each row execute function public.set_row_times();

-- "Is this username free?" for the profile screen. It has to look past Row Level Security
-- (other people's rows), so it runs as its owner and answers only yes or no.
--
-- The parameter is called "candidate" on purpose: inside a SQL function a column name wins over
-- a parameter of the same name, so a parameter called "name" would silently mean profiles.name.
-- A person's own username counts as free for them (editing the profile without changing it).
create function public.username_available(candidate text) returns boolean
    language sql
    stable
    security definer
    set search_path = ''
as $$
    select not exists (
        select 1
        from public.profiles p
        where p.username = lower(btrim(candidate))
          and p.user_id is distinct from (select auth.uid())
    );
$$;

revoke execute on function public.username_available(text) from public, anon;
grant execute on function public.username_available(text) to authenticated;
