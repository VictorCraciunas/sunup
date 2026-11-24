-- Sunup friends, part 1 (plan "Friends 1"): invite codes, friend requests, friendships, blocks,
-- and one wake-up note per person per day.
--
-- Run once in Supabase, after the earlier files: SQL Editor → paste → Run (see docs/SUPABASE.md).
--
-- Privacy: nobody reads another person's profile, requests, friendships or wake-up notes
-- directly. Everything about someone else comes from the functions below, which check
-- friendship, blocks and that person's own choices ("Who can find me", "Share my sunrises with
-- friends"), and return only a name, a username and an avatar colour (plus today's note when it
-- is shared). A block is never revealed to the person blocked.

begin;

-- Invite codes ------------------------------------------------------------------------------

-- "SUN-" and 6 characters without the look-alikes 0/O and 1/I: about a billion codes, so they
-- can't be guessed (and person_for_invite allows 30 lookups an hour). Runs as its owner, so it
-- can see every code when it checks that a new one is free.
create function public.gen_invite_code() returns text
    language plpgsql
    volatile
    security definer
    set search_path = ''
as $$
declare
    alphabet constant text := '23456789ABCDEFGHJKLMNPQRSTUVWXYZ';
    candidate text;
    attempts integer := 0;
begin
    loop
        attempts := attempts + 1;
        if attempts > 100 then
            raise exception 'no free invite code' using errcode = '54000';
        end if;
        candidate := 'SUN-' || (
            select string_agg(substr(alphabet, 1 + floor(random() * length(alphabet))::int, 1), '')
            from generate_series(1, 6)
        );
        exit when not exists (select 1 from public.profiles p where p.invite_code = candidate);
    end loop;
    return candidate;
end;
$$;

revoke execute on function public.gen_invite_code() from public, anon, authenticated;

-- Unique first (many NULLs are allowed), so the lookups in the fill below use the index.
alter table public.profiles add column invite_code text;
alter table public.profiles add constraint profiles_invite_code_key unique (invite_code);

-- Existing profiles, one at a time (each update sees the codes given before it).
do $$
declare
    r record;
begin
    for r in select p.user_id from public.profiles p where p.invite_code is null loop
        update public.profiles set invite_code = public.gen_invite_code() where user_id = r.user_id;
    end loop;
end;
$$;

alter table public.profiles alter column invite_code set not null;
alter table public.profiles add constraint profiles_invite_code_format
    check (invite_code ~ '^SUN-[2-9A-HJ-NP-Z]{6}$');

-- The server owns the code: a new profile always gets a fresh one, and nobody can change theirs
-- (the app may write every other column of its own profile). Before-row triggers run before the
-- not-null check, and the trigger function runs as its owner.
create function public.keep_invite_code() returns trigger
    language plpgsql
    security definer
    set search_path = ''
as $$
begin
    if tg_op = 'INSERT' then
        new.invite_code := public.gen_invite_code();
    else
        new.invite_code := old.invite_code;
    end if;
    return new;
end;
$$;

revoke execute on function public.keep_invite_code() from public, anon, authenticated;

create trigger profiles_keep_invite_code
    before insert or update on public.profiles
    for each row execute function public.keep_invite_code();

-- Tables ------------------------------------------------------------------------------------

create table public.friend_requests (
    from_user uuid not null references auth.users (id) on delete cascade,
    to_user uuid not null references auth.users (id) on delete cascade,
    created_at timestamptz not null default now(),
    primary key (from_user, to_user),
    check (from_user <> to_user)
);
create index friend_requests_to_user on public.friend_requests (to_user);

-- One row per pair, the smaller id first, so a pair can't be there twice.
create table public.friendships (
    user_a uuid not null references auth.users (id) on delete cascade,
    user_b uuid not null references auth.users (id) on delete cascade,
    created_at timestamptz not null default now(),
    primary key (user_a, user_b),
    check (user_a < user_b)
);
create index friendships_user_b on public.friendships (user_b);

create table public.blocks (
    blocker uuid not null references auth.users (id) on delete cascade,
    blocked uuid not null references auth.users (id) on delete cascade,
    created_at timestamptz not null default now(),
    primary key (blocker, blocked),
    check (blocker <> blocked)
);
create index blocks_blocked on public.blocks (blocked);

-- When a morning ended with the person up: the day (their calendar date), the moment, and their
-- streak then. Written by their own phone; friends read today's through friends_this_morning.
create table public.sunrises (
    user_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
    day date not null,
    up_at timestamptz not null,
    streak integer not null check (streak >= 0),
    primary key (user_id, day)
);

