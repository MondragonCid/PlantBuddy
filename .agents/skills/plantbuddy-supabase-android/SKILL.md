---
name: plantbuddy-supabase-android
description: >-
  Technical runbook and pitfalls cheatsheet for PlantBuddy's Supabase backend
  (PostgreSQL migrations, RLS, Realtime WebSockets, private Storage), Kotlin/Ktor
  SDK 3.9.0 conventions, coroutine testing, and signed Release APK packaging.
  Use when modifying Supabase SQL migrations, data repositories, Realtime features,
  storage security, or building/signing a Release APK.
---

# PlantBuddy Supabase, Realtime & Release APK Runbook

## 1. PostgreSQL Schema & Migration Invariants
- **`public.plants.id` is `uuid`** (while `garden_circles.id`, `plant_photos.id`, and `garden_circle_messages.id` are `text`). Any foreign key or SQL helper referencing `public.plants(id)` **must** use `uuid` (`plant_id uuid REFERENCES public.plants(id)`), or Supabase throws `ERROR 42804`.
- **Non-Recursive RLS:** Put cross-table membership checks inside `SECURITY DEFINER` SQL helpers (`SET search_path = public`, `REVOKE ALL ... FROM PUBLIC`, `GRANT EXECUTE ... TO authenticated`), such as `public.is_garden_circle_member(text)` and `public.can_view_shared_plant(uuid)`, to avoid Postgres `42P17` recursion.
- **Idempotent Realtime Publication:** Wrap `ALTER PUBLICATION supabase_realtime ADD TABLE ...` in a `DO $$ IF NOT EXISTS (SELECT 1 FROM pg_publication_tables WHERE ...) THEN ... END IF; END $$;` guard so migrations can be re-run safely in Supabase SQL Editor.

## 2. Supabase Kotlin SDK (`3.9.0`) & Ktor (`3.6.3`) Rules
- **RPC Parameters:** `client.postgrest.rpc(function, parameters)` expects `kotlinx.serialization.json.JsonObject` (`buildJsonObject { put(...) }`), **not** a custom `@Serializable` data class.
- **Realtime WebSockets & SDK Level:** WebSockets require `ktor-client-okhttp` (not `ktor-client-android`), which transitively requires `compileSdk = release(37)` (`okhttp-android:5.5.1`). Keep `minSdk = 24` and `targetSdk = 36`.
- **Realtime Lifecycle & Filtering:**
  1. Register `channel.postgresChangeFlow<PostgresAction>(schema = "public") { table = ... }` **before** calling `channel.subscribe()`.
  2. Start collecting the flow before `channel.subscribe()`, and filter `circle_id` in Kotlin (RLS already filters server-side; avoiding server-side column filters prevents Postgres from dropping `DELETE` events that only include PK `id` in `oldRecord`).
  3. Deduplicate `Insert` events by message `id` so optimistic/own sends never render twice.
  4. In `finally` under `withContext(NonCancellable)`, call `channel.unsubscribe()` and `client.realtime.removeChannel(channel)`.
  5. Stop Realtime observers in `Activity.onStop()` and re-fetch + re-subscribe in `onResume()`.

## 3. Kotlin, Storage & Unit Test Invariants
- **Storage Paths (`SupabasePlantPhotoStorageSecurityTest`):** Private bucket `plant-photos` enforces flat single-segment paths `<userId>/<file>.jpg` (nested slashes are rejected). Deletes remain strictly owner-scoped.
- **Synchronized Cache Methods:** Use block bodies `{ return synchronized(lock) { ... } }` in thread-safe caches (`LocalPlantJournalCache`, `LocalGardenCircleCache`, `LocalCircleChatCache`); avoid expression-body `= synchronized(lock) { return ... }`.
- **Testing Infinite Realtime Flows:** Accept `realtimeScope: CoroutineScope = scope` on presenters observing Realtime flows so `runTest` unit tests pass `realtimeScope = backgroundScope` and avoid `UncompletedCoroutinesError`.

## 4. Signed Release APK Packaging (Only When User Requests)
1. Confirm `USE_SUPABASE=true` in `local.properties` and confirm `keystore/keystore.properties` is plain **ASCII without UTF-8 BOM** (PowerShell `Set-Content -Encoding UTF8` adds a BOM that breaks Java `Properties.load`).
2. Run `.\gradlew.bat testDebugUnitTest assembleRelease --no-daemon` (`BypassSandbox: true`).
3. Copy `app\build\outputs\apk\release\app-release.apk` to `release\PlantBuddy-v1.0.apk` and verify signing with `jarsigner -verify`.
