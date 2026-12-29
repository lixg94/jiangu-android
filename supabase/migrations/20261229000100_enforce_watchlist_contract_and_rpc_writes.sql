-- Enforce the same watchlist value contract at the database boundary.
-- Kotlin String.length counts UTF-16 code units; mirror that for non-BMP text.
create or replace function public.watchlist_utf16_length(p_value text)
returns integer
language sql
immutable
strict
parallel safe
set search_path = ''
as $watchlist_utf16$
    select coalesce(
        sum(case
            when pg_catalog.ascii(pg_catalog.substr(p_value, character_index, 1)) > 65535 then 2
            else 1
        end),
        0
    )::integer
    from pg_catalog.generate_series(1, pg_catalog.char_length(p_value)) as chars(character_index);
$watchlist_utf16$;

-- Clients may read their own rows, but all mutations must pass through the
-- security-definer RPC so operation receipts and revision CAS cannot be bypassed.
alter table public.watchlist_entries
    add constraint watchlist_symbol_six_digits
        check (symbol ~ '^[0-9]{6}
    add constraint watchlist_security_id_matches_symbol
        check (security_id = exchange || ':' || symbol),
    add constraint watchlist_display_name_length
        check (display_name ~ '[^[:space:]]' and public.watchlist_utf16_length(display_name) <= 80),
    add constraint watchlist_note_length
        check (public.watchlist_utf16_length(note) <= 2000);

-- Keep the authenticated SELECT path and RLS policy. Remove direct write
-- privileges; SECURITY DEFINER apply_watchlist_mutation remains the write API.
revoke insert, update on public.watchlist_entries from public, anon, authenticated;
grant select on public.watchlist_entries to authenticated;

drop policy if exists watchlist_entries_insert_own on public.watchlist_entries;
drop policy if exists watchlist_entries_update_own on public.watchlist_entries;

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
as $apply_watchlist_mutation$
declare
    v_user_id uuid := auth.uid();
    v_entry_id uuid;
    v_existing public.watchlist_entries%rowtype;
    v_receipt public.watchlist_sync_operations%rowtype;
    v_hash text;
    v_revision bigint;
    v_result_entry jsonb;
    v_symbol text;
    v_security_id text;
    v_display_name text;
    v_exchange text;
    v_note text;
begin
    if v_user_id is null then
        raise exception 'authentication required' using errcode = '42501';
    end if;
    if p_operation_id is null or p_entry is null or jsonb_typeof(p_entry) <> 'object'
       or p_operation is null or p_operation not in ('UPSERT', 'DELETE') then
        raise exception 'invalid watchlist mutation';
    end if;

    v_entry_id := (p_entry ->> 'id')::uuid;
    if v_entry_id is null then
        raise exception 'entry id is required';
    end if;

    v_symbol := p_entry ->> 'symbol';
    v_security_id := p_entry ->> 'security_id';
    v_display_name := p_entry ->> 'display_name';
    v_exchange := p_entry ->> 'exchange';
    v_note := coalesce(p_entry ->> 'note', '');

    if v_symbol is null or v_symbol !~ '^[0-9]{6}
       or v_exchange is null or v_exchange not in ('SSE', 'SZSE', 'BSE')
       or v_security_id is null
       or v_security_id is distinct from (v_exchange || ':' || v_symbol)
       or v_display_name is null
       or v_display_name !~ '[^[:space:]]'
       or public.watchlist_utf16_length(v_display_name) > 80
       or public.watchlist_utf16_length(v_note) > 2000 then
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
            v_entry_id, v_user_id, v_security_id,
            v_symbol, v_display_name, v_exchange, v_note,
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
            set security_id = v_security_id,
                symbol = v_symbol,
                display_name = v_display_name,
                exchange = v_exchange,
                note = v_note,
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
$apply_watchlist_mutation$;

revoke all on function public.apply_watchlist_mutation(uuid, text, jsonb, bigint) from public, anon;
grant execute on function public.apply_watchlist_mutation(uuid, text, jsonb, bigint) to authenticated;
),
    add constraint watchlist_security_id_matches_symbol
        check (security_id = exchange || ':' || btrim(symbol)),
    add constraint watchlist_display_name_length
        check (display_name ~ '[^[:space:]]' and public.watchlist_utf16_length(display_name) <= 80),
    add constraint watchlist_note_length
        check (public.watchlist_utf16_length(note) <= 2000);

-- Keep the authenticated SELECT path and RLS policy. Remove direct write
-- privileges; SECURITY DEFINER apply_watchlist_mutation remains the write API.
revoke insert, update on public.watchlist_entries from public, anon, authenticated;
grant select on public.watchlist_entries to authenticated;

drop policy if exists watchlist_entries_insert_own on public.watchlist_entries;
drop policy if exists watchlist_entries_update_own on public.watchlist_entries;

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
as $apply_watchlist_mutation$
declare
    v_user_id uuid := auth.uid();
    v_entry_id uuid;
    v_existing public.watchlist_entries%rowtype;
    v_receipt public.watchlist_sync_operations%rowtype;
    v_hash text;
    v_revision bigint;
    v_result_entry jsonb;
    v_symbol text;
    v_security_id text;
    v_display_name text;
    v_exchange text;
    v_note text;
