-- PlantBuddy Row-Level Security (RLS) & Validation Constraints
-- Run in Supabase Dashboard -> SQL Editor -> New query -> Run.
-- Safe to run repeatedly (idempotent).

-- 1. Enforce server-side data integrity bounds matching app validation
alter table public.plants
    drop constraint if exists plants_name_length_check;
alter table public.plants
    add constraint plants_name_length_check
    check (char_length(trim(name)) between 1 and 80);

alter table public.plants
    drop constraint if exists plants_interval_minutes_range_check;
alter table public.plants
    add constraint plants_interval_minutes_range_check
    check (interval_minutes between 1 and 525600);

-- 2. Enable RLS and isolate rows strictly to the authenticated owner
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

-- 3. Private Storage bucket with 2 MB JPEG upload limit
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('plant-photos', 'plant-photos', false, 2097152, array['image/jpeg'])
on conflict (id) do update
set public = false,
    file_size_limit = 2097152,
    allowed_mime_types = array['image/jpeg'];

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
    )
    with check (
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
