-- Plant Buddy: Growth Timeline & Photo Check-In Migration
-- Run this idempotent script in your Supabase SQL Editor.

-- 1. Extend public.plants with optional journal metadata & per-plant check-in rhythm.
ALTER TABLE public.plants
    ADD COLUMN IF NOT EXISTS description text NOT NULL DEFAULT '';

ALTER TABLE public.plants
    ADD COLUMN IF NOT EXISTS photo_interval_days integer NOT NULL DEFAULT 4;

ALTER TABLE public.plants
    ADD COLUMN IF NOT EXISTS next_photo_time_millis bigint NOT NULL DEFAULT 0;

-- 2. Create public.plant_photos for historical growth snapshots (never overwrites old photos).
CREATE TABLE IF NOT EXISTS public.plant_photos (
    id text PRIMARY KEY,
    plant_id uuid NOT NULL REFERENCES public.plants(id) ON DELETE CASCADE,
    user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    image_uri text NOT NULL,
    caption text NOT NULL DEFAULT '',
    taken_at_millis bigint NOT NULL
);

-- 3. Index for fast chronological timeline loading per user and plant.
CREATE INDEX IF NOT EXISTS idx_plant_photos_user_plant_taken_at
    ON public.plant_photos (user_id, plant_id, taken_at_millis);

-- 4. Enable Row Level Security (RLS) strictly scoped to the owning user.
ALTER TABLE public.plant_photos ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "Users can view their own plant photos" ON public.plant_photos;
CREATE POLICY "Users can view their own plant photos"
    ON public.plant_photos
    FOR SELECT
    USING (auth.uid() = user_id);

DROP POLICY IF EXISTS "Users can insert their own plant photos" ON public.plant_photos;
CREATE POLICY "Users can insert their own plant photos"
    ON public.plant_photos
    FOR INSERT
    WITH CHECK (auth.uid() = user_id);

DROP POLICY IF EXISTS "Users can update their own plant photos" ON public.plant_photos;
CREATE POLICY "Users can update their own plant photos"
    ON public.plant_photos
    FOR UPDATE
    USING (auth.uid() = user_id)
    WITH CHECK (auth.uid() = user_id);

DROP POLICY IF EXISTS "Users can delete their own plant photos" ON public.plant_photos;
CREATE POLICY "Users can delete their own plant photos"
    ON public.plant_photos
    FOR DELETE
    USING (auth.uid() = user_id);
