# CleanHome

A minimal Android TV / Google TV launcher:
- Your own photos as the backdrop.
- A large clock with the date.
- A weather card for Bangalore.
- Three liquid-glass shelves: **Continue watching**, **Apps** and **Inputs**.

No recommendations, no ads, no analytics, no Google Play Services.

| | |
|---|---|
| Package | `com.cleanhome.tv` |
| Home activity | `com.cleanhome.tv/.MainActivity` |
| Notification listener (media sessions only) | `com.cleanhome.tv/com.cleanhome.tv.media.MediaListenerService` |
| Backdrop folder on the TV | `/sdcard/Android/data/com.cleanhome.tv/files/backdrops` |
| APK | `dist/cleanhome.apk` (release, signed, minSdk 28, targetSdk 34) |
| Signing key | `keystore/` (not in the repository; see [Build](#build)) |

Version codes increase automatically on every build, so new versions install over old ones as long as they're signed
with the same key.

## Internet use

The internet is used for exactly two things:
1. **Weather for Bangalore**, fixed, with no location lookup. It's one small request to `api.open-meteo.com`
   (free, no account, no key), at most once an hour, about 0.2 MB a day. The last forecast stays on screen if
   the internet drops.
2. **Continue watching thumbnails** that apps publish as `https` links. Each poster is shrunk to card size and
   kept in a 40 MB disk cache, so it downloads once. Only cards on screen fetch posters.

Diagnostics shows the last weather fetch and how many posters were downloaded, so you can check this.

## Install on the TV

Enable *Developer options → USB/Network debugging* on the TV, then from this folder:

```bash
adb connect <tv-ip>:5555
```

```bash
adb install -r dist/cleanhome.apk
```

## Grant permissions (adb)

```bash
adb shell pm grant com.cleanhome.tv android.permission.READ_TV_LISTINGS
```

```bash
adb shell appops set com.cleanhome.tv GET_USAGE_STATS allow
```

```bash
adb shell cmd notification allow_listener com.cleanhome.tv/com.cleanhome.tv.media.MediaListenerService
```

Location is used only to show the Wi-Fi network's name in the network pill; Android hides network names without it.

```bash
adb shell pm grant com.cleanhome.tv android.permission.ACCESS_FINE_LOCATION
```

```bash
adb shell pm grant com.cleanhome.tv android.permission.ACCESS_COARSE_LOCATION
```

No command is needed for these:

- `READ_EPG_DATA`, `QUERY_ALL_PACKAGES`, `INTERNET`, `ACCESS_NETWORK_STATE` and `ACCESS_WIFI_STATE` are granted at
  install. (`pm grant` on READ_EPG_DATA fails with "not a changeable permission type". That's expected.)
- `ACCESS_ALL_EPG_DATA` is signature|privileged and cannot be granted. That's why Continue watching only sees Watch Next
  rows that apps mark searchable (most do, as it's the default).

If the pill says "Wi-Fi" without a name, Diagnostics → Network explains why: no permission, or location turned off
on the TV.

Check everything in CleanHome: **sliders button (top right) → Diagnostics**.

**Screenshots on the Haier:** this TV prints a debug line before `adb exec-out screencap` output, which corrupts the
PNG. Capture to a file on the TV and pull it instead:

```bash
adb shell screencap -p /sdcard/shot.png && adb pull /sdcard/shot.png ~/Desktop/tv.png && adb shell rm /sdcard/shot.png
```

To undo:

```bash
adb shell pm revoke com.cleanhome.tv android.permission.ACCESS_FINE_LOCATION
```

```bash
adb shell appops set com.cleanhome.tv GET_USAGE_STATS default
```

```bash
adb shell cmd notification disallow_listener com.cleanhome.tv/com.cleanhome.tv.media.MediaListenerService
```

## Make it the home screen

```bash
adb shell cmd package set-home-activity com.cleanhome.tv/.MainActivity
```

On Google TV that alone is **not enough**: the stock launcher (`com.google.android.apps.tv.launcherx`) still
takes HOME. On the Google TV emulator, HOME only went to CleanHome after disabling launcherx for the user:

```bash
adb shell pm disable-user --user 0 com.google.android.apps.tv.launcherx
```

On the Haier MatrixTV (Android TV 14) one more Google app has to go: with launcherx off, Google's setup-recovery
screen (`com.google.android.tungsten.setupwraith`) grabs the Home button, fails to re-enable launcherx, and does
nothing, so Home stops working. Disable it too, then set CleanHome as home again:

```bash
adb shell pm disable-user --user 0 com.google.android.tungsten.setupwraith
```

```bash
adb shell cmd package set-home-activity com.cleanhome.tv/.MainActivity
```

These are changes to the TV's system apps, so it's your call. It removes the Google TV home and anything that lives
inside it (profiles, the Google TV recommendation UI). It is fully reversible:

```bash
adb shell pm enable com.google.android.apps.tv.launcherx
```

```bash
adb shell pm enable com.google.android.tungsten.setupwraith
```

A TV software update or factory reset may switch these back on. If Home goes to Google's screen again, re-run the
disable commands above.

Check with Diagnostics → *Resolves as HOME*, or:

```bash
adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME
```

## Backdrop photos

Keep the photos you want in a folder on your Mac, for example `~/Pictures/TV`. Original iPhone files (HEIC or
JPEG) are best. `backdrops/sample/` holds one sample photo, so you can try it before adding your own. Run one command
from this folder:

```bash
tools/backdrops/sync.sh ~/Pictures/TV
```

To add or remove photos later, change the folder and run the same command again. The script:

1. **Prepares** each photo (`tools/backdrops/prepare.py`):
   - Applies the camera's rotation.
   - Crops to 16:9, sliding the crop to where the detail is, so a 4:3 sunset keeps the sun and drops empty sky.
   - Converts Display P3 to sRGB.
   - Saves at 3840×2160 with **all metadata removed**, including GPS location.
2. **Mirrors** the folder to the TV: new photos are pushed, deleted ones are removed, unchanged ones are skipped.
3. **Tells CleanHome** to pick up the change and show a new photo straight away. Only adb can send this signal:
   it's protected by a permission ordinary apps can't get.

CleanHome shows a new photo **on every clock hour and after every TV reboot**, in shuffled order: every photo
appears once before any repeats, and never the same photo twice in a row. New photos join the current cycle.

Photos are decoded at the TV's screen resolution: full 4K if the TV draws its interface in 4K, 1080p if it draws
at 1080p (most do). Diagnostics → Backdrops shows both sizes.

**Fixing a photo:** add a `manifest.json` next to the photos (see `backdrops/originals/manifest.json`).

| Option | Effect |
|---|---|
| `"crop_y"` | Pin a 4:3 photo's crop. 0 = keep the top, 1 = keep the bottom. |
| `"crop_x"` | Pin the crop of a photo wider than 16:9. |
| `"retouch": [[x, y, rx, ry]]` | Heal an ellipse, such as a lens-flare dot, from the surrounding sky. Coordinates are in the original photo's pixels. |

**Preview without a TV:**

```bash
python3 tools/backdrops/preview.py backdrops
```

This writes `backdrops/preview/steps-07.png` (one photo, step by step) and `contact-sheet.png` (every crop).

With no photos on the TV, CleanHome shows a dark gradient.

## Screen-time overlay (optional)

A small chip in the top-right corner, drawn over every other app and input (Netflix, YouTube, HDMI, Live TV). It has
three centred tiers:
- **Time:** in the TV's 12/24-hour format.
- **Divider:** a thin line that glows at its centre and fades out at both ends.
- **One line:** swaps once a minute between "Session 42m" and "Today 1h 15m". When the two are equal, only the
  session line shows.

The chip is sized to fit both lines, so it never changes width when they swap.
- **Yellow:** the Session line turns yellow at 1 hour and the Today line at 2 hours. Both limits are adjustable.
- **Hidden** while CleanHome itself is in front, while the screen is off, and while the screensaver runs.
- **Redraws** at most once a minute. The one exception is Smart mode's 10-second peek.

| | |
|---|---|
| Accessibility service | `com.cleanhome.tv/com.cleanhome.tv.overlay.ScreenTimeOverlayService` |
| What it can do | Draw the chip, nothing else: no accessibility events, no screen content, no key filtering. Its window can't take focus or touches, so the remote is never affected. |

**Counting:**
- Only screen-on time counts, whatever is showing, and counting pauses during the screensaver.
- A session ends only after the screen has been off for 10 minutes or more.
- "Today" starts at 4:00 AM, not midnight.
- Counts are saved every minute, so a restart, app update or reboot loses at most a minute.

**Enable** (adds CleanHome to any accessibility services already on, and does nothing if it's already there):

```bash
adb shell 'cur=$(settings get secure enabled_accessibility_services); svc=com.cleanhome.tv/com.cleanhome.tv.overlay.ScreenTimeOverlayService; case "$cur" in null|"") new=$svc;; *ScreenTimeOverlayService*) new=$cur;; *) new="$cur:$svc";; esac; settings put secure enabled_accessibility_services "$new"; settings put secure accessibility_enabled 1'
```

**Disable** (removes only CleanHome's entry, and leaves other accessibility services on):

```bash
adb shell 'cur=$(settings get secure enabled_accessibility_services); new=$(echo "$cur" | tr ":" "\n" | grep -v ScreenTimeOverlayService | paste -sd: -); settings put secure enabled_accessibility_services "$new"'
```

**Check it:** CleanHome options → Diagnostics → *Screen-time overlay* shows whether the service is enabled and
connected. That section also shows the current session and today values, the last screen off/on times, whether the
screensaver is active, and the failure count.

**Options** (CleanHome options → *Screen-time overlay*):
- **Overlay on/off.** This hides the chip but keeps the service enabled.
- **Size:** S, M or L.
- **Mode:**
  - **Always** (default): visible whenever another app is in front.
  - **Smart:** hides after 30 seconds of continuous playback, then shows for 10 seconds every 15 minutes, and stays
    visible once a limit is passed. Playback is detected through media sessions, so HDMI sources (set-top boxes)
    never count as playing, and the chip stays visible on them.
- **Session and Today yellow limits** (defaults 1 hour and 2 hours).
- **Reset today's count.**

**Safety:**
- Overlay errors never crash the home screen or count towards its safe mode: the chip is removed and the error is
  logged.
- Two errors within 5 minutes switch the overlay off until you turn it back on in options.
- With the service disabled, CleanHome behaves exactly as it did before.

**Undo completely:** run the disable command above. The saved counts and settings live in CleanHome's own storage and
disappear with `adb uninstall com.cleanhome.tv`.

## What's on screen

**Header**
- **Left:** a large thin clock (follows the TV's 12/24-hour setting) and the day and date.
- **Right:** round glass buttons.
  - **Mic** runs Search (`ACTION_ASSIST`, then `GLOBAL_SEARCH`). It's hidden if neither exists.
  - **Network pill** shows Wi-Fi name and signal bars, "Ethernet", or "Offline". Selecting it opens network settings.
  - **Gear** opens the TV's Settings.
  - **Sliders** open CleanHome options: app order, hidden apps, Diagnostics.
- **Weather card:** now, today's high/low, and the next 6 days for Bangalore.

**Glass shelves**
- Each pane shows a heavily blurred slice of the photo behind it, made once per photo, so scrolling costs nothing.
- A dark tint adapts to the photo's brightness, so pale text stays readable.
- Each pane has a white sheen and a bright rim. On Android 13+, a refraction shader also bends the image near the
  edges.
- A soft vignette behind the clock and rows also adapts per photo.

**Continue watching** (collapses when empty)
- **Tier 1:** `TvContract.WatchNextPrograms`, queried with an explicit projection and no selection or sort. Rows are
  filtered and sorted in code: browsable only, then by type (continue, next, new, watchlist), then by most recent
  engagement.
- **Tier 2:** media sessions the notification listener saw pause or stop. It keeps 20 entries for 30 days, deduped on
  package + title, and shows them only for apps with no Tier 1 rows.
- **Merge:** both tiers are merged by recency.
- **Cards:** poster, source-app badge, progress bar, and a subtitle such as "S1 E4 · 23 min left".
- **Updates:** a `ContentObserver` keeps the row live.

**Apps**
- **What's listed:** LEANBACK_LAUNCHER and LAUNCHER activities, deduped by package, excluding CleanHome. Tiles show
  the TV banner, or the icon and name.
- **Last opened** (default) orders by max(CleanHome's launch record, UsageStats last foreground time). The UsageStats
  source catches apps opened with remote shortcut buttons.
- **Most used lately** orders by launch count with a 7-day half-life.
- **Never-opened apps** go last, alphabetically.
- **Long-press** an app for App info or Hide from row.

**Inputs**
- Every TV input in a fixed order: tuners, then HDMI 1, 2, 3…, then other ports.
- Each shows "Connected" with a green dot, "Standby", or dimmed "Not connected", and updates live when you plug or
  unplug something.
- Selecting an HDMI input switches with `TvContract.buildChannelUriForPassthroughInput`. Selecting the tuner opens
  live TV.
- The shelf is hidden if the TV reports no inputs.

**Behaviour**
- Focus starts on the first Continue watching card (or the first app).
- Up/Down scroll the page, and each shelf scrolls fully into view. Left/Right stop at the ends of a row.
- Home resets focus and scroll to the start. Back on the home screen does nothing.

**Never crash-loop**
- Every provider query, network call, intent launch and permission-gated call is wrapped.
- Two crashes within 5 minutes, or an unexpected refresh failure, switch to safe mode: a plain apps grid with no
  backdrop, weather or providers. Safe mode clears itself 5 minutes after the last crash.

## Build

Requires JDK 17 and the Android SDK (platform 34, build-tools 34). `local.properties` points at the SDK
(`sdk.dir=/path/to/Android/sdk`).

**Signing.** The `keystore/` folder is never committed. Without it, builds are signed with the standard Android debug
key, which is fine for trying CleanHome. To install updates over an existing install, every build must use the same
key, so make your own once and keep a backup:

```bash
mkdir -p keystore && keytool -genkeypair -keystore keystore/cleanhome-release.jks -storetype PKCS12 -alias cleanhome -keyalg RSA -keysize 4096 -validity 36500
```

Then create `keystore/keystore.properties`:

```
storeFile=cleanhome-release.jks
storePassword=<the password you chose>
keyAlias=cleanhome
keyPassword=<the same password>
```

```bash
./gradlew :app:testDebugUnitTest :app:lintRelease :app:assembleRelease
```

```bash
cp app/build/outputs/apk/release/app-release.apk dist/cleanhome.apk
```

The design reference is `docs/mockup/home.html`; render it with any browser.

## Test fixture (not shipped)

`tools/seeder` builds two throwaway apps used only to exercise CleanHome on an emulator:

- `com.cleanhome.seeder.shows` publishes four Watch Next rows (one with an https poster) and a test TV input for the
  Inputs shelf.
- `com.cleanhome.seeder.music` plays then pauses a MediaSession (Tier 2).

```bash
./gradlew :seeder:assembleDebug
```

```bash
adb shell am start -n com.cleanhome.seeder.shows/com.cleanhome.seeder.SeedActivity --es action seed
```

```bash
adb shell am start -n com.cleanhome.seeder.music/com.cleanhome.seeder.SeedActivity --es action media
```

Remove them with `adb uninstall com.cleanhome.seeder.shows` and `adb uninstall com.cleanhome.seeder.music`.

## Layout

```
app/src/main/java/com/cleanhome/tv/
  MainActivity.kt        single activity: screens, Back/Home, package receiver, Watch Next observer, input callback
  HomeController.kt      all home data, launch actions, hourly ticker
  backdrop/              photo folder, shuffle schedule (pure), legibility metrics (pure), blur, rescan receiver
  weather/               Open-Meteo client + cache, WMO code mapping (pure)
  net/                   network pill state, poster downloads + disk cache
  apps/                  launchable-app query, ordering (pure), own launch records, UsageStats
  watch/                 Watch Next query, filtering/sorting (pure), tier merge (pure)
  media/                 media-session history (pure logic + JSON store), notification listener
  system/                search/settings/app-info intents, TV inputs (ordering is pure)
  diag/                  diagnostics collector
  core/                  safely{} wrapper, crash-loop guard
  ui/                    glass panes + refraction shader, header, cards, shelves, icons, image cache
  overlay/               screen-time chip: accessibility service, counting (pure), chip view, options, failure guard
app/src/test/            unit tests (55): ordering, Watch Next, merge, history, backdrops, weather, inputs, screen time
tools/backdrops/         prepare.py, sync.sh, preview.py
docs/                    mockup and screenshots
```
