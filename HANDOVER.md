# Plant Buddy — Chat Handover

> Last updated: 2026-12-22 (added §2.D Release v1.0). Detailed guides: [docs/LOGO_IMPLEMENTATION.md](docs/LOGO_IMPLEMENTATION.md), [docs/RELEASING.md](docs/RELEASING.md), [supabase/README.md](supabase/README.md).

## 1. Project Overview
- **Workspace:** `e:\PlantBuddyApplication`
- **App:** **Plant Buddy** (`com.system.plantbuddy`), Android app built with **Kotlin**, **XML layouts**, **Material 3**, and **Gradle (Kotlin DSL)** (`minSdk = 24`, `targetSdk = 36`, Java 11).
- **Architecture:** MVP (Contract / Presenter / Activity) per feature (`login`, `signup`, `dashboard`, `addplant`, `plantdetail`, `circles`) + pure-Kotlin domain helpers (`PlantIntervalValidator`, `WateringTimeFormatter`, `GrowthTimelineFormatter`).
- **Backend & Storage:** Supabase (`SupabaseAuthRepository`, `SupabasePlantRepository`, `SupabasePlantJournalRepository`, `SupabasePlantPhotoStorage`) with automatic `LocalPlantJournalCache` fallback if the Growth Timeline SQL migration hasn't been executed yet. Per commit `8b69443`, Google & Facebook login were removed.

---

## 2. Completed Milestones

### A. Calm Botanical Minimal UI Redesign
- Updated palette (`colors.xml`), themes (`themes.xml`, `values-night/themes.xml`), vector icons, and layouts across Login, Sign Up, Dashboard, Add Plant, and Plant Detail.

### B. Organic Botanical Growth Timeline & Photo Check-In
- **SQL Migration:** `supabase/migrations/20261222_growth_timeline.sql` (idempotent; adds `description`, `photo_interval_days`, `next_photo_time_millis` to `public.plants` and creates RLS-protected `public.plant_photos`).
- **Domain Layer:** `GrowthTimelineFormatter.kt` (Day 1..N milestones, newest-first annotation, origin backfill, check-in status, sanitization, `0..365` day validation).
- **Data & Storage:** `Plant.kt` extended with defaults, `PlantPhoto.kt`, `PlantJournalRepository.kt`, `LocalPlantJournalCache.kt`, `PlantPhotoDto.kt`, `SupabasePlantJournalRepository.kt`, `LegacyPlantDto` fallback in `SupabasePlantRepository.kt`, flat-path `<userId>/<plantId>_<photoId>.jpg` uploads in `SupabasePlantPhotoStorage.kt`.
- **Notifications & Camera:** `PhotoReminderScheduler.kt`, `PhotoReminderReceiver.kt`, `WateringBootReceiver.kt` rescheduling, `res/xml/file_paths.xml`, `FileProvider` in `AndroidManifest.xml` (no `android.permission.CAMERA` declared).
- **Organic Botanical Field Journal / Herbarium UI:** editorial typography; Dashboard `My Plants` + `Timelines` capsule switcher with due-count badge; Herbarium Diptych specimen cards; reusable `PhotoCheckInSheetController.kt` + `dialog_photo_check_in.xml` + `dialog_photo_viewer.xml`; Add Plant photo pills + check-in rhythm chips (`2d`, `4d` default, `7d`, `14d`, `Off`); Plant Detail field notes, rhythm chips, vine timeline (`TimelineSnapshotAdapter`), lightbox, snapshot deletion.
- **Verification (at the time):** `.\gradlew.bat testDebugUnitTest assembleDebug --no-daemon` — BUILD SUCCESSFUL, 60/60 unit tests passing.

