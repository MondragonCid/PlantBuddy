# Releasing PlantBuddy APK Updates (Friends & Sideload)

This guide covers building, sharing, and updating the PlantBuddy Android APK directly with friends (outside Google Play).

## Building a new APK update
1. Open `app/build.gradle.kts` and update:
   - `versionCode` — **increase by 1** (for example, `1` → `2`).
   - `versionName` — update the visible version (for example, `"1.0"` → `"1.1"`).
2. Run the tests and build the signed release APK:
   ```powershell
   .\gradlew.bat clean testDebugUnitTest assembleRelease
   ```
3. Take the generated file:
   `app/build/outputs/apk/release/app-release.apk`
4. Copy and rename it (for example, `release/PlantBuddy-v1.1.apk`). The `release/` folder is gitignored so APKs stay out of git.
5. Share that `.apk` file with your friends.

## How friends update (without losing progress)
1. Download the new `.apk` file.
2. Open it and tap **Update**.
3. **Do not uninstall the old app first** (unless switching from an Android Studio debug build — see below).

All progress stays safe across updates:
- **Stored in Supabase (account-synced):** account, plants, photos, growth timeline entries, Garden Circles, shared plants, and group chat messages.
- **Stored on the phone (`SharedPreferences`):** login session (persists via `awaitInitialization()`) and reminder schedules. `WateringBootReceiver` automatically reschedules watering and photo reminders after an app update (`MY_PACKAGE_REPLACED`) and after phone reboot.

## First-time install notes
- Android may ask you to allow **"Install unknown apps"** for the browser or Files app used to open the APK.
- Google Play Protect may show an **"unrecognized app"** warning — tap **More details → Install anyway**.
- **Switching from an Android Studio build (one-time):** anyone who previously installed a debug build directly from Android Studio must uninstall it **once** before installing the release APK, because the signing keys differ (otherwise Android says *"App not installed / package conflicts"*). Their Supabase data comes back as soon as they log in again.

## Rules you must never break
- **Never lower `versionCode`** or reuse an older number.
- **Never change `applicationId`** (`com.system.plantbuddy`).
- **Never lose the release keystore.** Back up both files **off this PC** (for example, in a password manager or encrypted cloud vault):
  - `keystore/plantbuddy-release.jks`
  - `keystore/keystore.properties`

  If the keystore is lost, you cannot ship updates that install over v1.0.

## Signing certificate fingerprint (v1.0)
Future APKs must be signed with this exact same certificate so phones accept them as updates:
- **SHA-256:** `880094667cc30615775e70996b1070e3a49a52e3a25cdc513348dad7008ebd60`

## Supabase tips
- Before sharing an APK, run [`../supabase/verify_setup.sql`](../supabase/verify_setup.sql) in the Supabase SQL Editor to make sure every table, rule, function, and Realtime setting is in place. See [`../supabase/README.md`](../supabase/README.md) for the exact script order.
- **Consider turning off "Confirm email"** for a friends-only app:
  In **Supabase Dashboard → Authentication → Providers/Sign In → Email**, disable **Confirm email**. Because the app does not configure an email confirmation redirect URL, confirmation links open the dashboard's Site URL (often `localhost`), and Supabase's built-in email sender is heavily rate-limited.
