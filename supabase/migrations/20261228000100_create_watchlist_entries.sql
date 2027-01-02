-- Initial private personal watchlist table. Apply through Supabase migrations.
create table if not exists public.watchlist_entries (
    id uuid primary key,
    user_id uuid not null default auth.uid() references auth.users(id) on delete cascade,
    security_id text not null,
    symbol text not null,
    display_name text not null,
    exchange text not null check (exchange in ('SSE', 'SZSE', 'BSE')),
    note text not null default '',
    sort_order bigint not null default 0,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    deleted_at timestamptz,
    revision bigint not null default 1 check (revision > 0),
    constraint watchlist_security_id_nonempty check (length(trim(security_id)) > 0),
    constraint watchlist_symbol_nonempty check (length(trim(symbol)) > 0),
    constraint watchlist_display_name_nonempty check (length(trim(display_name)) > 0)
);

create unique index if not exists watchlist_entries_active_security_unique
    on public.watchlist_entries (user_id, security_id)
    where deleted_at is null;

create index if not exists watchlist_entries_user_updated_idx
    on public.watchlist_entries (user_id, updated_at, id);

alter table public.watchlist_entries enable row level security;

create policy watchlist_entries_select_own
    on public.watchlist_entries for select
    to authenticated
    using (user_id = (select auth.uid()));

create policy watchlist_entries_insert_own
    on public.watchlist_entries for insert
    to authenticated
    with check (user_id = (select auth.uid()));

create policy watchlist_entries_update_own
    on public.watchlist_entries for update
    to authenticated
    using (user_id = (select auth.uid()))
    with check (user_id = (select auth.uid()));

create policy watchlist_entries_delete_own
    on public.watchlist_entries for delete
    to authenticated
    using (user_id = (select auth.uid()));

create or replace function public.bump_watchlist_entry_revision()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
    if new.id is distinct from old.id or new.user_id is distinct from old.user_id then
        raise exception 'watchlist entry identity and owner are immutable';
    end if;
    new.created_at := old.created_at;
    new.updated_at := clock_timestamp();
    new.revision := old.revision + 1;
    return new;
end;
$$;

create trigger watchlist_entries_revision_trigger
    before update on public.watchlist_entries
    for each row execute function public.bump_watchlist_entry_revision();

revoke all on public.watchlist_entries from anon;
grant select, insert, update, delete on public.watchlist_entries to authenticated;
