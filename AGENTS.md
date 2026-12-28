# PlantBuddy Workspace Rules

## Build & Device Testing Workflow
- **Do NOT run Gradle (`gradlew.bat`) unless the user explicitly asks.** The user develops in Android Studio and builds/tests directly on their physical phone. Verify edits with static checks (ID, color token, and import audits), and only run Gradle when explicitly requested (e.g., unit tests or Release APK export).
- When Gradle *is* explicitly requested on Windows, run it with `BypassSandbox: true` because `C:\Users\maxB0\.gradle\wrapper\dists` is outside the workspace sandbox.

## UI, Design System & Asset Preservation
- **Mock UI First:** For new screens or major UI changes, build an interactive HTML mock UI artifact and get approval before editing Android XML/Kotlin.
- **Preserve Existing Logos & Icons:** Never modify, replace, or delete `ic_plantbuddy_mark`, `ic_launcher*`, or `res/drawable/ic_*.xml` vector icons unless explicitly instructed.
- **Adaptive Light & Dark iOS Liquid Glass:** Follow the adaptive **Sunlit Dew Glass (Light)** and **Smoked Botanical Glass (Dark)** design system (`Theme.Material3.DayNight.NoActionBar`, `AmbientBotanicalMeshView`, layered specular `bg_liquid_glass_*.xml` drawables, `GlassMotion`).
  - Never hardcode `app:cardBackgroundColor="@color/white"` or `android:background="@color/white"` on cards/surfaces (breaks Dark Mode).
  - Never override `@color/white` or `@color/black` in `values-night/colors.xml`; use semantic glass/surface tokens instead.
- **UI-Only Scope Discipline:** When asked for UI-only changes, do not alter presenters, repositories, Supabase code, view IDs, view subtypes, or unit tests.
- **Auth v1.0:** Keep Google and Facebook auth buttons `android:visibility="gone"` on login and signup screens until OAuth providers are enabled in Supabase.

## Security & Secrets
- Never print, hardcode, or commit credentials from `local.properties` or `keystore/keystore.properties`, and keep `local.properties`, `keystore/`, `release/`, and `*.jks` gitignored.
- Never hardcode test accounts into production code; test multi-user flows with real Supabase accounts or `DatabaseMock` when `USE_SUPABASE=false`.
- Keep `android:allowBackup="false"` and omit `android.permission.CAMERA` (rely on `ActivityResultContracts.TakePicture` + `FileProvider`).
