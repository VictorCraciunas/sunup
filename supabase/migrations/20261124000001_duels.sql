-- Sunup friends, part 2 (plan "Friends 2"): the morning duel. A challenge carries 3 frozen
-- cards for one morning; both people stop their alarm with them; each phone sends its play.
--
-- Run once in Supabase, after the friends file: SQL Editor → paste → Run (see docs/SUPABASE.md).
--
-- Rules (docs/superpowers/specs/2026-11-23-friends-design.md, "Duel rules"):
-- - Friends only: removing or blocking a friend ends every duel with them (a block looks the
--   same as a removal, so it's never revealed).
-- - One duel per person per morning, both ways: sending a challenge, or accepting one, takes your
--   morning (a challenge you sent and that was declined still does: you play it anyway).
-- - "Ask me the night before" off, or "Always accept from …" on: accepted by itself, if the
--   friend's morning is free.
-- - "Not tomorrow" is silent: the challenger sees it as still waiting until the day is over.
--   An accepted duel can't be declined any more (that would show, and dodge a loss).
-- - Nobody sees the other's play before playing (or before the day is over).
-- Nothing here is readable directly: everything goes through the functions below.

begin;

-- Tables ------------------------------------------------------------------------------------

create table public.duels (
    id uuid primary key default gen_random_uuid(),
    challenger uuid not null references auth.users (id) on delete cascade,
    friend uuid not null references auth.users (id) on delete cascade,
    -- The morning, as a calendar date (each plays on their own clock).
    day date not null,
    deck_name text not null check (char_length(deck_name) between 1 and 60),
    -- What each of the 3 cards shows (question, choices, right answer, map), frozen when sent.
    cards jsonb not null check (
        case when jsonb_typeof(cards) = 'array'
             then jsonb_array_length(cards) = 3
                  and not jsonb_path_exists(cards, '$[*] ? (@.type() != "object")')
                  and octet_length(cards::text) <= 20000
             else false end
    ),
    status text not null default 'SENT' check (status in ('SENT', 'ACCEPTED', 'DECLINED', 'CANCELLED')),
    gg_challenger boolean not null default false,
    gg_friend boolean not null default false,
    -- The friend's phone has the cards. Without them the duel doesn't count (their morning had
    -- the usual cards): accepted by itself, say, but Sunup wasn't opened before the morning.
    friend_has_cards boolean not null default false,
    created_at timestamptz not null default now(),
    check (challenger <> friend)
);
create index duels_challenger_day on public.duels (challenger, day);
create index duels_friend_day on public.duels (friend, day);

-- One play per person per duel: how many right first time, how long, when they were up (null
-- after Emergency stop), and which cards were right.
create table public.duel_plays (
    duel_id uuid not null references public.duels (id) on delete cascade,
    user_id uuid not null references auth.users (id) on delete cascade,
    right_count integer not null check (right_count between 0 and 3),
    -- An hour at most: the alarm rings for 15 minutes.
    millis integer not null check (millis between 0 and 3600000),
    up_at timestamptz,
    per_card boolean[] not null check (
        array_ndims(per_card) = 1 and cardinality(per_card) = 3 and array_position(per_card, null) is null
    ),
    played_at timestamptz not null default now(),
    primary key (duel_id, user_id),
    check (right_count = cardinality(array_remove(per_card, false)))
);

-- "Always accept from …": [user_id] accepts challenges from [from_user] by itself.
create table public.duel_auto_accept (
    user_id uuid not null references auth.users (id) on delete cascade,
    from_user uuid not null references auth.users (id) on delete cascade,
    created_at timestamptz not null default now(),
    primary key (user_id, from_user)
);

-- A reported duel, for the app's owner to look at in the dashboard.
create table public.reports (
    id uuid primary key default gen_random_uuid(),
    reporter uuid not null references auth.users (id) on delete cascade,
    -- Kept when the reported person deletes their account.
    reported uuid references auth.users (id) on delete set null,
    duel_id uuid references public.duels (id) on delete set null,
    deck_name text,
    cards jsonb,
    created_at timestamptz not null default now(),
    unique (reporter, duel_id)
);

alter table public.duels enable row level security;
alter table public.duel_plays enable row level security;
alter table public.duel_auto_accept enable row level security;
alter table public.reports enable row level security;

revoke all on table public.duels, public.duel_plays, public.duel_auto_accept, public.reports
    from anon, authenticated;

-- Helpers (only the functions below use them) ------------------------------------------------

-- Whether [who]'s morning on [on_day] is taken by a duel other than [except_duel]. A duel with
-- someone no longer a friend doesn't count (it's over).
create function public.morning_taken(who uuid, on_day date, except_duel uuid default null) returns boolean
    language sql stable security definer set search_path = ''