-- Invite code lookups, for the limit in person_for_invite. Only that function reads or writes it.
create table public.invite_lookups (
    user_id uuid not null references auth.users (id) on delete cascade,
    at timestamptz not null default now()
);
create index invite_lookups_user_at on public.invite_lookups (user_id, at);

-- Row Level Security on everything. The app has no grant at all on requests, friendships,
-- blocks or lookups (only the functions below touch them), and reads and writes only its own
-- wake-up notes.
alter table public.friend_requests enable row level security;
alter table public.friendships enable row level security;
alter table public.blocks enable row level security;
alter table public.sunrises enable row level security;
alter table public.invite_lookups enable row level security;

create policy "sunrises: read own" on public.sunrises
    for select to authenticated
    using ((select auth.uid()) = user_id);
create policy "sunrises: insert own" on public.sunrises
    for insert to authenticated
    with check ((select auth.uid()) = user_id);
create policy "sunrises: update own" on public.sunrises
    for update to authenticated
    using ((select auth.uid()) = user_id)
    with check ((select auth.uid()) = user_id);

revoke all on table public.friend_requests, public.friendships, public.blocks, public.invite_lookups
    from anon, authenticated;
revoke all on table public.sunrises from anon;
grant select, insert, update on table public.sunrises to authenticated;

-- Helpers (only the functions below use them) ------------------------------------------------

create function public.are_friends(a uuid, b uuid) returns boolean
    language sql stable security definer set search_path = ''
as $$
    select exists (
        select 1 from public.friendships f
        where f.user_a = least(a, b) and f.user_b = greatest(a, b)
    );
$$;

-- Either one blocked the other.
create function public.is_blocked(a uuid, b uuid) returns boolean
    language sql stable security definer set search_path = ''
as $$
    select exists (
        select 1 from public.blocks k
        where (k.blocker = a and k.blocked = b) or (k.blocker = b and k.blocked = a)
    );
$$;

create function public.mutual_friends(a uuid, b uuid) returns integer
    language sql stable security definer set search_path = ''
as $$
    select count(*)::integer
    from (
        select case when f.user_a = a then f.user_b else f.user_a end as friend
        from public.friendships f where a in (f.user_a, f.user_b)
    ) mine
    join (
        select case when f.user_a = b then f.user_b else f.user_a end as friend
        from public.friendships f where b in (f.user_a, f.user_b)
    ) theirs using (friend);
$$;

-- From [me]'s side: FRIEND, REQUESTED (me asked), INCOMING (they asked) or NONE.
create function public.relation_to(me uuid, other uuid) returns text
    language sql stable security definer set search_path = ''
as $$
    select case
        when public.are_friends(me, other) then 'FRIEND'
        when exists (select 1 from public.friend_requests r where r.from_user = me and r.to_user = other) then 'REQUESTED'
        when exists (select 1 from public.friend_requests r where r.from_user = other and r.to_user = me) then 'INCOMING'
        else 'NONE'
    end;
$$;

-- Everything that changes a pair (request, accept, block) takes this lock first, so two people
-- acting at the same moment are done one after the other.
create function public.lock_pair(a uuid, b uuid) returns void
    language sql volatile security definer set search_path = ''
as $$
    select pg_advisory_xact_lock(hashtextextended(least(a, b)::text || greatest(a, b)::text, 0));
$$;

revoke execute on function public.are_friends(uuid, uuid) from public, anon, authenticated;
revoke execute on function public.is_blocked(uuid, uuid) from public, anon, authenticated;
revoke execute on function public.mutual_friends(uuid, uuid) from public, anon, authenticated;
revoke execute on function public.relation_to(uuid, uuid) from public, anon, authenticated;
revoke execute on function public.lock_pair(uuid, uuid) from public, anon, authenticated;

-- What the app calls ----------------------------------------------------------------------------

-- Find by username: the start of a username (a leading "@" is ignored), 3 characters at least,
-- 20 results at most. Follows each person's "Who can find me": ANYONE; FRIENDS_OF_FRIENDS when a
-- friend is shared; NO_ONE never (only their invite works). Someone already a friend is always
-- found. Blocks hide both ways.
create function public.find_people(query text)
returns table (user_id uuid, name text, username text, avatar_color text, mutual_friends integer, relation text)
    language sql stable security definer set search_path = ''
