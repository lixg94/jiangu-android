-- Ensure pgTAP is available in the ephemeral local database before running assertions.
create extension if not exists pgtap with schema extensions;

begin;
select plan(38);

-- Seed real auth users as the migration/test owner before assuming authenticated.
insert into auth.users (id, aud, role, email, encrypted_password, email_confirmed_at, created_at, updated_at)
values
    ('00000000-0000-0000-0000-0000000000a1', 'authenticated', 'authenticated', 'rls-a@example.test', '', now(), now(), now()),
    ('00000000-0000-0000-0000-0000000000b2', 'authenticated', 'authenticated', 'rls-b@example.test', '', now(), now(), now());

-- Seed fixtures as the migration owner; authenticated clients must not write directly.
insert into public.watchlist_entries (id, user_id, security_id, symbol, display_name, exchange)
values
    ('10000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-0000000000a1', 'SSE:600000', '600000', '浦发银行', 'SSE'),
    ('20000000-0000-0000-0000-000000000002', '00000000-0000-0000-0000-0000000000b2', 'SZSE:000001', '000001', '平安银行', 'SZSE');

set local role authenticated;
select set_config('request.jwt.claims', '{"sub":"00000000-0000-0000-0000-0000000000a1","role":"authenticated"}', true);

select is(
    (select count(*)::int from public.watchlist_entries),
    1,
    'user A can read own seeded watchlist entry'
);

select is(
    (select count(*)::int from public.watchlist_entries where user_id = '00000000-0000-0000-0000-0000000000a1'),
    1,
    'user A owns the inserted row'
);

select throws_ok(
    $$insert into public.watchlist_entries (id, user_id, security_id, symbol, display_name, exchange)
      values ('30000000-0000-0000-0000-000000000003', '00000000-0000-0000-0000-0000000000b2', 'SSE:601000', '601000', '测试证券', 'SSE')$$,
    '42501',
    'permission denied for table watchlist_entries',
    'authenticated clients cannot insert directly, including rows claiming another owner'
);

select set_config('request.jwt.claims', '{"sub":"00000000-0000-0000-0000-0000000000b2","role":"authenticated"}', true);

select is(
    (select count(*)::int from public.watchlist_entries where user_id = '00000000-0000-0000-0000-0000000000a1'),
    0,
    'user B cannot read user A rows'
);

select throws_ok(
    $$update public.watchlist_entries set note = 'unauthorized edit'
      where id = '10000000-0000-0000-0000-000000000001'$$,
    '42501',
    'permission denied for table watchlist_entries',
    'authenticated clients cannot update rows directly'
);

select is(
    (select count(*)::int from public.watchlist_entries),
    1,
    'user B can read own seeded row'
);

select is(
    (select count(*)::int from public.watchlist_entries where user_id = '00000000-0000-0000-0000-0000000000b2'),
    1,
    'user B row is owned by user B'
);

select throws_ok(
    $$delete from public.watchlist_entries
      where id = '10000000-0000-0000-0000-000000000001'$$,
    '42501',
    'permission denied for table watchlist_entries',
    'clients cannot physically delete rows and bypass tombstone synchronization'
);


-- The authenticated role must not be able to bypass RPC validation.
select throws_ok(
    $$select * from public.apply_watchlist_mutation(
        '51000000-0000-0000-0000-000000000001', 'UPSERT',
        jsonb_build_object('id','41000000-0000-0000-0000-000000000001',
          'security_id','SSE:12345','symbol','12345','display_name','无效代码','exchange','SSE','note',''),
        null
    )$$,
    'P0001', 'invalid watchlist entry fields', 'RPC rejects a symbol that is not six digits'
);

select throws_ok(
    $$select * from public.apply_watchlist_mutation(
        '51000000-0000-0000-0000-000000000002', 'UPSERT',
        jsonb_build_object('id','41000000-0000-0000-0000-000000000002',
          'security_id','SZSE:600000','symbol','600000','display_name','标识不匹配','exchange','SSE','note',''),
        null
    )$$,
    'P0001', 'invalid watchlist entry fields', 'RPC rejects a security ID inconsistent with exchange and symbol'
);

