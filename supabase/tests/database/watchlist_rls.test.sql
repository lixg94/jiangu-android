begin;
select plan(7);

set local role authenticated;
select set_config('request.jwt.claims', '{"sub":"00000000-0000-0000-0000-0000000000a1","role":"authenticated"}', true);

insert into public.watchlist_entries (id, security_id, symbol, display_name, exchange)
values ('10000000-0000-0000-0000-000000000001', 'SSE:600000', '600000', '浦发银行', 'SSE');

select is(
    (select count(*)::int from public.watchlist_entries),
    1,
    'user A can read own inserted watchlist entry'
);

select is(
    (select count(*)::int from public.watchlist_entries where user_id = '00000000-0000-0000-0000-0000000000a1'),
    1,
    'user A owns the inserted row'
);

select set_config('request.jwt.claims', '{"sub":"00000000-0000-0000-0000-0000000000b2","role":"authenticated"}', true);

select is(
    (select count(*)::int from public.watchlist_entries),
    0,
    'user B cannot read user A rows'
);

update public.watchlist_entries
set note = 'unauthorized edit'
where id = '10000000-0000-0000-0000-000000000001';

select is(
    (select count(*)::int from public.watchlist_entries),
    0,
    'user B cannot update user A rows'
);

insert into public.watchlist_entries (id, security_id, symbol, display_name, exchange)
values ('20000000-0000-0000-0000-000000000002', 'SZSE:000001', '000001', '平安银行', 'SZSE');

select is(
    (select count(*)::int from public.watchlist_entries),
    1,
    'user B can insert and read own row'
);

select is(
    (select count(*)::int from public.watchlist_entries where user_id = '00000000-0000-0000-0000-0000000000b2'),
    1,
    'user B row is owned by user B'
);

delete from public.watchlist_entries
where id = '10000000-0000-0000-0000-000000000001';

select is(
    (select count(*)::int from public.watchlist_entries),
    1,
    'user B cannot delete user A rows'
);

select * from finish();
rollback;