as $$
    with me as (select auth.uid() as id),
         q as (select ltrim(lower(btrim(coalesce(query, ''))), '@') as text)
    select p.user_id, p.name, p.username, p.avatar_color,
           public.mutual_friends(me.id, p.user_id),
           public.relation_to(me.id, p.user_id)
    from public.profiles p, me, q
    where me.id is not null
      and char_length(q.text) >= 3
      -- "_" and "%" in a username are plain characters here, not patterns.
      and p.username like replace(replace(replace(q.text, '\', '\\'), '%', '\%'), '_', '\_') || '%'
      and p.user_id <> me.id
      and not public.is_blocked(me.id, p.user_id)
      and (
          public.are_friends(me.id, p.user_id)
          or p.findable_by = 'ANYONE'
          or (p.findable_by = 'FRIENDS_OF_FRIENDS' and public.mutual_friends(me.id, p.user_id) > 0)
      )
    order by p.username
    limit 20;
$$;

-- The person an invite code belongs to, whatever their "Who can find me" (they gave the code).
-- Nothing for one's own code, an unknown code, a block either way, or after 30 lookups in the
-- last hour (so codes can't be tried one after another).
create function public.person_for_invite(code text)
returns table (user_id uuid, name text, username text, avatar_color text, mutual_friends integer, relation text)
    language plpgsql volatile security definer set search_path = ''
as $$
#variable_conflict use_column
declare
    me uuid := auth.uid();
begin
    if me is null then
        return;
    end if;
    delete from public.invite_lookups l where l.user_id = me and l.at < now() - interval '1 hour';
    if (select count(*) from public.invite_lookups l where l.user_id = me) >= 30 then
        return;
    end if;
    insert into public.invite_lookups (user_id) values (me);
    return query
    select p.user_id, p.name, p.username, p.avatar_color,
           public.mutual_friends(me, p.user_id),
           public.relation_to(me, p.user_id)
    from public.profiles p
    where p.invite_code = upper(btrim(coalesce(code, '')))
      and p.user_id <> me
      and not public.is_blocked(me, p.user_id);
end;
$$;

-- Asks [other] to be friends. FRIEND when they had already asked (both wanted it: friends now) or
-- when already friends; REQUESTED otherwise. A block is never revealed: the request is kept as
-- if it were waiting, but the other person never sees it and it can't be accepted.
create function public.send_friend_request(other uuid) returns text
    language plpgsql volatile security definer set search_path = ''
as $$
declare
    me uuid := auth.uid();
begin
    if me is null then
        raise exception 'not signed in' using errcode = '28000';
    end if;
    if other is null or other = me then
        raise exception 'not a person to add' using errcode = '22023';
    end if;
    if not exists (select 1 from public.profiles p where p.user_id = me)
       or not exists (select 1 from public.profiles p where p.user_id = other) then
        raise exception 'no profile' using errcode = 'P0002';
    end if;
    perform public.lock_pair(me, other);
    if public.is_blocked(me, other) then
        insert into public.friend_requests (from_user, to_user) values (me, other) on conflict do nothing;
        return 'REQUESTED';
    end if;
    if public.are_friends(me, other) then
        return 'FRIEND';
    end if;
    -- They asked first: only if their request is really still there (not just cancelled).
    delete from public.friend_requests r where r.from_user = other and r.to_user = me;
    if found then
        delete from public.friend_requests r where r.from_user = me and r.to_user = other;
        insert into public.friendships (user_a, user_b) values (least(me, other), greatest(me, other))
        on conflict do nothing;
        return 'FRIEND';
    end if;
    insert into public.friend_requests (from_user, to_user) values (me, other) on conflict do nothing;
    return 'REQUESTED';
end;
$$;

-- Accepts [other]'s request. Nothing happens if there is none (or it was just cancelled).
create function public.accept_friend_request(other uuid) returns void
    language plpgsql volatile security definer set search_path = ''
as $$
declare
    me uuid := auth.uid();
begin
    if me is null then
        raise exception 'not signed in' using errcode = '28000';
    end if;
    if other is null or other = me then
        return;
    end if;
    perform public.lock_pair(me, other);
    delete from public.friend_requests r where r.from_user = other and r.to_user = me;
    if not found then
        return;
    end if;
    delete from public.friend_requests r where r.from_user = me and r.to_user = other;
    if not public.is_blocked(me, other) then
        insert into public.friendships (user_a, user_b) values (least(me, other), greatest(me, other))
        on conflict do nothing;
    end if;
end;
$$;

-- Declines a request from [other], or cancels one sent to them. Silent either way.
create function public.forget_friend_request(other uuid) returns void
    language sql volatile security definer set search_path = ''
as $$
    delete from public.friend_requests r
    where auth.uid() is not null
      and ((r.from_user = other and r.to_user = auth.uid()) or (r.from_user = auth.uid() and r.to_user = other));
$$;

create function public.remove_friend(other uuid) returns void
    language sql volatile security definer set search_path = ''
as $$
    delete from public.friendships f
    where auth.uid() is not null
      and f.user_a = least(auth.uid(), other) and f.user_b = greatest(auth.uid(), other);
$$;

-- Ends the friendship and any request both ways, and keeps [other] from finding, adding or
-- inviting this person. They aren't told.
create function public.block_person(other uuid) returns void
    language plpgsql volatile security definer set search_path = ''
as $$
declare
    me uuid := auth.uid();
begin
    if me is null then
        raise exception 'not signed in' using errcode = '28000';
    end if;
    if other is null or other = me then
        return;
    end if;
    perform public.lock_pair(me, other);
    delete from public.friendships f where f.user_a = least(me, other) and f.user_b = greatest(me, other);
    delete from public.friend_requests r
    where (r.from_user = other and r.to_user = me) or (r.from_user = me and r.to_user = other);
    insert into public.blocks (blocker, blocked) values (me, other) on conflict do nothing;
end;
$$;

create function public.my_invite_code() returns text
    language sql stable security definer set search_path = ''
as $$
    select p.invite_code from public.profiles p where p.user_id = auth.uid();
$$;

-- Every friend, with their wake-up note for [on_day] when they share sunrises and have one.
-- Only this morning: [on_day] must be within a day of today (time zones differ), so a friend
-- can't read anyone's history. (Not called "day": a parameter of the same name as a column
-- would be read as the column.)
create function public.friends_this_morning(on_day date)
returns table (user_id uuid, name text, username text, avatar_color text, shares boolean, up_at timestamptz, streak integer)
    language sql stable security definer set search_path = ''
as $$
    select p.user_id, p.name, p.username, p.avatar_color, p.share_sunrises,
           case when p.share_sunrises then s.up_at end,
           case when p.share_sunrises then s.streak end
    from public.friendships f
    join public.profiles p
      on p.user_id = case when f.user_a = (select auth.uid()) then f.user_b else f.user_a end
    left join public.sunrises s
      on s.user_id = p.user_id and s.day = on_day
     and on_day between (now() at time zone 'UTC')::date - 1 and (now() at time zone 'UTC')::date + 1
    where (select auth.uid()) in (f.user_a, f.user_b)
      and not public.is_blocked(f.user_a, f.user_b);
$$;

-- Requests to me (incoming) and from me (waiting for them). A request from someone I blocked,
-- or who blocked me, is never shown to me.
create function public.friend_requests_for_me()
returns table (user_id uuid, name text, username text, avatar_color text, incoming boolean)
    language sql stable security definer set search_path = ''
as $$
    select p.user_id, p.name, p.username, p.avatar_color, true
    from public.friend_requests r
    join public.profiles p on p.user_id = r.from_user
    where r.to_user = auth.uid()
      and not public.is_blocked(r.from_user, r.to_user)
    union all
    select p.user_id, p.name, p.username, p.avatar_color, false
    from public.friend_requests r
    join public.profiles p on p.user_id = r.to_user
    where r.from_user = auth.uid();
$$;

revoke execute on function public.find_people(text) from public, anon;
revoke execute on function public.person_for_invite(text) from public, anon;
revoke execute on function public.send_friend_request(uuid) from public, anon;
revoke execute on function public.accept_friend_request(uuid) from public, anon;
revoke execute on function public.forget_friend_request(uuid) from public, anon;
revoke execute on function public.remove_friend(uuid) from public, anon;
revoke execute on function public.block_person(uuid) from public, anon;
revoke execute on function public.my_invite_code() from public, anon;
revoke execute on function public.friends_this_morning(date) from public, anon;
revoke execute on function public.friend_requests_for_me() from public, anon;

grant execute on function public.find_people(text) to authenticated;
grant execute on function public.person_for_invite(text) to authenticated;
grant execute on function public.send_friend_request(uuid) to authenticated;
grant execute on function public.accept_friend_request(uuid) to authenticated;
grant execute on function public.forget_friend_request(uuid) to authenticated;
grant execute on function public.remove_friend(uuid) to authenticated;
grant execute on function public.block_person(uuid) to authenticated;
grant execute on function public.my_invite_code() to authenticated;
grant execute on function public.friends_this_morning(date) to authenticated;
grant execute on function public.friend_requests_for_me() to authenticated;

commit;
