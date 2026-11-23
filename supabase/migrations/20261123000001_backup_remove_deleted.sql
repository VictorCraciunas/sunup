-- Sunup backup: deleted decks, cards and alarms are removed from the account instead of kept
-- with deleted_at set (one phone per person, so nothing needs to remember a deletion).
--
-- Run once in Supabase, after 20261122000002_backup.sql: SQL Editor → paste → Run.

begin;

-- A removed card takes its progress with it. (Its answers stay in review_log: they are the
-- history the Progress tab counts.)
create function public.remove_card_progress() returns trigger
    language plpgsql
    set search_path = ''
as $$
begin
    delete from public.review_states
    where user_id = old.user_id and note_id = old.id;
    return old;
end;
$$;

revoke execute on function public.remove_card_progress() from public, anon, authenticated;

create trigger notes_remove_card_progress
    after delete on public.notes
    for each row execute function public.remove_card_progress();

-- What was backed up before this change, marked as deleted: gone now (cards first, so the
-- trigger above also takes their progress).
delete from public.notes where deleted_at is not null;
delete from public.decks where deleted_at is not null;
delete from public.alarms where deleted_at is not null;

commit;
