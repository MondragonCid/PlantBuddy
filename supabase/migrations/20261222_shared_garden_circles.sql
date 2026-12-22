-- Plant Buddy: Shared Garden Circles ("Life360 for Plants") Migration
-- Run this idempotent script in your Supabase SQL Editor AFTER 20261222_growth_timeline.sql.

-- 1. Core tables
CREATE TABLE IF NOT EXISTS public.garden_circles (
    id text PRIMARY KEY,
    name text NOT NULL,
    invite_code text NOT NULL UNIQUE,
    owner_user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    created_at_millis bigint NOT NULL
);

CREATE TABLE IF NOT EXISTS public.garden_circle_members (
    circle_id text NOT NULL REFERENCES public.garden_circles(id) ON DELETE CASCADE,
    user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    display_name text NOT NULL,
    role text NOT NULL DEFAULT 'member' CHECK (role IN ('owner', 'member')),
    joined_at_millis bigint NOT NULL,
    PRIMARY KEY (circle_id, user_id)
);

CREATE TABLE IF NOT EXISTS public.garden_circle_plants (
    circle_id text NOT NULL REFERENCES public.garden_circles(id) ON DELETE CASCADE,
    plant_id text NOT NULL REFERENCES public.plants(id) ON DELETE CASCADE,
    owner_user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    shared_at_millis bigint NOT NULL,
    PRIMARY KEY (circle_id, plant_id)
);

CREATE INDEX IF NOT EXISTS idx_garden_circles_invite_code
    ON public.garden_circles (upper(invite_code));

CREATE INDEX IF NOT EXISTS idx_garden_circle_members_user_id
    ON public.garden_circle_members (user_id);

CREATE INDEX IF NOT EXISTS idx_garden_circle_plants_circle_id
    ON public.garden_circle_plants (circle_id);

CREATE INDEX IF NOT EXISTS idx_garden_circle_plants_plant_id
    ON public.garden_circle_plants (plant_id);

-- 2. SECURITY DEFINER helpers (prevents Postgres RLS infinite recursion / 42P17)
CREATE OR REPLACE FUNCTION public.is_garden_circle_member(target_circle_id text)
RETURNS boolean
LANGUAGE sql
SECURITY DEFINER
STABLE
SET search_path = public
AS $$
    SELECT EXISTS (
        SELECT 1
        FROM public.garden_circle_members m
        WHERE m.circle_id = target_circle_id
          AND m.user_id = auth.uid()
    );
$$;

CREATE OR REPLACE FUNCTION public.can_view_shared_plant(target_plant_id text)
RETURNS boolean
LANGUAGE sql
SECURITY DEFINER
STABLE
SET search_path = public
AS $$
    SELECT EXISTS (
        SELECT 1
        FROM public.garden_circle_plants cp
        JOIN public.garden_circle_members m
          ON m.circle_id = cp.circle_id
        WHERE cp.plant_id = target_plant_id
          AND m.user_id = auth.uid()
    );
$$;

CREATE OR REPLACE FUNCTION public.can_view_shared_storage_object(object_bucket text, object_name text)
RETURNS boolean
LANGUAGE sql
SECURITY DEFINER
STABLE
SET search_path = public
AS $$
    SELECT object_bucket = 'plant-photos'
       AND (
           EXISTS (
               SELECT 1
               FROM public.plants p
               WHERE p.image_uri = 'supabase-storage://plant-photos/' || object_name
                 AND (p.user_id = auth.uid() OR public.can_view_shared_plant(p.id))
           )
           OR EXISTS (
               SELECT 1
               FROM public.plant_photos pp
               WHERE pp.image_uri = 'supabase-storage://plant-photos/' || object_name
                 AND (pp.user_id = auth.uid() OR public.can_view_shared_plant(pp.plant_id))
           )
       );
$$;

