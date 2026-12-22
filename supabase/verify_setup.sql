-- PlantBuddy: READ-ONLY setup check. Changes nothing.
-- Supabase Dashboard -> SQL Editor -> paste -> Run. Every row should show ok = true.
-- If a row is false, run the script with that number (see supabase/README.md), then re-run this check.
select item, ok from (values
  ('1 plants table',                               to_regclass('public.plants') is not null),
  ('1 plant-photos storage bucket',                exists (select 1 from storage.buckets where id = 'plant-photos')),
  ('2 plants name length rule (rls_policies)',     exists (select 1 from pg_constraint where conname = 'plants_name_length_check')),
  ('3 plants.description column (growth timeline)',exists (select 1 from information_schema.columns where table_schema = 'public' and table_name = 'plants' and column_name = 'description')),
  ('3 plant_photos table (growth timeline)',       to_regclass('public.plant_photos') is not null),
  ('4 garden_circles table',                       to_regclass('public.garden_circles') is not null),
  ('4 garden_circle_members table',                to_regclass('public.garden_circle_members') is not null),
  ('4 garden_circle_plants table',                 to_regclass('public.garden_circle_plants') is not null),
  ('4 join_garden_circle function',                exists (select 1 from pg_proc p join pg_namespace n on n.oid = p.pronamespace where n.nspname = 'public' and p.proname = 'join_garden_circle')),
  ('5 garden_circle_messages table (group chat)',  to_regclass('public.garden_circle_messages') is not null),
  ('5 group chat realtime enabled',                exists (select 1 from pg_publication_tables where pubname = 'supabase_realtime' and schemaname = 'public' and tablename = 'garden_circle_messages'))
) as t(item, ok)
order by item;