select throws_ok(
    $$select * from public.apply_watchlist_mutation(
        '51000000-0000-0000-0000-000000000003', 'UPSERT',
        jsonb_build_object('id','41000000-0000-0000-0000-000000000003',
          'security_id','SSE:600002','symbol','600002','display_name',repeat('名',81),'exchange','SSE','note',''),
        null
    )$$,
    'P0001', 'invalid watchlist entry fields', 'RPC rejects a display name longer than 80 characters'
);

select throws_ok(
    $$select * from public.apply_watchlist_mutation(
        '51000000-0000-0000-0000-000000000004', 'UPSERT',
        jsonb_build_object('id','41000000-0000-0000-0000-000000000004',
          'security_id','SSE:600003','symbol','600003','display_name','有效名称','exchange','SSE','note',repeat('x',2001)),
        null
    )$$,
    'P0001', 'invalid watchlist entry fields', 'RPC rejects a note longer than 2000 characters'
);

select throws_ok(
    $$select * from public.apply_watchlist_mutation(
        '51000000-0000-0000-0000-000000000005', 'UPSERT',
        jsonb_build_object('id','41000000-0000-0000-0000-000000000005',
          'security_id','SSE:600006','symbol','600006','display_name',E'\t\t','exchange','SSE','note',''),
        null
    )$$,
    'P0001', 'invalid watchlist entry fields', 'RPC rejects a whitespace-only display name'
);

select throws_ok(
    $$select * from public.apply_watchlist_mutation(
        '51000000-0000-0000-0000-000000000006', 'UPSERT',
        jsonb_build_object('id','41000000-0000-0000-0000-000000000006',
          'security_id','SSE:600007','symbol','600007','display_name',repeat('😀',41),'exchange','SSE','note',''),
        null
    )$$,
    'P0001', 'invalid watchlist entry fields', 'RPC counts supplementary characters as two UTF-16 code units in names'
);

select throws_ok(
    $$select * from public.apply_watchlist_mutation(
        '51000000-0000-0000-0000-000000000007', 'UPSERT',
        jsonb_build_object('id','41000000-0000-0000-0000-000000000007',
          'security_id','SSE:600008','symbol','600008','display_name','有效名称','exchange','SSE','note',repeat('😀',1001)),
        null
    )$$,
    'P0001', 'invalid watchlist entry fields', 'RPC counts supplementary characters as two UTF-16 code units in notes'
);

-- Database constraints remain a second line of defense even outside the RPC.
reset role;
select throws_ok(
    $$insert into public.watchlist_entries (id,user_id,security_id,symbol,display_name,exchange)
      values ('61000000-0000-0000-0000-000000000001','00000000-0000-0000-0000-0000000000a1','SSE:12345','12345','无效代码','SSE')$$,
    '23514', null, 'table constraint rejects a symbol that is not six digits'
);
select throws_ok(
    $$insert into public.watchlist_entries (id,user_id,security_id,symbol,display_name,exchange)
      values ('61000000-0000-0000-0000-000000000002','00000000-0000-0000-0000-0000000000a1','SZSE:600000','600000','标识不匹配','SSE')$$,
    '23514', null, 'table constraint rejects a security ID inconsistent with exchange and symbol'
);
select throws_ok(
    $$insert into public.watchlist_entries (id,user_id,security_id,symbol,display_name,exchange)
      values ('61000000-0000-0000-0000-000000000003','00000000-0000-0000-0000-0000000000a1','SSE:600004','600004',repeat('名',81),'SSE')$$,
    '23514', null, 'table constraint rejects a display name longer than 80 characters'
);
select throws_ok(
    $$insert into public.watchlist_entries (id,user_id,security_id,symbol,display_name,exchange,note)
      values ('61000000-0000-0000-0000-000000000004','00000000-0000-0000-0000-0000000000a1','SSE:600005','600005','有效名称','SSE',repeat('x',2001))$$,
    '23514', null, 'table constraint rejects a note longer than 2000 characters'
);
select throws_ok(
    $$insert into public.watchlist_entries (id,user_id,security_id,symbol,display_name,exchange)
      values ('61000000-0000-0000-0000-000000000005','00000000-0000-0000-0000-0000000000a1','SSE:600009','600009',E'\t\t','SSE')$$,
    '23514', null, 'table constraint rejects a whitespace-only display name'
);
select throws_ok(
    $$insert into public.watchlist_entries (id,user_id,security_id,symbol,display_name,exchange)
      values ('61000000-0000-0000-0000-000000000006','00000000-0000-0000-0000-0000000000a1','SSE:600010','600010',repeat('😀',41),'SSE')$$,
    '23514', null, 'table constraint counts supplementary characters as two UTF-16 code units in names'
);
select throws_ok(
    $$insert into public.watchlist_entries (id,user_id,security_id,symbol,display_name,exchange,note)
      values ('61000000-0000-0000-0000-000000000007','00000000-0000-0000-0000-0000000000a1','SSE:600011','600011','有效名称','SSE',repeat('😀',1001))$$,
    '23514', null, 'table constraint counts supplementary characters as two UTF-16 code units in notes'
);
set local role authenticated;
select set_config('request.jwt.claims', '{"sub":"00000000-0000-0000-0000-0000000000a1","role":"authenticated"}', true);