REVOKE ALL ON FUNCTION public.is_garden_circle_member(text) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.can_view_shared_plant(text) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.can_view_shared_storage_object(text, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.is_garden_circle_member(text) TO authenticated;
GRANT EXECUTE ON FUNCTION public.can_view_shared_plant(text) TO authenticated;
GRANT EXECUTE ON FUNCTION public.can_view_shared_storage_object(text, text) TO authenticated;

-- 3. SECURITY DEFINER RPC functions for atomic Circle create / join / leave
CREATE OR REPLACE FUNCTION public.create_garden_circle(
    p_circle_id text,
    p_name text,
    p_invite_code text,
    p_display_name text,
    p_now_millis bigint
)
RETURNS SETOF public.garden_circles
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_user_id uuid := auth.uid();
    v_circle public.garden_circles%ROWTYPE;
BEGIN
    IF v_user_id IS NULL THEN
        RAISE EXCEPTION 'Authentication required';
    END IF;

    INSERT INTO public.garden_circles (id, name, invite_code, owner_user_id, created_at_millis)
    VALUES (
        trim(p_circle_id),
        left(trim(p_name), 50),
        upper(trim(p_invite_code)),
        v_user_id,
        p_now_millis
    )
    RETURNING * INTO v_circle;

    INSERT INTO public.garden_circle_members (circle_id, user_id, display_name, role, joined_at_millis)
    VALUES (
        v_circle.id,
        v_user_id,
        coalesce(nullif(left(trim(p_display_name), 30), ''), 'Gardener'),
        'owner',
        p_now_millis
    )
    ON CONFLICT (circle_id, user_id) DO NOTHING;

    RETURN NEXT v_circle;
END;
$$;

CREATE OR REPLACE FUNCTION public.join_garden_circle(
    p_invite_code text,
    p_display_name text,
    p_now_millis bigint
)
RETURNS SETOF public.garden_circles
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_user_id uuid := auth.uid();
    v_circle public.garden_circles%ROWTYPE;
BEGIN
    IF v_user_id IS NULL THEN
        RAISE EXCEPTION 'Authentication required';
    END IF;

    SELECT * INTO v_circle
    FROM public.garden_circles
    WHERE upper(invite_code) = upper(regexp_replace(trim(p_invite_code), '[^A-Za-z0-9]', '', 'g'))
    LIMIT 1;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Invalid invite code';
    END IF;

    INSERT INTO public.garden_circle_members (circle_id, user_id, display_name, role, joined_at_millis)
    VALUES (
        v_circle.id,
        v_user_id,
        coalesce(nullif(left(trim(p_display_name), 30), ''), 'Gardener'),
        CASE WHEN v_circle.owner_user_id = v_user_id THEN 'owner' ELSE 'member' END,
        p_now_millis
    )
    ON CONFLICT (circle_id, user_id) DO UPDATE
        SET display_name = excluded.display_name;

    RETURN NEXT v_circle;
END;
$$;

CREATE OR REPLACE FUNCTION public.leave_garden_circle(p_circle_id text)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_user_id uuid := auth.uid();
BEGIN
    IF v_user_id IS NULL THEN
        RAISE EXCEPTION 'Authentication required';
    END IF;

    DELETE FROM public.garden_circle_plants
    WHERE circle_id = p_circle_id
      AND owner_user_id = v_user_id;

    DELETE FROM public.garden_circle_members
    WHERE circle_id = p_circle_id
      AND user_id = v_user_id
      AND role <> 'owner';
END;
$$;

REVOKE ALL ON FUNCTION public.create_garden_circle(text, text, text, text, bigint) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.join_garden_circle(text, text, bigint) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.leave_garden_circle(text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.create_garden_circle(text, text, text, text, bigint) TO authenticated;
GRANT EXECUTE ON FUNCTION public.join_garden_circle(text, text, bigint) TO authenticated;
GRANT EXECUTE ON FUNCTION public.leave_garden_circle(text) TO authenticated;

-- 4. Enable RLS on new Circle tables
ALTER TABLE public.garden_circles ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.garden_circle_members ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.garden_circle_plants ENABLE ROW LEVEL SECURITY;

-- garden_circles policies
DROP POLICY IF EXISTS "Members can view their garden circles" ON public.garden_circles;
CREATE POLICY "Members can view their garden circles"
    ON public.garden_circles
    FOR SELECT
    USING (owner_user_id = auth.uid() OR public.is_garden_circle_member(id));

DROP POLICY IF EXISTS "Users can create garden circles" ON public.garden_circles;
CREATE POLICY "Users can create garden circles"
    ON public.garden_circles
    FOR INSERT
    WITH CHECK (owner_user_id = auth.uid());

DROP POLICY IF EXISTS "Owners can update their garden circles" ON public.garden_circles;
CREATE POLICY "Owners can update their garden circles"
    ON public.garden_circles
    FOR UPDATE
    USING (owner_user_id = auth.uid())
    WITH CHECK (owner_user_id = auth.uid());

DROP POLICY IF EXISTS "Owners can delete their garden circles" ON public.garden_circles;
CREATE POLICY "Owners can delete their garden circles"
    ON public.garden_circles
    FOR DELETE
    USING (owner_user_id = auth.uid());

-- garden_circle_members policies (uses SECURITY DEFINER helper to avoid recursion)
DROP POLICY IF EXISTS "Members can view circle membership" ON public.garden_circle_members;
CREATE POLICY "Members can view circle membership"
    ON public.garden_circle_members
    FOR SELECT
    USING (user_id = auth.uid() OR public.is_garden_circle_member(circle_id));

DROP POLICY IF EXISTS "Users can insert own membership" ON public.garden_circle_members;
CREATE POLICY "Users can insert own membership"
    ON public.garden_circle_members
    FOR INSERT
    WITH CHECK (user_id = auth.uid());

DROP POLICY IF EXISTS "Users can update own membership" ON public.garden_circle_members;
CREATE POLICY "Users can update own membership"
    ON public.garden_circle_members
    FOR UPDATE
    USING (user_id = auth.uid())
    WITH CHECK (user_id = auth.uid());

DROP POLICY IF EXISTS "Users can delete own membership" ON public.garden_circle_members;
CREATE POLICY "Users can delete own membership"
    ON public.garden_circle_members
    FOR DELETE
    USING (user_id = auth.uid());

-- garden_circle_plants policies
DROP POLICY IF EXISTS "Members can view shared circle plants" ON public.garden_circle_plants;
CREATE POLICY "Members can view shared circle plants"
    ON public.garden_circle_plants
    FOR SELECT
    USING (public.is_garden_circle_member(circle_id));

DROP POLICY IF EXISTS "Owners can share their own plants" ON public.garden_circle_plants;
CREATE POLICY "Owners can share their own plants"
    ON public.garden_circle_plants
    FOR INSERT
    WITH CHECK (
        owner_user_id = auth.uid()
        AND public.is_garden_circle_member(circle_id)
        AND EXISTS (
            SELECT 1
            FROM public.plants p
            WHERE p.id = plant_id
              AND p.user_id = auth.uid()
        )
    );

DROP POLICY IF EXISTS "Owners can unshare their own plants" ON public.garden_circle_plants;
CREATE POLICY "Owners can unshare their own plants"
    ON public.garden_circle_plants
    FOR DELETE
    USING (owner_user_id = auth.uid());

-- 5. Additive READ-ONLY cross-member policies (writes remain strictly owner-only)
DROP POLICY IF EXISTS "Circle members can view shared plants" ON public.plants;
CREATE POLICY "Circle members can view shared plants"
    ON public.plants
    FOR SELECT
    USING (public.can_view_shared_plant(id));

DROP POLICY IF EXISTS "Circle members can view shared plant photos" ON public.plant_photos;
CREATE POLICY "Circle members can view shared plant photos"
    ON public.plant_photos
    FOR SELECT
    USING (public.can_view_shared_plant(plant_id));

DROP POLICY IF EXISTS "Circle members can read shared plant photos" ON storage.objects;
CREATE POLICY "Circle members can read shared plant photos"
    ON storage.objects
    FOR SELECT
    TO authenticated
    USING (public.can_view_shared_storage_object(bucket_id, name));