as $$
    select exists (
        select 1 from public.duels d
        where d.day = on_day
          and d.id is distinct from except_duel
          and public.are_friends(d.challenger, d.friend)
          and (
              (d.challenger = who and d.status in ('SENT', 'ACCEPTED', 'DECLINED'))
              or (d.friend = who and d.status = 'ACCEPTED')
          )
    );
$$;

-- Both people's mornings, always in the same order (so two locks can never wait on each
-- other): two people acting at once on the same morning are done one after the other.
create function public.lock_mornings(a uuid, b uuid, on_day date) returns void
    language plpgsql volatile security definer set search_path = ''
as $$
begin
    perform pg_advisory_xact_lock(hashtextextended(least(a, b)::text || to_char(on_day, 'YYYY-MM-DD'), 2));
    perform pg_advisory_xact_lock(hashtextextended(greatest(a, b)::text || to_char(on_day, 'YYYY-MM-DD'), 2));
end;
$$;

-- A play as the app reads it: {"right":2,"millis":41000,"up_at":"…","per_card":[true,false,true]}.
create function public.play_json(the_duel uuid, who uuid) returns jsonb
    language sql stable security definer set search_path = ''
as $$
    select jsonb_build_object(
        'right', p.right_count, 'millis', p.millis, 'up_at', p.up_at, 'per_card', to_jsonb(p.per_card)
    )
    from public.duel_plays p
    where p.duel_id = the_duel and p.user_id = who;
$$;

revoke execute on function public.morning_taken(uuid, date, uuid) from public, anon, authenticated;
revoke execute on function public.lock_mornings(uuid, uuid, date) from public, anon, authenticated;
revoke execute on function public.play_json(uuid, uuid) from public, anon, authenticated;