-- Exercise the atomic RPC as user A: create, retry, compare-and-set, tombstone.
select set_config('request.jwt.claims', '{"sub":"00000000-0000-0000-0000-0000000000a1","role":"authenticated"}', true);

select is(
    (select outcome from public.apply_watchlist_mutation(
        '50000000-0000-0000-0000-000000000005',
        'UPSERT',
        '{"id":"40000000-0000-0000-0000-000000000004","security_id":"SSE:600001","symbol":"600001","display_name":"邯郸钢铁","exchange":"SSE","note":"初始备注","sort_order":0}'::jsonb,
        null
    )),
    'applied',
    'RPC creates an entry and records its operation receipt atomically'
);

select is(
    (select result_revision from public.apply_watchlist_mutation(
        '50000000-0000-0000-0000-000000000005',
        'UPSERT',
        '{"id":"40000000-0000-0000-0000-000000000004","security_id":"SSE:600001","symbol":"600001","display_name":"邯郸钢铁","exchange":"SSE","note":"初始备注","sort_order":0}'::jsonb,
        null
    )),
    1::bigint,
    'retrying the same operation ID returns the original revision'
);

select ok(
    (select current_entry ?& array[
        'id', 'user_id', 'security_id', 'symbol', 'display_name', 'exchange',
        'note', 'sort_order', 'created_at', 'updated_at', 'deleted_at', 'revision'
    ] and (select count(*) from jsonb_object_keys(current_entry)) = 12
     from public.apply_watchlist_mutation(
        '50000000-0000-0000-0000-000000000005',
        'UPSERT',
        '{"id":"40000000-0000-0000-0000-000000000004","security_id":"SSE:600001","symbol":"600001","display_name":"邯郸钢铁","exchange":"SSE","note":"初始备注","sort_order":0}'::jsonb,
        null
    )),
    'applied RPC response exposes exactly the stable wire fields'
);

select throws_ok(
    $$select * from public.apply_watchlist_mutation(
        '50000000-0000-0000-0000-000000000005',
        'UPSERT',
        '{"id":"40000000-0000-0000-0000-000000000004","security_id":"SSE:600001","symbol":"600001","display_name":"邯郸钢铁","exchange":"SSE","note":"changed payload","sort_order":0}'::jsonb,
        null
    )$$,
    'P0001',
    'operation id reused with different payload',
    'reusing an operation ID with a different payload is rejected'
);

select is(
    (select outcome from public.apply_watchlist_mutation(
        '50000000-0000-0000-0000-000000000006',
        'UPSERT',
        '{"id":"40000000-0000-0000-0000-000000000004","security_id":"SSE:600001","symbol":"600001","display_name":"邯郸钢铁","exchange":"SSE","note":"stale write","sort_order":0}'::jsonb,
        0
    )),
    'conflict',
    'stale base revision returns conflict without overwriting'
);