### C. Logo / Branding (2026-12-22) — committed in `8b69443`
- **Source logo:** `tools/brand/plantbuddy_logo_source.webp` (1024×1024 RGBA, transparent; two leaves + "PlantBuddy" wordmark).
- **Generated asset:** `res/drawable-nodpi/ic_plantbuddy_mark.png` (512px, leaf mark only — wordmark is dark green and would vanish on the dark login gradient).
- **Launcher icon:**
  - Adaptive (API 26+): `mipmap-anydpi-v26/ic_launcher.xml` + `ic_launcher_round.xml` → background `@color/ic_launcher_background` (#FFFFFF), foreground + monochrome `@drawable/ic_launcher_foreground` (new `<inset>` 27dp of the mark).
  - Legacy (API 24–25): regenerated `mipmap-{mdpi..xxxhdpi}/ic_launcher.webp` / `ic_launcher_round.webp` (white rounded square / circle).
- **Landing page (login landing mode, `activity_login.xml`):** `flLogoBadge` 88dp white badge (`bg_logo_badge.xml`: `@color/logo_badge_bg`, 1dp `auth_logo_badge_border` stroke, 24dp corners, elevation 6dp); `ivLogo` 64dp → `@drawable/ic_plantbuddy_mark`.
- **Dashboard header (`activity_dashboard.xml`):** new `ivHeaderLogo` (48dp) left of `tvHeader`/`tvHeaderSubtitle` (those now start-to-end of the logo, 12dp margin).
- **Other:** `colors.xml` + `ic_launcher_background`, `logo_badge_bg`; `strings.xml` `content_desc_logo` = "PlantBuddy logo"; deleted placeholder `drawable/ic_brand_logo.xml` (no references remain).
- **Regenerate assets:** `python tools/gen_logo.py` (Pillow only). Writes the mark PNG, all legacy mipmaps, and `tools/brand/preview_launcher.png`.
- **Verification:** `.\gradlew.bat :app:assembleDebug --offline -q` → exit 0. Not yet checked visually on a device/emulator.

### D. Release v1.0 (sideload APK for friends, 2026-12-22)
- **Fixed failing unit test (`CircleChatPresenterTest`):** the test passed `realtimeScope = backgroundScope`, and `advanceUntilIdle()` in `kotlinx-coroutines-test` 1.11 skips `backgroundScope` work, so the realtime collector never processed emitted events. Added `runCurrent()` after `advanceUntilIdle()` at the three message/delete assertions. Root cause was test-only; `GardenCirclePresenter.kt` was unchanged.
- **Supabase setup helpers:** added read-only [`supabase/verify_setup.sql`](supabase/verify_setup.sql) and [`supabase/README.md`](supabase/README.md) documenting the exact run order of all 5 idempotent scripts (`plants` + storage → `rls_policies.sql` → growth timeline → garden circles → group chat).
- **Update safety & release docs:** added a version-bump reminder above `versionCode` in `app/build.gradle.kts` (kept `compileSdk = release(37)`), added one-command release builder [`tools/build_apk.ps1`](tools/build_apk.ps1), and added [`docs/RELEASING.md`](docs/RELEASING.md).
- **Signed APK:** `release/PlantBuddy-v1.0.apk` (copied from `app/build/outputs/apk/release/app-release.apk`; `release/` is gitignored).
- **Signing cert SHA-256:** `880094667cc30615775e70996b1070e3a49a52e3a25cdc513348dad7008ebd60`

---

## 3. Current Working-Tree State
- The earlier `gitLoginActivity` typo and untracked `tools/` / `docs/LOGO_IMPLEMENTATION.md` items are already resolved in git history (committed before `v1.0`).
- `v1.0` tag marks the signed sideload release commit (local only, not pushed).

## 4. Pending / Next Steps
- **Verify Supabase setup:** run `supabase/verify_setup.sql` in the Supabase SQL Editor and run any missing scripts (most likely script 5: `20261223_circle_group_chat.sql`, without which chat falls back silently to `LocalCircleChatCache`).
- **Back up keystore:** store `keystore/plantbuddy-release.jks` and `keystore/keystore.properties` safely off this PC.
- **Optional Supabase setting:** consider turning off "Confirm email" for the friends-only app (see `docs/RELEASING.md`).
- **Device smoke test & visual QA:** uninstall any Android Studio debug build once, install `release/PlantBuddy-v1.0.apk`, and check logo/adaptive icon, auth, add plant + photo, reminder notification, Garden Circle join from a second account, and live two-way chat.
- **Optional branding follow-ups (not started, awaiting user decision):**
  - Add the logo to `docs/plantbuddy-overview.html` (nav brand + favicon).
  - Add a logo to the Sign Up screen (currently no logo slot).
  - A dedicated single-colour monochrome vector for themed icons (currently reuses the colour mark; Android tints it automatically).

## 5. Environment / Tooling Notes
- Windows, PowerShell 5.1 (no `-Encoding utf8NoBOM`; `Select-String` has no `-Recurse` → use `Get-ChildItem -Recurse | Select-String`).
- Gradle inside the agent sandbox fails on the wrapper lock file (`gradle-9.3.1-bin.zip.lck Access is denied`) → run Gradle **outside the sandbox**; `--offline` works.
- Python has Pillow; no numpy, no cairosvg.