-- What the app calls ----------------------------------------------------------------------------
-- (Parameter names never match a column name, so they can't be read as one.)

-- Challenges [to_friend] for [on_day] with [chosen_cards] from [deck]. Answers BUSY (nothing
-- saved) when the caller's morning is taken; ACCEPTED when the friend accepts by itself; SENT.
create function public.send_duel(to_friend uuid, on_day date, deck text, chosen_cards jsonb)
returns table (new_duel uuid, outcome text)
    language plpgsql volatile security definer set search_path = ''
as $$
declare
    me uuid := auth.uid();
    today date := (now() at time zone 'UTC')::date;
    created uuid;
    auto boolean;
begin
    if me is null then
        raise exception 'not signed in' using errcode = '28000';
    end if;
    if to_friend is null or to_friend = me or not public.are_friends(me, to_friend)
       or public.is_blocked(me, to_friend) then
        raise exception 'not a friend' using errcode = '22023';
    end if;
    -- Tomorrow on the caller's clock, a day either side for time zones.
    if on_day is null or on_day < today or on_day > today + 2 then
        raise exception 'not a duel day' using errcode = '22023';
    end if;
    perform public.lock_mornings(me, to_friend, on_day);
    if public.morning_taken(me, on_day) then
        return query select null::uuid, 'BUSY'::text;
        return;
    end if;
    auto := (
        not coalesce((select p.ask_before_cards from public.profiles p where p.user_id = to_friend), true)
        or exists (select 1 from public.duel_auto_accept a where a.user_id = to_friend and a.from_user = me)
    ) and not public.morning_taken(to_friend, on_day);
    insert into public.duels (challenger, friend, day, deck_name, cards, status)
    values (me, to_friend, on_day, deck, chosen_cards, case when auto then 'ACCEPTED' else 'SENT' end)
    returning id into created;
    return query select created, case when auto then 'ACCEPTED' else 'SENT' end;
end;
$$;

-- The friend answers: ACCEPTED, DECLINED ("Not tomorrow", silent), BUSY (their morning is taken
-- by another duel) or GONE (cancelled, over, no longer friends, or not theirs). Accepting again
-- after "Not tomorrow" works (Undo); an accepted duel stays accepted.
create function public.answer_duel(the_duel uuid, accept boolean) returns text
    language plpgsql volatile security definer set search_path = ''
as $$
declare
    me uuid := auth.uid();
    today date := (now() at time zone 'UTC')::date;
    d public.duels%rowtype;
begin
    if me is null then
        raise exception 'not signed in' using errcode = '28000';
    end if;
    select * into d from public.duels x where x.id = the_duel and x.friend = me;
    if not found then
        return 'GONE';
    end if;
    perform public.lock_mornings(d.challenger, me, d.day);
    -- Read again under the lock: the challenger may have just cancelled.
    select * into d from public.duels x where x.id = the_duel;
    if not found or d.status = 'CANCELLED' or d.day < today - 1 or not public.are_friends(me, d.challenger) then
        return 'GONE';
    end if;
    if accept then
        if d.status = 'ACCEPTED' then
            return 'ACCEPTED';
        end if;
        if public.morning_taken(me, d.day, d.id) then
            return 'BUSY';
        end if;
        update public.duels x set status = 'ACCEPTED' where x.id = d.id;
        return 'ACCEPTED';
    end if;
    -- Declining an accepted duel would show to the challenger, and dodge a "didn't play".
    if d.status = 'ACCEPTED' then
        return 'ACCEPTED';
    end if;
    update public.duels x set status = 'DECLINED' where x.id = d.id;
    return 'DECLINED';
end;
$$;

-- The challenger takes back a challenge not accepted yet.
create function public.cancel_duel(the_duel uuid) returns void
    language plpgsql volatile security definer set search_path = ''
as $$
declare
    me uuid := auth.uid();
    d public.duels%rowtype;
begin
    if me is null then
        raise exception 'not signed in' using errcode = '28000';
    end if;
    select * into d from public.duels x where x.id = the_duel and x.challenger = me;
    if not found then
        return;
    end if;
    perform public.lock_mornings(me, d.friend, d.day);
    update public.duels x set status = 'CANCELLED'
    where x.id = the_duel and x.status in ('SENT', 'DECLINED')
      and not exists (select 1 from public.duel_plays p where p.duel_id = x.id);
end;
$$;

-- "Always accept from [other]" on or off.
create function public.set_always_accept(other uuid, turn_on boolean) returns void
    language plpgsql volatile security definer set search_path = ''
as $$
declare
    me uuid := auth.uid();
begin
    if me is null then
        raise exception 'not signed in' using errcode = '28000';
    end if;
    if turn_on and other is not null and public.are_friends(me, other) then
        insert into public.duel_auto_accept (user_id, from_user) values (me, other) on conflict do nothing;
    else
        delete from public.duel_auto_accept a where a.user_id = me and a.from_user = other;
    end if;
end;
$$;

-- The caller's play. The challenger always plays (unless cancelled); the friend only an accepted
-- duel. Around the duel's day only; the first play counts.
create function public.record_duel_play(
    the_duel uuid, right_answers integer, took_millis integer, woke_at timestamptz, each_card boolean[]
) returns void
    language plpgsql volatile security definer set search_path = ''
as $$
declare
    me uuid := auth.uid();
    today date := (now() at time zone 'UTC')::date;
begin
    if me is null then
        raise exception 'not signed in' using errcode = '28000';
    end if;
    -- Under the same lock as answering and cancelling, so neither can slip past a play.
    perform public.lock_mornings(d.challenger, d.friend, d.day) from public.duels d where d.id = the_duel;
    insert into public.duel_plays (duel_id, user_id, right_count, millis, up_at, per_card)
    select d.id, me, right_answers, took_millis, woke_at, each_card
    from public.duels d
    where d.id = the_duel
      and d.day between today - 2 and today + 1
      and public.are_friends(d.challenger, d.friend)
      and (woke_at is null or woke_at::date between d.day - 1 and d.day + 1)
      and (
          (d.challenger = me and d.status <> 'CANCELLED')
          or (d.friend = me and d.status = 'ACCEPTED')
      )
    on conflict do nothing;
    -- A friend who played had the cards.
    update public.duels d set friend_has_cards = true
    where d.id = the_duel and d.friend = me
      and exists (select 1 from public.duel_plays p where p.duel_id = d.id and p.user_id = me);
end;
$$;

-- The friend's phone has the duel's cards (accepted on it, or fetched when it opened).
create function public.duel_received(the_duel uuid) returns void
    language sql volatile security definer set search_path = ''
as $$
    update public.duels d set friend_has_cards = true
    where d.id = the_duel and d.friend = auth.uid() and d.status = 'ACCEPTED';
$$;

-- "Send GG" on a result.
create function public.send_gg(the_duel uuid) returns void
    language sql volatile security definer set search_path = ''
as $$
    update public.duels d
    set gg_challenger = d.gg_challenger or d.challenger = auth.uid(),
        gg_friend = d.gg_friend or d.friend = auth.uid()
    where d.id = the_duel and auth.uid() in (d.challenger, d.friend);
$$;

-- The friend reports the cards a challenger sent.
create function public.report_duel(the_duel uuid) returns void
    language sql volatile security definer set search_path = ''
as $$
    insert into public.reports (reporter, reported, duel_id, deck_name, cards)
    select auth.uid(), d.challenger, d.id, d.deck_name, d.cards
    from public.duels d
    where d.id = the_duel and d.friend = auth.uid()
    on conflict do nothing;
$$;

-- The caller's duels from [from_day] on (newest first): the other person (name, username,
-- colour only), the cards, the status as the caller may see it, both plays as allowed, GG, and
-- whether the caller always accepts from them.
create function public.my_duels(from_day date)
returns table (
    duel_id uuid, opponent_id uuid, opponent_name text, opponent_username text, opponent_color text,
    i_challenged boolean, day date, deck_name text, cards jsonb, status text,
    my_play jsonb, their_play jsonb, gg_from_them boolean, gg_sent boolean, always_accept boolean,
    friend_has_cards boolean
)
    language sql stable security definer set search_path = ''