begin
    if v_user_id is null then
        raise exception 'authentication required' using errcode = '42501';
    end if;
    if p_operation_id is null or p_entry is null or jsonb_typeof(p_entry) <> 'object'
       or p_operation is null or p_operation not in ('UPSERT', 'DELETE') then
        raise exception 'invalid watchlist mutation';
    end if;

    v_entry_id := (p_entry ->> 'id')::uuid;
    if v_entry_id is null then
        raise exception 'entry id is required';
    end if;

    v_symbol := p_entry ->> 'symbol';
    v_security_id := p_entry ->> 'security_id';
    v_display_name := p_entry ->> 'display_name';
    v_exchange := p_entry ->> 'exchange';
    v_note := coalesce(p_entry ->> 'note', '');

    if v_symbol is null or btrim(v_symbol) !~ '^[0-9]{6}$'
       or v_exchange is null or v_exchange not in ('SSE', 'SZSE', 'BSE')
       or v_security_id is null
       or v_security_id is distinct from (v_exchange || ':' || btrim(v_symbol))
       or v_display_name is null
       or v_display_name !~ '[^[:space:]]'
       or public.watchlist_utf16_length(v_display_name) > 80
       or public.watchlist_utf16_length(v_note) > 2000 then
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
            v_entry_id, v_user_id, v_security_id,
            v_symbol, v_display_name, v_exchange, v_note,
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
            set security_id = v_security_id,
                symbol = v_symbol,
                display_name = v_display_name,
                exchange = v_exchange,
                note = v_note,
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
$apply_watchlist_mutation$;

revoke all on function public.apply_watchlist_mutation(uuid, text, jsonb, bigint) from public, anon;
grant execute on function public.apply_watchlist_mutation(uuid, text, jsonb, bigint) to authenticated;

       or v_exchange is null or v_exchange not in ('SSE', 'SZSE', 'BSE')
       or v_security_id is null
       or v_security_id is distinct from (v_exchange || ':' || btrim(v_symbol))
       or v_display_name is null
       or v_display_name !~ '[^[:space:]]'
       or public.watchlist_utf16_length(v_display_name) > 80
       or public.watchlist_utf16_length(v_note) > 2000 then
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
            v_entry_id, v_user_id, v_security_id,
            v_symbol, v_display_name, v_exchange, v_note,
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
            set security_id = v_security_id,
                symbol = v_symbol,
                display_name = v_display_name,
                exchange = v_exchange,
                note = v_note,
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
$apply_watchlist_mutation$;

revoke all on function public.apply_watchlist_mutation(uuid, text, jsonb, bigint) from public, anon;
grant execute on function public.apply_watchlist_mutation(uuid, text, jsonb, bigint) to authenticated;
),
    add constraint watchlist_security_id_matches_symbol
        check (security_id = exchange || ':' || btrim(symbol)),
    add constraint watchlist_display_name_length
        check (display_name ~ '[^[:space:]]' and public.watchlist_utf16_length(display_name) <= 80),
    add constraint watchlist_note_length
        check (public.watchlist_utf16_length(note) <= 2000);

-- Keep the authenticated SELECT path and RLS policy. Remove direct write
-- privileges; SECURITY DEFINER apply_watchlist_mutation remains the write API.
revoke insert, update on public.watchlist_entries from public, anon, authenticated;
grant select on public.watchlist_entries to authenticated;

drop policy if exists watchlist_entries_insert_own on public.watchlist_entries;
drop policy if exists watchlist_entries_update_own on public.watchlist_entries;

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
as $apply_watchlist_mutation$
declare
    v_user_id uuid := auth.uid();
    v_entry_id uuid;
    v_existing public.watchlist_entries%rowtype;
    v_receipt public.watchlist_sync_operations%rowtype;
    v_hash text;
    v_revision bigint;
    v_result_entry jsonb;
    v_symbol text;
    v_security_id text;
    v_display_name text;
    v_exchange text;
    v_note text;
begin
    if v_user_id is null then
        raise exception 'authentication required' using errcode = '42501';
    end if;
    if p_operation_id is null or p_entry is null or jsonb_typeof(p_entry) <> 'object'
       or p_operation is null or p_operation not in ('UPSERT', 'DELETE') then
        raise exception 'invalid watchlist mutation';
    end if;

    v_entry_id := (p_entry ->> 'id')::uuid;
    if v_entry_id is null then
        raise exception 'entry id is required';
    end if;

    v_symbol := p_entry ->> 'symbol';
    v_security_id := p_entry ->> 'security_id';
    v_display_name := p_entry ->> 'display_name';
    v_exchange := p_entry ->> 'exchange';
    v_note := coalesce(p_entry ->> 'note', '');

    if v_symbol is null or btrim(v_symbol) !~ '^[0-9]{6}$'
       or v_exchange is null or v_exchange not in ('SSE', 'SZSE', 'BSE')
       or v_security_id is null
       or v_security_id is distinct from (v_exchange || ':' || btrim(v_symbol))
       or v_display_name is null
       or v_display_name !~ '[^[:space:]]'
       or public.watchlist_utf16_length(v_display_name) > 80
       or public.watchlist_utf16_length(v_note) > 2000 then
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
            v_entry_id, v_user_id, v_security_id,
            v_symbol, v_display_name, v_exchange, v_note,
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
            set security_id = v_security_id,
                symbol = v_symbol,
                display_name = v_display_name,
                exchange = v_exchange,
                note = v_note,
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
$apply_watchlist_mutation$;

revoke all on function public.apply_watchlist_mutation(uuid, text, jsonb, bigint) from public, anon;
grant execute on function public.apply_watchlist_mutation(uuid, text, jsonb, bigint) to authenticated;
