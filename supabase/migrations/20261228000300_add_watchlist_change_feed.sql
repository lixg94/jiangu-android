-- Durable per-user change feed for gap-free incremental watchlist pulls.
-- The trigger serializes each user's change-log allocation until transaction end,
-- so a later committed change cannot overtake an earlier uncommitted change.
create table if not exists public.watchlist_change_log (
    change_id bigint generated always as identity primary key,
    user_id uuid not null references auth.users(id) on delete cascade,
    entry_id uuid not null,
    revision bigint not null check (revision > 0),
    entry jsonb not null,
    changed_at timestamptz not null default clock_timestamp()
);

-- Physical deletion would bypass the tombstone/change-feed contract; clients must use the DELETE RPC.
revoke delete on public.watchlist_entries from public, anon, authenticated;

create index if not exists watchlist_change_log_user_cursor_idx
    on public.watchlist_change_log(user_id, change_id);

alter table public.watchlist_change_log enable row level security;
revoke all on public.watchlist_change_log from public, anon, authenticated;

create or replace function public.lock_watchlist_change_feed()
returns trigger
language plpgsql
security definer
set search_path = ''
as $function$
begin
    -- Acquire the per-user lock BEFORE the row's AFTER-trigger allocates
    -- its identity value, preserving commit/cursor order across transactions.
    perform pg_catalog.pg_advisory_xact_lock(
        pg_catalog.hashtextextended(new.user_id::text, 2)
    );
    return new;
end;
$function$;

revoke all on function public.lock_watchlist_change_feed() from public, anon, authenticated;

drop trigger if exists watchlist_entries_change_lock_trigger on public.watchlist_entries;
create trigger watchlist_entries_change_lock_trigger
    before insert or update on public.watchlist_entries
    for each row execute function public.lock_watchlist_change_feed();

create or replace function public.capture_watchlist_change()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
    insert into public.watchlist_change_log(user_id, entry_id, revision, entry)
    values (new.user_id, new.id, new.revision, pg_catalog.to_jsonb(new));

    return new;
end;
$$;

revoke all on function public.capture_watchlist_change() from public, anon, authenticated;

drop trigger if exists watchlist_entries_change_log_trigger on public.watchlist_entries;
create trigger watchlist_entries_change_log_trigger
    after insert or update on public.watchlist_entries
    for each row execute function public.capture_watchlist_change();

create or replace function public.pull_watchlist_changes(
    p_after_change_id bigint default 0,
    p_limit integer default 100
)
returns table (
    change_id bigint,
    entry_id uuid,
    revision bigint,
    entry jsonb,
    changed_at timestamptz
)
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_user_id uuid := auth.uid();
begin
    if v_user_id is null then
        raise exception 'authentication required' using errcode = '42501';
    end if;
    if p_after_change_id is null or p_after_change_id < 0
       or p_limit is null or p_limit < 1 or p_limit > 500 then
        raise exception 'invalid change cursor or page size';
    end if;

    return query
    select c.change_id, c.entry_id, c.revision, c.entry, c.changed_at
    from public.watchlist_change_log c
    where c.user_id = v_user_id
      and c.change_id > p_after_change_id
    order by c.change_id asc
    limit p_limit;
end;
$$;

revoke all on function public.pull_watchlist_changes(bigint, integer) from public, anon;
grant execute on function public.pull_watchlist_changes(bigint, integer) to authenticated;