as $$
    select d.id,
           p.user_id, p.name, p.username, p.avatar_color,
           d.challenger = me.id,
           d.day, d.deck_name, d.cards,
           -- "Not tomorrow" stays silent until the day is over.
           case when d.challenger = me.id and d.status = 'DECLINED' and d.day >= me.today - 1
                then 'SENT' else d.status end,
           public.play_json(d.id, me.id),
           -- The other's play: once I've played, or the day is over (and never the challenger's
           -- to a friend who didn't accept).
           case when (public.play_json(d.id, me.id) is not null or d.day < me.today - 1)
                     and (d.status = 'ACCEPTED' or d.challenger = me.id)
                then public.play_json(d.id, p.user_id) end,
           case when d.challenger = me.id then d.gg_friend else d.gg_challenger end,
           case when d.challenger = me.id then d.gg_challenger else d.gg_friend end,
           exists (select 1 from public.duel_auto_accept a where a.user_id = me.id and a.from_user = p.user_id),
           d.friend_has_cards
    from public.duels d
    cross join (select auth.uid() as id, (now() at time zone 'UTC')::date as today) me
    join public.profiles p
      on p.user_id = case when d.challenger = me.id then d.friend else d.challenger end
    where me.id is not null
      and me.id in (d.challenger, d.friend)
      and d.day >= from_day
      and d.status <> 'CANCELLED'
      -- Removing or blocking ends the duels; both look the same.
      and public.are_friends(d.challenger, d.friend)
    order by d.day desc, d.created_at desc
    limit 200;
$$;

revoke execute on function public.send_duel(uuid, date, text, jsonb) from public, anon;
revoke execute on function public.answer_duel(uuid, boolean) from public, anon;
revoke execute on function public.cancel_duel(uuid) from public, anon;
revoke execute on function public.set_always_accept(uuid, boolean) from public, anon;
revoke execute on function public.record_duel_play(uuid, integer, integer, timestamptz, boolean[]) from public, anon;
revoke execute on function public.duel_received(uuid) from public, anon;
revoke execute on function public.send_gg(uuid) from public, anon;
revoke execute on function public.report_duel(uuid) from public, anon;
revoke execute on function public.my_duels(date) from public, anon;

grant execute on function public.send_duel(uuid, date, text, jsonb) to authenticated;
grant execute on function public.answer_duel(uuid, boolean) to authenticated;
grant execute on function public.cancel_duel(uuid) to authenticated;
grant execute on function public.set_always_accept(uuid, boolean) to authenticated;
grant execute on function public.record_duel_play(uuid, integer, integer, timestamptz, boolean[]) to authenticated;
grant execute on function public.duel_received(uuid) to authenticated;
grant execute on function public.send_gg(uuid) to authenticated;
grant execute on function public.report_duel(uuid) to authenticated;
grant execute on function public.my_duels(date) to authenticated;

commit;
