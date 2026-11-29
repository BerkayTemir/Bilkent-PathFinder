-- Run in the existing project's SQL Editor as database administrator.
-- Does not replace existing authentication, friendship tables or RPCs.
begin;

create table if not exists public.pathfinder_courses (
    id bigint generated always as identity primary key,
    user_id uuid not null default auth.uid() references auth.users(id) on delete cascade,
    name text not null check (char_length(btrim(name)) between 1 and 100),
    day_of_week smallint not null check (day_of_week between 1 and 7),
    start_time time not null,
    end_time time not null,
    location text not null check (char_length(btrim(location)) between 1 and 100),
    check (start_time < end_time and end_time < time '24:00:00'),
    check (extract(second from start_time) = 0 and extract(second from end_time) = 0),
    unique (user_id, name, day_of_week, start_time, end_time, location)
);
create index if not exists pathfinder_courses_user_day_idx
    on public.pathfinder_courses(user_id, day_of_week, start_time);

alter table public.pathfinder_courses enable row level security;
revoke all on public.pathfinder_courses from public, anon, authenticated;
grant select, insert, delete on public.pathfinder_courses to authenticated;
-- No cross-account reads or edits, even with a hand-crafted REST request.
drop policy if exists pathfinder_course_read on public.pathfinder_courses;
create policy pathfinder_course_read on public.pathfinder_courses for select to authenticated
    using (user_id = (select auth.uid()));
drop policy if exists pathfinder_course_insert on public.pathfinder_courses;
create policy pathfinder_course_insert on public.pathfinder_courses for insert to authenticated
    with check (user_id = (select auth.uid()));
drop policy if exists pathfinder_course_delete on public.pathfinder_courses;
create policy pathfinder_course_delete on public.pathfinder_courses for delete to authenticated
    using (user_id = (select auth.uid()));

create schema if not exists pathfinder_private;
revoke all on schema pathfinder_private from public, anon, authenticated;

-- Match the deployed list_friends() definition directly using accepted
-- friendships and the authenticated user's UUID. No username-to-ID guessing.
create or replace function pathfinder_private.friend_identities()
returns table(username text, friend_id uuid)
language sql stable security invoker set search_path = '' as $$
    select distinct p.username::text, p.id
    from public.friend_requests fr
    join public.profiles p on p.id = case
        when fr.sender_id = auth.uid() then fr.receiver_id
        else fr.sender_id
    end
    where auth.uid() is not null
      and fr.status = 'accepted'
      and (fr.sender_id = auth.uid() or fr.receiver_id = auth.uid())
      and p.id <> auth.uid();
$$;
revoke all on function pathfinder_private.friend_identities() from public, anon, authenticated;

-- Only the accepted friend list determines access. No user ID is accepted from
-- the client. Only availability and countdown are returned; course names,
-- locations and timetable rows are not shared.
create or replace function public.pathfinder_friend_statuses()
returns table(username text, available boolean, minutes_until_next bigint, note text)
language sql stable security definer set search_path = '' as $$
    with clock as (
        select now() at time zone 'Europe/Istanbul' as local_now
    ), friends as (
        select distinct f.username, f.friend_id
        from pathfinder_private.friend_identities() f
        where auth.uid() is not null
    )
    select f.username,
           case when f.friend_id is null or f.friend_id = auth.uid() or stats.total = 0
                then null::boolean else not stats.in_class end,
           case when f.friend_id is null or f.friend_id = auth.uid()
                then null::bigint else stats.minutes end,
           case when f.friend_id is null or f.friend_id = auth.uid() then 'Status not configured'
                when stats.total = 0 then 'No schedule shared' else '' end
    from friends f
    cross join clock t
    cross join lateral (
        select count(*) as total,
               coalesce(bool_or(c.day_of_week = extract(isodow from t.local_now)::int
                   and c.start_time <= t.local_now::time and t.local_now::time < c.end_time), false) as in_class,
               ceil(extract(epoch from (min(case when x.start_at <= t.local_now
                   then x.start_at + interval '7 days' else x.start_at end) - t.local_now))/60)::bigint as minutes
        from public.pathfinder_courses c
        cross join lateral (
            select (t.local_now::date + ((c.day_of_week - extract(isodow from t.local_now)::int + 7) % 7))
                   + c.start_time as start_at
        ) x
        where c.user_id = f.friend_id and f.friend_id <> auth.uid()
    ) stats
    order by f.username;
$$;
revoke all on function public.pathfinder_friend_statuses() from public, anon, authenticated;
grant execute on function public.pathfinder_friend_statuses() to authenticated;
notify pgrst, 'reload schema';
commit;
