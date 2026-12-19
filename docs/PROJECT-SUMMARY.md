# CleanHome: project summary

CleanHome (package `com.cleanhome.tv`) is a minimal Android TV launcher that replaces the Google TV home screen on a
Haier MatrixTV BE (MediaTek, Android TV 14). The project lives in `CleanHome/`; the signed APK is
`dist/cleanhome.apk`. All adb commands, the photo workflow and undo steps are in `README.md`.

## What was built

### 1. Setup
- Checked JDK 17 and the Android SDK, and installed the missing command-line tools and a Google TV emulator.
- Created the project: Kotlin, Jetpack Compose for TV, single activity, minSdk 28, targetSdk 34, no Google Play
  Services. Toolchain is pinned to AGP 8.2.0, Gradle 8.4, Kotlin 1.9.22 and compileSdk 34; newer AndroidX libraries
  need SDK 35+.
- Generated a release signing key that stays in `keystore/`, so every new build installs over the old one. Version
  codes increase automatically.

### 2. First version (4 phases)
- **Diagnostics screen:** permissions, Watch Next and preview row counts per app, media-session entries, which app
  answers Home, Android version and model.
- **Apps row:**
  - Lists LEANBACK_LAUNCHER and LAUNCHER apps.
  - Orders by last opened: CleanHome's own records combined with Android's usage history, so remote shortcut
    buttons count.
  - Optional "Most used lately" order, with a 7-day half-life.
  - Long-press for App info or Hide from row.
  - Updates when apps are installed or removed.
- **Continue watching:**
  - Tier 1: Watch Next rows from the TV's provider (explicit projection, filtered and sorted in code).
  - Tier 2: a history of paused or stopped media sessions, recorded by a notification listener.
  - Both merged by recency, with progress bars.
- **Behaviour and safety:**
  - Home resets focus to the start; Back on the home screen does nothing.
  - Two crashes within 5 minutes switch to safe mode, a plain apps grid.

### 3. Redesign (approved from a mockup in `docs/mockup/home.html`)
- **Font:** the TV's built-in Roboto.
- **Backdrop:** your own photos, changing every clock hour and after every TV reboot, shuffled with no repeats.
- **Photo tools:** `tools/backdrops/sync.sh <folder>` prepares photos (16:9 crop, P3 to sRGB, lens-flare healing,
  all metadata including GPS removed) and mirrors the folder to the TV. `prepare.py` and `preview.py` sit alongside
  it.
- **Glass:** liquid-glass shelves made from a pre-blurred copy of the photo, with a tint that adapts to the photo's
  brightness. On Android 13+, a refraction shader bends the image near the edges.
- **Header:**
  - Large clock and date, top left.
  - Round buttons, top right: mic (Search), a network pill, Settings and CleanHome options.
  - Weather card for Bangalore from Open-Meteo.
- **Inputs shelf** with live connection status.
- **Continue watching:** https posters download once into a disk cache; subtitles read like "S1 E4 · 23 min left".
- **Internet** is used for two things only: the weather and poster thumbnails. Location permission is used only to
  show the Wi-Fi name.

### 4. Installed on the TV (Haier MatrixTV BE, Android TV 14)
- Connected over wireless adb, installed the app, granted all permissions, and synced 10 backdrop photos.
- **Inputs shelf:**
  - Shows only the TV's real ports: Live TV (four tuners merged into one chip), HDMI 1–4 and Composite.
  - App-registered "inputs" (Google Play Movies, ZEE5) are removed.
  - Idle HDMI ports show "No signal", because this TV reports every idle port as standby.
- **Apps row:**
  - Removed hidden system apps (the factory menu, Bluetooth pairing tips, OEM providers), other launchers, and the
    Settings and Live TV tiles (the header and the Inputs shelf cover those).
  - Most recently opened app first. Never-opened apps follow this order: Netflix, YouTube, Prime Video,
    JioHotstar, Apple TV, then A–Z.
- **Design tweaks requested on the TV:**
  - Red progress bar.
  - Service logo at the bottom-right of each card, with no background plate.
  - Fixed tiles ending up flush against the pane edge after scrolling right and back.
  - When the first tile in a row is focused, the whole row slides right, so the tile stays aligned with the shelf
    title.
  - Clearer, less frosted glass.
- **Home button:**
  - Disabled Google's launcher (`com.google.android.apps.tv.launcherx`).
  - Also disabled Google's setup-recovery app (`com.google.android.tungsten.setupwraith`). On this TV it grabbed
    the Home button and did nothing.
  - Set CleanHome as home, and tested that Home from any screen opens it.
  - Both are reversible with `pm enable`, as described in `README.md`.

## Current state
- **Build:** `dist/cleanhome.apk` is installed and is the TV's home screen.
- **Checks:** 41 unit tests pass and lint has no errors. Cold start on the TV is 0.56–0.8 s; only the very first
  launch after an install is slower.
- **Docs:** `README.md` has every adb command, the photo workflow, the Haier-specific steps and how to undo them.

## Still open
- **Photos:** the backdrops are 2576 px copies, not full-resolution originals. Export the originals to a folder and
  run `tools/backdrops/sync.sh <folder>`.
- **Wi-Fi name:** the network pill shows just "Wi-Fi" until location is turned on in the TV's settings.
- **HDMI "Connected" status:** not confirmed yet, because nothing was plugged in during testing.
- **After TV updates:** a software update or factory reset may switch Google's home back on. If it does, re-run the
  two disable commands and `set-home-activity` from `README.md`.

## Key paths
| What | Where |
|---|---|
| App source | `app/src/main/java/com/cleanhome/tv/` |
| Unit tests | `app/src/test/java/com/cleanhome/tv/` |
| Signed APK | `dist/cleanhome.apk` |
| Signing key | `keystore/` (keep private) |
| Photo tools | `tools/backdrops/` (`sync.sh`, `prepare.py`, `preview.py`) |
| Test-only emulator fixture | `tools/seeder/` (not shipped) |
| Design mockup | `docs/mockup/home.html` |
| Screenshots | `docs/screenshots/` |
