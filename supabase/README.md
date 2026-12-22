# Supabase Setup Guide

Run these scripts in the **Supabase Dashboard → SQL Editor → New query → Run**.

## 1. Check what is already set up
Paste and run [`verify_setup.sql`](verify_setup.sql) first. It is **read-only** and changes nothing.

Every row should show `ok = true`.

## 2. Run any missing scripts in order
If any row is `false`, run the script with that number **plus every script after it**, in this exact order:

1. [`migrations/20261220000000_create_plants_and_storage.sql`](migrations/20261220000000_create_plants_and_storage.sql) — `plants` table + `plant-photos` storage bucket
2. [`rls_policies.sql`](rls_policies.sql) — Row-Level Security policies, validation rules, and 2 MB JPEG upload limit
3. [`migrations/20261222_growth_timeline.sql`](migrations/20261222_growth_timeline.sql) — plant journal columns (`description`, `photo_interval_days`, `next_photo_time_millis`) + `plant_photos` table
4. [`migrations/20261222_shared_garden_circles.sql`](migrations/20261222_shared_garden_circles.sql) — `garden_circles`, `garden_circle_members`, `garden_circle_plants`, RPC functions, and RLS policies
5. [`migrations/20261223_circle_group_chat.sql`](migrations/20261223_circle_group_chat.sql) — `garden_circle_messages` table, RLS policies, and Realtime publication

Re-run [`verify_setup.sql`](verify_setup.sql) afterwards to confirm every row is `true`.

## Safety
- All 5 scripts are **safe to re-run** (idempotent: `IF NOT EXISTS`, `DROP POLICY IF EXISTS`, `CREATE OR REPLACE`, `ON CONFLICT`).
- They **never drop tables or delete existing user data**.

## Note on group chat (script 5)
If script 5 (`20261223_circle_group_chat.sql`) has not been run yet, the app falls back to local device storage (`LocalCircleChatCache`). Chat will appear to work only offline on each individual phone, and friends will not see each other's messages.