select ok(
    (select current_entry ?& array[
        'id', 'user_id', 'security_id', 'symbol', 'display_name', 'exchange',
        'note', 'sort_order', 'created_at', 'updated_at', 'deleted_at', 'revision'
    ] and (select count(*) from jsonb_object_keys(current_entry)) = 12
     from public.apply_watchlist_mutation(
        '50000000-0000-0000-0000-000000000006',
        'UPSERT',
        '{"id":"40000000-0000-0000-0000-000000000004","security_id":"SSE:600001","symbol":"600001","display_name":"邯郸钢铁","exchange":"SSE","note":"stale write","sort_order":0}'::jsonb,
        0
    )),
    'conflict RPC response exposes exactly the stable wire fields'
);

select is(
    (select result_revision from public.apply_watchlist_mutation(
        '50000000-0000-0000-0000-000000000007',
        'UPSERT',
        '{"id":"40000000-0000-0000-0000-000000000004","security_id":"SSE:600001","symbol":"600001","display_name":"邯郸钢铁","exchange":"SSE","note":"updated","sort_order":0}'::jsonb,
        1
    )),
    2::bigint,
    'compare-and-set update advances revision'
);

select is(
    (select result_revision from public.apply_watchlist_mutation(
        '50000000-0000-0000-0000-000000000008',
        'DELETE',
        '{"id":"40000000-0000-0000-0000-000000000004","security_id":"SSE:600001","symbol":"600001","display_name":"邯郸钢铁","exchange":"SSE","note":"updated","sort_order":0}'::jsonb,
        2
    )),
    3::bigint,
    'delete mutation records a new revision'
);

select ok(
    (select deleted_at is not null from public.watchlist_entries
     where id = '40000000-0000-0000-0000-000000000004'),
    'delete is stored as a tombstone, not a physical delete'
);

select set_config('request.jwt.claims', '{"sub":"00000000-0000-0000-0000-0000000000b2","role":"authenticated"}', true);

select is(
    (select outcome from public.apply_watchlist_mutation(
        '50000000-0000-0000-0000-000000000009',
        'UPSERT',
        '{"id":"40000000-0000-0000-0000-000000000004","security_id":"SSE:600001","symbol":"600001","display_name":"邯郸钢铁","exchange":"SSE","note":"cross-user","sort_order":0}'::jsonb,
        3
    )),
    'conflict',
    'user B cannot mutate user A entry through the security-definer RPC'
);


-- The private change feed exposes only this user's ordered changes.
select set_config('request.jwt.claims', '{"sub":"00000000-0000-0000-0000-0000000000a1","role":"authenticated"}', true);

select is(
    (select count(*)::int from public.pull_watchlist_changes(0, 500)),
    4,
    'user A receives every committed own change, including the initial row and tombstone revisions'
);

select is(
    (select count(*)::int from public.pull_watchlist_changes(0, 2)),
    2,
    'change feed respects the requested page size'
);

select is(
    (select count(*)::int from public.pull_watchlist_changes(
        (select max(change_id) from public.pull_watchlist_changes(0, 2)),
        2
    )),
    2,
    'change feed resumes strictly after the last returned change ID'
);

select ok(
    (select (entry ->> 'deleted_at') is not null
     from public.pull_watchlist_changes(0, 500)
     where entry_id = '40000000-0000-0000-0000-000000000004'
     order by change_id desc
     limit 1),
    'change feed retains the latest deleted-entry tombstone snapshot'
);

select set_config('request.jwt.claims', '{"sub":"00000000-0000-0000-0000-0000000000b2","role":"authenticated"}', true);

select throws_ok(
    $$select * from public.watchlist_change_log$$,
    '42501',
    'permission denied for table watchlist_change_log',
    'authenticated clients cannot read the private change log directly'
);

select is(
    (select count(*)::int from public.pull_watchlist_changes(0, 500)),
    1,
    'user B change feed contains only user B changes'
);

select * from finish();
rollback;
