-- Plant Buddy: Shared Garden Circle Real-Time Group Chat Migration
-- Run this idempotent script in Supabase Dashboard -> SQL Editor AFTER 20261222_shared_garden_circles.sql.

-- 1. Circle chat messages table
CREATE TABLE IF NOT EXISTS public.garden_circle_messages (
    id text PRIMARY KEY,
    circle_id text NOT NULL REFERENCES public.garden_circles(id) ON DELETE CASCADE,
    sender_user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    sender_display_name text NOT NULL,
    body text NOT NULL CHECK (char_length(trim(body)) BETWEEN 1 AND 500),
    plant_id uuid NULL REFERENCES public.plants(id) ON DELETE SET NULL,
    plant_name text NOT NULL DEFAULT '',
    created_at_millis bigint NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_circle_messages_circle_created
    ON public.garden_circle_messages (circle_id, created_at_millis);

-- 2. Enable Row Level Security scoped strictly to Circle members
ALTER TABLE public.garden_circle_messages ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "Circle members can read circle messages" ON public.garden_circle_messages;
CREATE POLICY "Circle members can read circle messages"
    ON public.garden_circle_messages
    FOR SELECT
    TO authenticated
    USING (public.is_garden_circle_member(circle_id));

DROP POLICY IF EXISTS "Circle members can send circle messages" ON public.garden_circle_messages;
CREATE POLICY "Circle members can send circle messages"
    ON public.garden_circle_messages
    FOR INSERT
    TO authenticated
    WITH CHECK (
        sender_user_id = auth.uid()
        AND public.is_garden_circle_member(circle_id)
    );

DROP POLICY IF EXISTS "Senders can delete their own circle messages" ON public.garden_circle_messages;
CREATE POLICY "Senders can delete their own circle messages"
    ON public.garden_circle_messages
    FOR DELETE
    TO authenticated
    USING (sender_user_id = auth.uid());

-- 3. Enable Supabase Realtime Postgres Changes idempotently
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_publication_tables
        WHERE pubname = 'supabase_realtime'
          AND schemaname = 'public'
          AND tablename = 'garden_circle_messages'
    ) THEN
        ALTER PUBLICATION supabase_realtime ADD TABLE public.garden_circle_messages;
    END IF;
END
$$;
