# PlantBuddy Logo Implementation — Summary

**Date:** 2026-12-22 · **Commit:** `8b69443` ("chore: added logo on the application…") · **Build:** `:app:assembleDebug` ✅

## Goal
Use the new PlantBuddy logo (two leaves + "PlantBuddy" wordmark) for the app icon, the login landing page, and the dashboard.

## Design decisions
| Decision | Reason |
|---|---|
| Use only the **leaf mark**, not the wordmark | The wordmark is dark green and can't be read on the dark forest login gradient. The screens already show "PlantBuddy" as text. |
| Put the mark on a **white badge** on the login screen | Gives the mark contrast on the dark background and makes it the focal point of the landing mode. |
| **White** launcher background | Matches the original logo artwork and makes both leaf greens stand out. |
| **Raster** mark (PNG, `drawable-nodpi`, 512px) instead of hand-traced vector | Keeps the artwork exactly as supplied. 512px is sharp at every size used (≤ 108dp). |
| Monochrome adaptive layer reuses the foreground | Android 13+ themed icons only use the alpha channel, so the silhouette works as-is. |

## Files
| File | Change |
|---|---|
| `tools/brand/plantbuddy_logo_source.webp` | **New**: original logo (source of truth) |
| `tools/gen_logo.py` | **New**: asset generator (Pillow) |
| `res/drawable-nodpi/ic_plantbuddy_mark.png` | **New**: 512px leaf mark |
| `res/drawable/ic_launcher_foreground.xml` | **New**: 27dp `<inset>` of the mark (adaptive safe zone) |
| `res/mipmap-anydpi-v26/ic_launcher.xml`, `ic_launcher_round.xml` | White background + logo foreground/monochrome |
| `res/mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher*.webp` | Regenerated legacy icons |
| `res/drawable/bg_logo_badge.xml` | White fill, 1dp border, 24dp corners |
| `res/layout/activity_login.xml` | Badge 56→88dp, logo 30→64dp, uses `ic_plantbuddy_mark` |
| `res/layout/activity_dashboard.xml` | New 48dp `ivHeaderLogo` beside the header text |
| `res/values/colors.xml` | `ic_launcher_background`, `logo_badge_bg` (#FFFFFF) |
| `res/values/strings.xml` | `content_desc_logo` = "PlantBuddy logo" |
| `res/drawable/ic_brand_logo.xml` | **Deleted** (old placeholder) |

## How to regenerate / swap the logo
1. Replace `tools/brand/plantbuddy_logo_source.webp`. It should be 1024×1024 with a transparent background.
2. If the artwork's position changed, update the leaf bounding box in `gen_logo.py`: `(257,178)-(766,678)`.
3. Run `python tools/gen_logo.py`, then check `tools/brand/preview_launcher.png`.
4. Build with `.\gradlew.bat :app:assembleDebug`.

## Open items
- Visually check the screens on a device or emulator. This hasn't been done yet.
- Optional: add the logo to the docs site (`docs/plantbuddy-overview.html`) and to the Sign Up screen.
