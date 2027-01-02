-- Atomic, idempotent watchlist synchronization API.
-- Clients submit one operation at a time and must use the returned revision
-- as the base revision for the next mutation of the same entry.

create table if not exists public.watchlist_sync_operations (
    user_id uuid not null references auth.users(id) on delete cascade,
    operation_id uuid not null,
    request_hash text not null,
    entry_id uuid not null,
    result_revision bigint not null check (result_revision > 0),
    result_entry jsonb not null,
    created_at timestamptz not null default now(),
    primary key (user_id, operation_id)
);

alter table public.watchlist_sync_operations enable row level security;
revoke all on public.watchlist_sync_operations from anon, authenticated;

create or replace function public.apply_watchlist_mutation(
    p_operation_id uuid,
    p_operation text,
    p_entry jsonb,
    p_base_revision bigint default null
)
returns table (
    outcome text,
    result_revision bigint,
    current_entry jsonb
)
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_user_id uuid := auth.uid();
    v_entry_id uuid;
    v_existing public.watchlist_entries%rowtype;
    v_receipt public.watchlist_sync_operations%rowtype;
    v_hash text;
    v_revision bigint;
    v_result_entry jsonb;
    v_deleted_at timestamptz;
begin
    if v_user_id is null then
        raise exception 'authentication required' using errcode = '42501';
    end if;
    if p_operation_id is null or p_entry is null or p_operation is null
       or p_operation not in ('UPSERT', 'DELETE') then
        raise exception 'invalid watchlist mutation';
    end if;

    v_entry_id := (p_entry ->> 'id')::uuid;
    if v_entry_id is null then
        raise exception 'entry id is required';
    end if;
    if length(trim(coalesce(p_entry ->> 'security_id', ''))) = 0
       or length(trim(coalesce(p_entry ->> 'symbol', ''))) = 0
       or length(trim(coalesce(p_entry ->> 'display_name', ''))) = 0
       or coalesce(p_entry ->> 'exchange', '') not in ('SSE', 'SZSE', 'BSE') then
        raise exception 'invalid watchlist entry fields';
    end if;

    v_hash := md5(jsonb_build_object(
        'operation', p_operation,
        'entry', p_entry,
        'base_revision', p_base_revision
    )::text);

    -- Serialize retries using the same operation ID, including concurrent calls.
    perform pg_catalog.pg_advisory_xact_lock(
        pg_catalog.hashtextextended(v_user_id::text || ':' || p_operation_id::text, 0)
    );

    select * into v_receipt
    from public.watchlist_sync_operations
    where user_id = v_user_id and operation_id = p_operation_id;

    if found then
        if v_receipt.request_hash <> v_hash then
            raise exception 'operation id reused with different payload';
        end if;
        return query
        select 'applied'::text, v_receipt.result_revision, v_receipt.result_entry;
        return;
    end if;

    select * into v_existing
    from public.watchlist_entries
    where id = v_entry_id and user_id = v_user_id
    for update;

    if not found then
        if p_base_revision is not null then
            return query select 'conflict'::text, null::bigint, null::jsonb;
            return;
        end if;
        if p_operation = 'DELETE' then
            raise exception 'cannot delete an entry that does not exist';
        end if;

        insert into public.watchlist_entries (
            id, user_id, security_id, symbol, display_name, exchange,
            note, sort_order
        ) values (
            v_entry_id, v_user_id, p_entry ->> 'security_id',
            p_entry ->> 'symbol', p_entry ->> 'display_name',
            p_entry ->> 'exchange', coalesce(p_entry ->> 'note', ''),
            coalesce((p_entry ->> 'sort_order')::bigint, 0)
        )
        returning revision into v_revision;
    else
        if p_base_revision is null or v_existing.revision <> p_base_revision then
            return query select 'conflict'::text, v_existing.revision, to_jsonb(v_existing);
            return;
        end if;

        if p_operation = 'DELETE' then
            update public.watchlist_entries
            set deleted_at = coalesce(deleted_at, clock_timestamp())
            where id = v_entry_id and user_id = v_user_id
            returning revision into v_revision;
        else
            update public.watchlist_entries
            set security_id = p_entry ->> 'security_id',
                symbol = p_entry ->> 'symbol',
                display_name = p_entry ->> 'display_name',
                exchange = p_entry ->> 'exchange',
                note = coalesce(p_entry ->> 'note', ''),
                sort_order = coalesce((p_entry ->> 'sort_order')::bigint, 0),
                deleted_at = null
            where id = v_entry_id and user_id = v_user_id
            returning revision into v_revision;
        end if;
    end if;

    select to_jsonb(e) into v_result_entry
    from public.watchlist_entries e
    where e.id = v_entry_id and e.user_id = v_user_id;

    insert into public.watchlist_sync_operations (
        user_id, operation_id, request_hash, entry_id, result_revision, result_entry
    ) values (v_user_id, p_operation_id, v_hash, v_entry_id, v_revision, v_result_entry);

    return query select 'applied'::text, v_revision, v_result_entry;
end;
$$;

revoke all on function public.apply_watchlist_mutation(uuid, text, jsonb, bigint) from public, anon;
grant execute on function public.apply_watchlist_mutation(uuid, text, jsonb, bigint) to authenticated;
