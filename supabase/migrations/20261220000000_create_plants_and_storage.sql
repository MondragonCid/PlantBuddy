-- PlantBuddy Supabase Schema: PostgreSQL plants table + private plant-photos Storage bucket
-- Run this once in Supabase Dashboard -> SQL Editor -> New query -> Run.

-- 1. Plants table
create table if not exists public.plants (
    id uuid primary key,
    user_id uuid not null references auth.users(id) on delete cascade,
    name text not null,
    image_uri text not null default '',
    next_watering_time_millis bigint not null,
    interval_minutes integer not null check (interval_minutes > 0),
    last_watered_time_millis bigint,
    previous_deadline_millis bigint,
    created_at timestamptz not null default now()
);

create index if not exists idx_plants_user_id on public.plants(user_id);

-- 2. Enable Row Level Security on plants
alter table public.plants enable row level security;

drop policy if exists "Users can view their own plants" on public.plants;
create policy "Users can view their own plants"
    on public.plants for select
    to authenticated
    using (auth.uid() = user_id);

drop policy if exists "Users can insert their own plants" on public.plants;
create policy "Users can insert their own plants"
    on public.plants for insert
    to authenticated
    with check (auth.uid() = user_id);

drop policy if exists "Users can update their own plants" on public.plants;
create policy "Users can update their own plants"
    on public.plants for update
    to authenticated
    using (auth.uid() = user_id)
    with check (auth.uid() = user_id);

drop policy if exists "Users can delete their own plants" on public.plants;
create policy "Users can delete their own plants"
    on public.plants for delete
    to authenticated
    using (auth.uid() = user_id);

-- 3. Private Storage bucket for plant photos
insert into storage.buckets (id, name, public)
values ('plant-photos', 'plant-photos', false)
on conflict (id) do nothing;

drop policy if exists "Users can view their own plant photos" on storage.objects;
create policy "Users can view their own plant photos"
    on storage.objects for select
    to authenticated
    using (
        bucket_id = 'plant-photos'
        and (storage.foldername(name))[1] = auth.uid()::text
    );

drop policy if exists "Users can upload their own plant photos" on storage.objects;
create policy "Users can upload their own plant photos"
    on storage.objects for insert
    to authenticated
    with check (
        bucket_id = 'plant-photos'
        and (storage.foldername(name))[1] = auth.uid()::text
    );

drop policy if exists "Users can update their own plant photos" on storage.objects;
create policy "Users can update their own plant photos"
    on storage.objects for update
    to authenticated
    using (
        bucket_id = 'plant-photos'
        and (storage.foldername(name))[1] = auth.uid()::text
    );

drop policy if exists "Users can delete their own plant photos" on storage.objects;
create policy "Users can delete their own plant photos"
    on storage.objects for delete
    to authenticated
    using (
        bucket_id = 'plant-photos'
        and (storage.foldername(name))[1] = auth.uid()::text
    );
