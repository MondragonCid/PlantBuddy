-- PlantBuddy: Soil-First Care migration
-- Adds an idempotent soil_preference column to public.plants so every plant
-- carries its botanical soil dryness target ('moist', 'top_dry', 'bone_dry').
-- Existing plants default safely to 'top_dry' (Top 2 inches dry).

ALTER TABLE public.plants
    ADD COLUMN IF NOT EXISTS soil_preference text NOT NULL DEFAULT 'top_dry';
