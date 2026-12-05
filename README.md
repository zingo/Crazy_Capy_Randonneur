# Crazy Capy Randonneur

### Ride all day. Let your ears do the navigating.

[![Android 13+](https://img.shields.io/badge/Android-13%2B-3ddc84?logo=android&logoColor=white)](https://developer.android.com/about/versions/13)
[![License: Apache-2.0](https://img.shields.io/badge/license-Apache--2.0-blue)](LICENSE)
[![Latest release](https://img.shields.io/github/v/release/zingo/Crazy_Capy_Randonneur)](https://github.com/zingo/Crazy_Capy_Randonneur/releases)
[![No account](https://img.shields.io/badge/account-not%20required-black)](#why-its-different)
[![No telemetry](https://img.shields.io/badge/telemetry-none-black)](#why-its-different)

Crazy Capy Randonneur is an open-source, battery-first bike navigator for
Android. Load your own route, put the phone away, and let spoken turns and
gentle beeps guide you. **No account, no ads, no telemetry, no Play Services.**
Routes, rides, settings and offline maps stay on your device; only map tiles and
the optional, read-only COROS sign-in use the network.

**Made for the long ride:** screen-off voice guidance, selectable GPS cadence,
one-button offline packs, a north-up HUD with live turn preview, and ride
history you can export. Battery claims are backed by a
[reproducible power meter setup](docs/power/baseline.html), not vibes.

> **Android 13+ (API 33)** · latest release **[v0.2.0](https://github.com/zingo/Crazy_Capy_Randonneur/releases/tag/v0.2.0)** · [build from source](#getting-started)

![Navigation HUD with route and turn preview](docs/screenshots/2026-11-29-11-navigation-hud.png)

## Why riders choose it

- **Your phone survives the day.** Voice-first navigation, a screen that sleeps
  while you ride (and wakes with movement), 5/3/1 s GPS cadence, a 10 m / 20 m
  ridden-line step (20 m default saves battery), and quiet background retries.
  Sensor recording defaults to 2 s for HR/cadence/power, independent of GPS.
- **Navigate without a signal.** One action prepares the route corridor,
  turn-preview images and both map themes — segmented, resumable, cancellable,
  with storage caps, expiry and a pack manager.
- **Glance less, hear more.** Speed-aware voice prompts, turn beeps, a
  following-turn heads-up, and a clear off-route/back-to-route cue.
- **Bring your own route.** GPX, TCX, KML, share/open-with, or a public RWGPS
  route. Ride it either direction with turn cues recomputed for reverse.
- **Keep the data.** GPX/TCX rides, moving/stops/ascent stats, high-rate sensor
  charts, and optional radar, BLE HR/cadence/power and read-only COROS
  post-ride/HRV/plan sync.

## At a glance

| | |
| --- | --- |
| **Battery-first** | Screen-off guidance, adaptive wake, selectable GPS rate, published power baseline |
| **Offline-ready** | Corridor map packs + cached turn previews, both themes, manager/cap/expiry |
| **Voice-first** | Tunable voice + beeps, next-turn preview, next-2 km elevation profile |
| **Ride complete** | Pause/auto-pause, free/ghost rides, history, GPX/TCX, detail charts |
| **Sensors optional** | BLE HR/cadence/power, rear radar overlay, COROS post-ride sync |
| **No lock-in** | No account/ads/telemetry/Play Services; files on your device |

## Start in three steps

1. **Install** the [latest release](https://github.com/zingo/Crazy_Capy_Randonneur/releases)
   or [build from source](#getting-started).
2. **Load a route** — share a GPX/TCX/KML file to the app, use *Open with*, the
   in-app picker, or paste a public RWGPS route.
3. **Prepare it offline** (recommended), start the ride, then let the screen
   sleep. Your ears handle the rest.

## Why it’s different

- **Nothing phones home by default.** No account, no telemetry, no Play
  Services. Files live on your device; COROS is opt-in and read-only.
- **Measured battery work.** A committed power baseline, documented meter
  harness and cache-cost benchmark back the design.
- **Offline packs designed for turns.** Not just tiles: resumable corridor
  segments, pre-rendered turn previews, theme pairs, storage controls.
- **Optional everything.** Sensors, radar and COROS add data when you want
  them; the navigator works without any of them.

## Learn more

- [Screenshots](#screenshots) · [power measurements](#power-measurements) ·
  [testing](#testing) · [project layout](#project-layout)
- [Build/run instructions](#getting-started) · [power toolkit](tools/README.md)

<details>
<summary><strong>Deep dive: battery, offline packs, power measurements</strong></summary>

## Why it preserves battery

- **Screen off while riding** (screen stays awake only while actually moving; paused/stopped lets it sleep) – guidance is voice-first. A foreground service
  and a light wake lock keep GPS, navigation and speech running while the
  display sleeps — the single biggest win on an OLED phone.
- **GPS cadence setting** – choose 5 s (power-save), 3 s (normal) or 1 s (precise). Also a steady fix interval (no Play Services
  fused location, no cloud round-trips) is plenty for turn-by-turn guidance.
- **High-rate sensor recording without a second timer** – one shared recording
  interval for heart rate, cadence and power: 1 s, 2 s (**default**), 5 s, 10 s,
  **Same as GPS** (follows the GPS rate live) or **Don't scan/save** (off).
  Samples go to a compact per-ride sidecar that drives the high-resolution
  ride-detail charts; GPX/TCX stay position-based and are never padded with
  repeated points. One existing service tick schedules all three channels,
  unchanged values are skipped, and recording stops on pause/auto-pause/finish —
  no extra timer, alarm or wake lock, so the 2 s default causes no background
  wake-up. Sidecar rows are appended in small batches (flushed by the same tick
  and checkpoints) instead of reopening the file for every sample; ride detail
  streams the GPX and sidecar off the UI thread and bounds the chart series, so
  multi-hour recordings open without jank and old rides without a sidecar fall
  back to the GPX series. When set to **Don't scan/save**, automatic BLE scanning and reconnect
  attempts stay off and no sensor sidecar rows or GPX sensor tags are written for
  the ride; already-connected sensors may keep showing live HUD values, and your
  saved sensor choices are never deleted.
- **Prepare route offline** – one action per saved route (also offered when a
  route loads) downloads MapLibre offline regions in ~10 km corridor segments
  (1.5 km either side) and then pre-renders every turn preview and corridor tile
  it can in a single run, with a phase label, progress and cancel (map first, so
  previews use the cached tiles). Preparation runs in a foreground service, so
  closing the dialog or switching apps keeps it going; a low-importance
  notification shows the map/preview phase and progress and offers **Pause /
  Resume** and **Cancel**. Resuming skips completed segments and cached
  previews; cancel removes partial map regions. Notification permission is
  requested when preparation starts, but the work still runs if it is denied.
   Choose **Standard** (whole corridor at zoom
   8–14) or **Turn-focused** (whole corridor at 8–12 plus high zoom 13–14 in 1 km
   boxes around turns); the last choice is remembered and can be set under
   **Settings → Offline map detail**. **Advanced offline tuning** in Settings
   sets segment length (2–50 km, default 10), corridor padding (0.5–10 km,
   default 1.5), high-detail turn box (0.25–5 km, default 1) and the high-detail
   zoom ceiling (13–16, default 14); packs carry a tuning signature, so changing
   it replaces only that route's packs on the next prepare. There is no
   artificial turn cap; it skips
  phases that are already done, and if the preview pass is interrupted it
  reports how many turns were cached ("Pre-cached 34/347 · rest on next load")
  and resumes on the next run, skipping what's done. On the ride the HUD pops
  up instantly from those cached images with zero tile fetches — and no/less
  live rendering, so your radio stays quieter — and the map works without
  network. Packs use the saved route's stable library id, so renaming a route
  reuses its existing pack and previews instead of orphaning them; ad-hoc
  tracks (open-with/clipboard/share) fall back to a geometry hash. Segments are
  keyed by route, geometry hash, map style, detail strategy and segment number,
  so re-preparing reuses completed segments, replaces stale or partial ones and
  removes cancelled partial segments while leaving other routes and strategies
  intact; legacy name-keyed packs are matched by geometry and migrated on the
  next prepare. Turn/overview previews are invalidated when the route changes.
  **Settings → Offline map packs** groups a route's segments into one entry with
  the segment count, summed size, strategy, theme, tuning, last-prepared date and
  status, shows the total vs cap as a percentage, and can delete a route's
  segments, expired packs or all packs after a confirmation. A route still in
  the library also gets **Refresh**, which deletes that group and starts a fresh
  prepare within the storage cap; a missing route shows **Route not found**, and
  metadata-less regions are labelled **Legacy / unknown** with their fallback
  name and can only be deleted. Changing a route's geometry replaces all of its
  old packs for the same strategy on the next prepare, so duplicates do not
  accumulate. **Also prepare the other map
  theme** (dialog, remembered; **Settings → Offline map theme** sets the default
  Off/Always/Ask) downloads dark and light as separate regions so the map keeps
  rendering offline after switching theme. The prepare dialog also shows an
  estimated pack-size range (~low–high MB, still an estimate), segment and theme
  count, the active tuning, and whether the current choice is **Already ready
  offline** or only **partially cached** with the segment count; a configurable **Offline storage cap** (MB, 0 = unlimited) checks total minus reclaimable bytes from
  this route's replaced segments plus the estimate, so re-preparing does not
  block on space it will free, and an over-cap warning reports both the used and
  reclaimable amounts without deleting packs. **Offline pack expiry** (days,
  0 = never) flags old packs in the manager with a **Delete expired** action;
  **Auto-delete expired offline packs** (default off) prunes expired groups once
  at app start and reports the count once in the manager; the setting says it
  removes them without asking. Preparation state is
  persisted: if Android kills the app mid-prepare, a unique WorkManager job
  resumes the same route, strategy and theme choice when the network returns
  (and on the next launch), skipping completed segments and cached previews. In a controlled benchmark,
  showing a pre-cached preview cost ~1.4–2.5× less energy and ~6–8× less CPU
  than rendering it live (screen on/off), while warming only the map tiles made
  no measurable difference. On a ride the saved energy is small next to the
  display's draw; the bigger wins are much less CPU work and far fewer
  network/tile fetches (quieter radio, works offline) — see the
  [cache cost benchmark](docs/power/cache-bench.html).
- **Quiet background** – BLE sensor auto-reconnect only retries while the app is
  in the foreground or a ride is active, and stops on Bluetooth off, permission
  loss or an explicit Disconnect (5/15/30/60 s, then stop; no duplicate scans).
  COROS never polls: it fetches only when you open/refresh the dashboard or make
  the single post-Finish match attempt. Offline-prepare recovery is a unique,
  constrained one-shot WorkManager job with exponential backoff, not a periodic
  wake-up.
- **Dark OLED map by default** – the dark tile style is the default; light is
  one tap away.
- **Map scale bar & compass** – a distance scale sits bottom-centre and tracks
  your zoom level; a compass appears top-right whenever the map is rotated and
  snaps back to north-up when tapped. Zoom with pinch — no on-screen buttons.
- **Toggleable extras** – the per-second live notification and the corner popup
  can each be switched off in Settings when you don't need them.

## Power measurements

We measure, so we can improve. The app can ride a fixed ghost route on real devices
while a ~1 kHz USB power meter records it; the results live in a committed
**[power baseline](https://zingo.github.io/Crazy_Capy_Randonneur/power/baseline.html)**
(colour-coded by level and device, click a column to sort), and the method (meter,
harness, presets, warm-up, charging handling, reproducibility) is documented in
the [power-measurement toolkit](tools/README.md).

This is the groundwork, not the verdict. Light vs dark map makes no measurable
power difference in our runs; pick whichever you prefer. For pre-caching, a
controlled benchmark shows a pre-cached preview uses ~1.4–2.5× less energy and
~6–8× less CPU than a live render; on a ride the energy difference is small
beside the screen, while the CPU and network/tile-fetch savings are the
practical win — see the
[cache cost benchmark](docs/power/cache-bench.html). That benchmark hook is
debug-build-only; release builds carry none of it.

**Battery/power regression pass (2026-11-29).** A short T20Mini ghost run was
recorded with the meter, but the tablet was USB-powered at 100% (charging
overhead dominates the 4.48 W average), so it is not a valid comparison against
the discharge baseline and was not promoted. The pass instead added the
background-retry policy and tests documented above; see the PR for the static
audit and device notes.

## Why it’s different

- **Nothing phones home by default.** No account, no ads, no telemetry, no
  Play Services. Routes, rides, settings and offline packs are files on your
  device; the optional COROS integration is read-only and only used when you
  connect it.
- **A battery design you can check.** Screen-off voice guidance, a selectable
  GPS cadence, quiet background retries, and one-button offline packs are backed
  by a committed power baseline and a documented measurement method — not a
  marketing claim.
- **Offline packs built for turns, not just tiles.** One action prepares a route
  corridor in resumable segments, pre-renders turn previews, supports both map
  themes, and manages size, expiry, refresh and re-preparation.
- **Voice first, screen second.** Speed-aware spoken turns with following-turn
  previews and gentle turn beeps; screen wake follows movement so a paused ride
  lets the display sleep.
- **A HUD that still works at a glance.** North-up 3×2 stats, a live next-turn
  junction preview and a short elevation profile, with distance-along-route vs
  actual-ridden toggling.
- **Complete rides, not just a breadcrumb.** Pause/auto-pause, moving average,
  ascent/descent, GPX/TCX export, rename/reload, high-rate sensor sidecars, and
  ride detail charts with synthetic or recorded sensor provenance.
- **Optional sensors and services, never required.** BLE heart rate, cadence and
  power; rear radar through the separate overlay app; and post-ride COROS
  matching, HRV, recovery and planned-workout guidance.
- **Small conveniences for testing and daily use.** Launcher shortcuts for free
  ride and rides, a full ghost-ride simulator (including simulated radar), and
  debug-only power/route tooling that never ships in release builds.

</details>

<details>
<summary><strong>Full feature list</strong></summary>

## Highlights

- **Voice turn-by-turn** – speed-aware advance notices ("turn right in 500
  meters" ~50 s before the turn), a near-turn notice that also names the
  following turn, periodic "go on for x.x km" heads-up, and off-route /
  back-on-route prompts. Off route, the chip and voice give the distance back
  and a north-up compass arrow (e.g. "Back to route: 120 m ↖"); reminders only
  repeat after meaningful progress, and rejoin uses a tighter threshold so the
  state does not flap at the corridor edge.
- **Turn beeps, too** – not many navigators do this: alongside the voice,
  gentle left/right beeps cue the next turn, quickening as it nears (never
  faster than every 2 s). Separate volume sliders for beeps and voice.
- **Your own routes** – import GPX, TCX, KML… by sharing a file to the app,
  opening a downloaded file with Crazy Capy Randonneur ("Open with"), or via the
  in-app picker. Routes are stored on-device in a one-tap library; ride any of
  them in reverse, with turn detection and left/right cues recomputed for the
  reversed track (not just drawn backwards). Each route can be exported (share
  or save as GPX) or renamed.
- **RWGPS import** – paste a ridewithgps.com route URL/id or a user profile
  URL/id to import the route and its brevet controls (the dialog starts with a
  ready-to-use profile link, remembers the last URL you used, and can pick up a
  ridewithgps link you copied to the clipboard).
  Reads the route's public JSON (POIs become checkpoints), so no account or
  premium needed. Only public routes are listed; private ones can be imported
  as GPX or by making them public.
- **Training HUD** – a compact top-left 3×2 grid with speed, distance covered,
  elapsed time, average speed, distance left (switches to distance-to-next
  checkpoint while riding, e.g. `12.4 km CP 3`) and a tap-to-cycle ETA /
  time-left / total-time / ETA-CPx readout (dots under it show the selected
  mode), beside a live preview of the route ahead at the next turn and a small elevation profile of the next ~2 km. Compact
  sensor badges appear below the grid when BLE cadence/power are present. Tap the covered distance to switch between distance along the route and the actual
  distance ridden; the ridden path is drawn as a blue line on the map.
- **BLE heart rate** – pair a standard Bluetooth LE heart-rate strap (service
  `0x180D`) from **Settings → Heart rate**: scan, pick a device, and the latest
  bpm is recorded into rides and the GPX/TCX history with the existing HR path;
  it is also sampled at the shared sensor interval (default 2 s; choose 1/2/5/10
  s, Same as GPS, or Don't scan/save) into the high-rate ride sidecar used for
  charts, while GPX keeps HR at GPS points. With recording off, the app does not
  scan or auto-reconnect for the ride and writes no sidecar rows or GPX sensor
  tags, but keeps your saved sensor choice.
  The last strap is remembered: on app/ride start it reconnects automatically
  when Bluetooth is on and permission is granted, then backs off gently
  (5/15/30/60 s) if it drops. Retries stop when the app is backgrounded without
  a ride, Bluetooth/permission is unavailable, or you explicitly disconnect;
  the app never keeps scanning in the background. An explicit **Disconnect**
  opts out instead of fighting the rider, and the Sensors tab shows saved,
  connecting, connected, Bluetooth-off and permission states. Real sensors need
  BLE-capable hardware — the emulator has no usable BLE radio, so use a physical
  phone or tablet for a real strap.
- **BLE cadence / power** – pair a standard cadence sensor (CSC `0x1816`,
  measurement `0x2A5B`) and/or power meter (CPS `0x1818`, measurement `0x2A63`)
  from **Settings → Cadence / power**. One selected device may expose either or
  both services; available measurements are subscribed together. GPS speed
  remains the HUD speed, while cadence and power appear in the compact sensor
  badges, each labelled with its source (BLE/DEBUG). Cadence and power are
  recorded per ride point and written to history GPX (`gpxtpx:cad` /
  `gpxtpx:power`) and TCX (`Cadence` / `Watts`), with separate high-rate copies
  in the ride sidecar at the same shared sensor interval (default 2 s). The
  selected sensor reconnects
  automatically on app/ride start when Bluetooth and permission allow (same
  5/15/30/60 s backoff), while an explicit **Disconnect** stops that until the
  rider reconnects it. Real GATT needs physical BLE hardware; debug builds can
  inject `SET_CADENCE` and `SET_POWER` over adb for HUD/history checks.
- **Free ride** – start without a route: no green line or guidance, but speed,
  actual distance, average/max, the blue breadcrumb and a GPX are recorded just
  like a routed ride. The HUD shows max speed and straight-line distance home.
- **Launcher shortcuts** – long-press the app icon for **Free ride** or
  **Rides**, so a quick spin or yesterday's ride is one tap from the home
  screen.
- **Ride history & pause** – one map control for Pause, then Resume or Finish
  (saves). Auto-pause when you stop (10 s below 2 km/h, resumes when moving
  again), plus manual Pause/Stop above the map controls. Average speed is moving
  average; ascent/descent are recorded. Pause freezes tracking; Stop saves the
  actual ridden track (off-route included) as a standard GPX 1.1 with time,
  elevation (heart rate when a provider is connected), so it imports into
  Garmin/Strava/Coros. A compact sensor sidecar records HR/cadence/power at
  one shared interval and feeds the high-resolution ride-detail chart, without
  repeating positions in GPX/TCX. Progress is appended every 5 minutes (no full
  rewrite), so an interrupted ride is recovered on the next launch. The ridden
  line and saved track sample every 20 m by default (Settings → Ride offers
  10 m for more detail or 20 m for battery). Ride summary and detail state
  whether sensor samples were recorded and how many sidecar samples exist, or
  say **Sensors not recorded** when recording was off; older rides without a
  sidecar transparently use their GPX sensor tags. Routes →
  Rides lists distance, duration, average and max speed, and each ride can be
  exported/saved as GPX or TCX, renamed, opened with an elevation/speed/sensor
  chart (including a **sensor samples** count), or loaded back as a route
  (useful if you found a better way than the original).
- **Sensor provenance** – ride summary and history distinguish recorded values
  from COROS-filled ones and show whether HR/cadence/power came from BLE or a
  debug injection, so a test ride is never mistaken for a real sensor session.
- **Waypoint head-up** – POIs baked into your GPX are projected onto the route
  and announced as you approach. Named checkpoints are drawn on the map; tap one
  to read its description.
- **Mid-route resume** – stop the ride and the app offers to continue exactly
  where you left off, even across restarts.
- **Audio ducking** – guidance pauses other apps' audio (like Google Maps),
  not the other way round.
- **Living lock-screen notification** – refreshes every second with next-turn
  guidance while your screen is off.
- **Live rear-radar (optional)** – when the separate
  [android-bike-radar-overlay](https://github.com/partymola/android-bike-radar-overlay)
  app is installed and you have allowed Crazy Capy on its access screen, Crazy
  Capy Randonneur consumes its rear-radar stream and draws real overtaking
  traffic on the map, alongside a radar battery chip, a tail-light toggle and a
  toggle that
  hides the overlay app's own on-screen radar while you are watching the map.
  Targets show whenever the radar is connected — no ride or route needed; the
  heading is taken from your movement so the dots stay correctly oriented.
  Nothing is used when the overlay app is absent, nothing is read until you
  allow it, and the whole feature has an off switch in Settings. If the radar
  stream drops out mid-ride, the last targets fade out with a red blinking ring
  (they can no longer be trusted), a red blinking triangle appears at the rider
  pointing back, and the voice says "Radar lost" three times; when the stream
  returns it says "Radar back" once.
- **COROS (optional, read-only)** – sign in to the official COROS MCP server
  through your browser; Crazy Capy never asks for or stores your COROS
  password. A short-lived CLI login session is polled while you authorize,
  then the app keeps OAuth tokens encrypted with Android Keystore (AES-GCM)
  and shows recent activities (14 days), today's HRV, recovery, planned
  workouts and a **Latest activity** section (name/date, duration/distance,
  avg/max HR and cadence, power, training load/effect and a compact lap
  summary) in a read-only dialog with manual Refresh and a last-sync time.
  After a ride finishes, a connected account makes one background attempt to
  match the saved ride against recent COROS activities by time overlap (watch
  starts/stops may differ; ≥5 min or ≥50% of the shorter ride is required).
  The best overlap wins and its detail/laps are stored in a sidecar JSON next
  to the ride, adding only missing metrics (COROS HR when the app recorded
  none, cadence, power, training load/effect, calories, elevation, HR zones
  and lap summary) with a **COROS** label in ride detail and history. The GPX
  points are never modified, app BLE/HR values always win, and TCX export fills
  only the summary fields the app lacked. Ride detail has a manual
  **Sync COROS** action that becomes **Sync again** after any attempt, shows the
  last attempt time, and replaces the same sidecar instead of duplicating it.
  Unmatched rides explain the ride time window and ask you to save/upload on the
  watch before retrying; errors and matches can always be retried. The
  post-Finish attempt is a single shot only while signed in and connected; a
  manual retry stays available when disconnected. The COROS screen shows the
  most relevant scheduled workout for today (or the next one), with an **Open
  COROS app** button and no claim that Crazy Capy can start the watch remotely.
  Ride summary/detail separates **Recorded by app** values from **Filled from
  COROS** fields, names the matched activity and overlap, and lists which COROS
  values were skipped because app data was authoritative. Pick Auto/EU/US/CN
  before connecting; changing the region requires signing in again. The
  integration is read-only and does not start workouts or stream live sensors.
  Disconnect clears the stored tokens.

### Testing
- **Ghost ride simulator** – try any route without leaving home: follow a
  simulated rider on the map, hear the full guidance, and control the pace.
- **Simulated rear-radar traffic** – on a ghost ride, cars, trucks and bikes
  overtake from behind (coloured dots on the map, following the road's curves at
  a slight lane offset and disappearing once they pass, since a rear radar only
  looks back). Toggle it in the ghost-ride start dialog, or mid-ride with the
  radar button in the ghost controls — turning it off triggers the same "radar
  lost" fading targets, triangle and voice alerts as a real dropout. A "Show
  ghost controls" setting hides those in-ride buttons for a clean map view.

---

</details>

## Screenshots

Screens from the T20Mini (Android 13). The navigation and ride screens were
captured during a **ghost ride** on the real
`tools/routes/ystad-onnekoppinge-harlosa.gpx` route loaded on the device, so the
map, route and turn geometry are real while the movement is simulated. The ride
history/detail sample is a ghost ride too. COROS is shown **not connected**
(the test device has no COROS account); there is no rear-radar hardware attached.

| Navigation HUD with route + turn preview | Free ride start | Free ride HUD |
| --- | --- | --- |
| ![North-up 3x2 HUD with next-turn preview and elevation profile on the Ystad route](docs/screenshots/2026-11-29-11-navigation-hud.png) | ![Start free ride dialog](docs/screenshots/2026-11-29-18-free-ride.png) | ![Free ride HUD with max speed and distance home](docs/screenshots/2026-11-29-19-free-ride-hud.png) |

| Off route, back-to-route distance + compass | Reverse ride next-turn cue | Shared sensor recording + recording mode |
| --- | --- | --- |
| ![Back-to-route chip with distance and compass arrow](docs/screenshots/2026-11-29-03-off-route.png) | ![Reverse ghost ride showing a recomputed next turn](docs/screenshots/2026-11-29-04-reverse-turn.png) | ![Sensors tab with the shared interval, Don't scan/save selected and the Recording off · live values may still show, but nothing is scanned or saved line](docs/screenshots/2026-12-05-22-settings-sensors-off.png) |

| Prepare route offline | Preparing in the background | Offline pack manager |
| --- | --- | --- |
| ![Prepare dialog with Standard/Turn-focused detail, theme, estimate and tuning](docs/screenshots/2026-11-29-10-prepare-offline.png) | ![Background preparation showing map tiles saved and previews warming](docs/screenshots/2026-11-29-12-offline-preparing.png) | ![Grouped real route pack showing segments, size, cap, strategy, tuning and date](docs/screenshots/2026-11-29-07-offline-packs.png) |

| Ride history (ghost-ride sample) | Ride detail with speed chart | Battery-saving ride settings |
| --- | --- | --- |
| ![Ride history with distance, moving time, average and actions](docs/screenshots/2026-11-29-16-ride-history.png) | ![Ride detail chart and COROS sync status](docs/screenshots/2026-11-29-17-ride-detail.png) | ![Ride settings with popup/notification switches, volumes and 5 s / 3 s / 1 s GPS rate](docs/screenshots/2026-11-29-09-power-settings.png) |

| COROS not connected (no account on test device) |
| --- |
| ![COROS dialog showing the not-connected state with a link to Settings](docs/screenshots/2026-11-29-15-coros-not-connected.png) |

## Getting started

### Prerequisites

- JDK 21 (the build sets `JAVA_HOME` below, or use any JDK 21+).
- Android SDK with platform **API 35** installed.
- (Optional) a physical Pixel/other phone for on-device testing; tests also run
  on the API 35 emulator image.

### Build

Set up environment and build debug APK:

```bash
# pick a JDK 21 (adjust path to your installation)
export JAVA_HOME=$HOME/.local/opt/jdk-21.0.12+8
export PATH=$PATH:$HOME/Android/Sdk/platform-tools

./gradlew :app:assembleDebug
```

Output: `app/build/outputs/apk/debug/app-debug.apk`

Install on a connected device/emulator:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

#### Flash to your phone

Copy-paste build + install to the phone over USB (`adb -d` targets the single
USB-connected device; see `adb devices` — a phone may show as `unauthorized`
until you accept the debug prompt on it):

```bash
export JAVA_HOME=$HOME/.local/opt/jdk-21.0.12+8
export PATH=$PATH:$HOME/Android/Sdk/platform-tools

./gradlew :app:assembleDebug
adb -d install -r app/build/outputs/apk/debug/app-debug.apk
```

Never skip the `assembleDebug` — the APK under
`app/build/outputs/apk/debug/` can be stale from an earlier build.

### Run

1. Launch **Crazy Capy Randonneur**.
2. Grant **location** permission (needed for GPS navigation and to place your
   arrow on the map).
3. Import a route: share a `.gpx`/`.tcx`/`.kml` file with the app, or tap
   **Import**. You should see the route line on the map. Later reloads are one
   tap under **Routes** (your saved library).
4. Tap **Navigate** to start real GPS navigation, or use **Settings → Ghost
   ride** to simulate riding the route so you can hear the voice guidance
   without moving. In the start dialog you can flip **Reverse direction** to
   ride it backwards.

While ghosting, use the **+/−** buttons to tune the pace (time scale and
cruise speed) and the **radar** button to turn the simulated rear-radar on/off
mid-ride; hit **Reverse dir** to turn around, and **Stop** to finish. Stop
anywhere and a banner offers to **Resume** the ride from where you stopped.

Voice guidance needs the device TTS engine (usually installed by default).

---

## Testing

### 1. Unit tests (JVM, fast)

```bash
export JAVA_HOME=$HOME/.local/opt/jdk-21.0.12+8
./gradlew :app:testDebugUnitTest
```

Covers the pure-Kotlin core: GPX/TCX/KML parsing, track math, turn detection,
guidance engine (advance notices, near-turn, go-straight, off/back-on-route
hysteresis and return bearing, reverse-direction turn sequences, arrival),
phrase generation and the route simulator. No device needed.

### 2. Instrumented tests (device/emulator)

```bash
export JAVA_HOME=$HOME/.local/opt/jdk-21.0.12+8
./gradlew :app:connectedDebugAndroidTest
```

Runs on **every attached device/emulator** (physical phone + AVD if both are
connected). Includes the **ghost ride** tests
(`app/src/androidTest/.../GhostRideTest.kt`): a forward full-ride from the GPX
start, a **reversed** full-ride back to the original start, and a ride that
**resumes mid-route** via `seedAlong` rather than from the start. Each feeds
the synthetic fixes ~90× faster than real-time through the `NavigationService`
fix pipeline and asserts arrival with turn announcements.

> The ghost ride is headless – it feeds fixes straight into the engine and
> voices, it does **not** pop up the map UI. To *see* the map while ghosting,
> use the app’s **Ghost** button instead.

### 3. Manual / on-device

- **Real ride:** import a route, hit **Navigate**, ride. With the screen on you
  see your position arrow + track; put the display to sleep and voice keeps
  guiding.
- **Ghost ride**: from **Settings → Ghost ride** – the map follows the fast
  simulated rider so you can watch the heading arrow move, and the camera only
  recentres when you drift ~30% from the screen centre. Speed it up/down, flip
  direction, or resume a stopped ride from the banner.
- **Settings**: the gear icon (bottom-right) opens a full-screen tabbed screen
  (**Ride**, **Sensors**, **Connections**, **Maps & storage**, **Debug &
  About**) with close and system-back support. Ride options toggle the
  next-turn popup, the per-second notification (battery savers) and audio
  ducking; set the **turn-beep** and **navigation-voice** volumes (0 = off);
  toggle the **Prepare routes offline** prompt; manage downloaded offline map
  packs (delete one or all, total vs cap, expired flags) and clear all route
  preview caches; set the offline theme default, storage cap and pack expiry;
  the **Sensors** tab sets one shared HR/cadence/power recording interval
  (1/2/5/10 s, default 2 s, Same as GPS or Don't scan/save), shows the current
  recording mode and makes it explicit that **Don't scan/save** still allows
  already-connected sensors to show live values but writes nothing, and shows
  heart-rate and cadence/power status
  (permission, Bluetooth, saved/auto-reconnect, connecting, connected or error)
  with scan, connect-saved and explicit disconnect; manage your saved routes; start a
  **ghost ride**; and reach the app-version/about section plus
  the **Open-source licenses** viewer. **Settings → COROS** connects the optional
  read-only integration: choose Auto/EU/US/CN, Connect (opens the COROS sign-in
  page), Cancel while waiting, or Disconnect; once connected, **COROS data**
  shows the latest completed activity (with lap summary) plus recent
  activities, HRV, recovery and planned workouts (today's or the next relevant
  one, with an Open COROS app action). Saved rides gain a small
  **COROS** badge when matched; open a ride to see the overlap, contributed
  metrics, HR zones/laps and to retry the match.

### 4. Golden screenshot verification (hacker option)

The map uses MapLibre+OpenFreeMap; with the debug apk installed you can verify
rendering via `adb exec-out screencap` and pixel analysis (see
`PLAN.md` for the technique).

---

## Project layout

| Path | What it is |
| --- | --- |
| `app/src/main/java/.../gpx` | GPX/TCX/KML loading, track/waypoint model, GPX writer (`GpxWriter`) for the saved-routes library |
| `app/src/main/java/.../nav` | Guidance core: `NavEngine`, `TurnFinder`, `PoiTracker`, `Geo` (pure Kotlin, unit-tested) |
| `app/src/main/java/.../voice` | Spoken phrases |
| `app/src/main/java/.../service` | Foreground `NavigationService`: GPS, ghost-ride driver, TTS (audio-focus ducking), wake lock, living notification |
| `app/src/main/java/.../state` | `RideStore` (shared app state), `RouteStore` (on-device route library + settings/last-ride persistence), `RideMode` |
| `app/src/main/java/.../ble` | BLE heart-rate (`0x180D`) and cycling cadence (`0x1816`) / power (`0x1818`) providers, parsers and reconnect policy |
| `app/src/main/java/.../coros` | Optional COROS: region endpoints, browser OAuth (CLI login + PKCE), MCP client, Keystore-encrypted token store, read-only data controller, post-ride overlap matcher/enrichment |
| `app/src/main/java/.../cache` | Prepare route offline: corridor map pack, turn-image generation, storage, tile warm, anchor projection |
| `app/src/main/java/.../sim` | Ghost ride simulator |
| `app/src/main/java/.../ui` | Compose overlays: HUD + next-turn preview, off-route ack, dialogs |
| `app/src/main/java/.../radar` | Rear-radar client: binding, the rider's grant, the shared target model and its projection |
| `app/src/main/{aidl,java}/es/jjrh/bikeradar/ipc` | The overlay app's contract, copied unmodified under its Apache-2.0 licence |
| `app/src/androidTest` | Instrumented ghost-ride test + assets |
| `PLAN.md` | Live development plan / status |

---

## Tech stack & data

- **Language/UI:** Kotlin, Jetpack Compose (Material 3).
- **Maps:** MapLibre Android SDK (BSD-2-Clause), tiles by
  **OpenFreeMap** (MIT / [ODbL](https://opendatacommons.org/licenses/odbl/)
  map data © [OpenStreetMap](https://www.openstreetmap.org/) contributors),
  attribution shown automatically by MapLibre.
- **Parsing:** kXML2 for XML routes.
- **CI-lite:** Gradle 8.13, AGP 8.13, Kotlin 2.1.21.

---

## Codebase

- **Cross-app interface files** (`app/src/main/aidl/es/jjrh/bikeradar/ipc/` and
  `app/src/main/java/es/jjrh/bikeradar/ipc/`): the contract shared with the
  optional
  [android-bike-radar-overlay](https://github.com/partymola/android-bike-radar-overlay)
  app. That project licenses these six files **`Apache-2.0`** so a consumer can
  copy them, and they are copied here unmodified, keeping their own header and
  copyright line. They are synced to upstream release **v1.12.2** (comment-only
  changes, cross-app wire `VERSION` 1 unchanged), and are the only source files
  under `com/crazycapy/` and `es/jjrh/` that this project did not write; see
  [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for everything else the app
  ships.

---

## License & third-party notices

- **This project** is licensed under the **Apache License 2.0** – see
  [LICENSE](LICENSE). Every source file carries an SPDX header
  (`SPDX-License-Identifier: Apache-2.0`).
- **Cross-app radar contract** (`app/src/main/aidl/es/jjrh/bikeradar/ipc/` and
  `app/src/main/java/es/jjrh/bikeradar/ipc/`): six files copied from the overlay
  app, which licenses them `Apache-2.0` for exactly that purpose, synced to
  upstream v1.12.2. They keep their own header and copyright line, as
  Apache-2.0 asks. They also have to
  stay in the `es.jjrh.bikeradar.ipc` package: AIDL checks the interface name
  on every call, and on the listener a mismatch throws inside this process
  rather than the other one, so the stream would simply never arrive.
- **Third-party components** (MapLibre, OpenFreeMap/OSM, AndroidX, Compose,
  Kotlin, kXML, Gradle, AGP, JUnit, …) and their licenses are listed in
  [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md). The same file is bundled
  into the app (`assets/notices/`) and readable at
  **Settings → Open-source licenses** at any time.
- **Optional overlay app** ([android-bike-radar-overlay](https://github.com/partymola/android-bike-radar-overlay))
  is **GPL-3.0-or-later**, whereas Crazy Capy is **Apache-2.0**. No
  GPL-licensed code is in this APK: the only files taken from that project are
  the six Apache-2.0 contract files above. That project also publishes an
  additional permission under section 7 of the GPL
  ([`additional-permission.txt`](https://github.com/partymola/android-bike-radar-overlay/blob/main/additional-permission.txt))
  covering an app that communicates with it solely through that interface.

Attribution requirement: the app keeps MapLibre’s attribution control visible
(“OpenFreeMap © OpenMapTiles, Data from OpenStreetMap”), as required by the
OpenFreeMap / OSM terms; do not hide it in modified builds.

---

## Contributors

- **Zingo Andersen** ([@zingo](https://github.com/zingo)) — project maintainer
- **JJ del Rio** ([@partymola](https://github.com/partymola)) — rear-radar
  contract and IPC integration

## Releases

### v0.2.0 — 2026-10-11

- **Android 13+ support** — lowered `minSdk` 34 → 33 (`targetSdk`/`compileSdk`
  stay 35); verified on a DOOGEE T20Mini running Android 13.
- **Reproducible power baseline** — a committed reference table now covers two
  devices (Wacom DTHA116 / Android 14 and DOOGEE T20Mini / Android 13). Report
  rows carry the app **version** and **date**, so a measurement can be matched to
  the code that produced it — bump `versionName` for a power-affecting change.
- **Power-test tooling** — `tools/ghost-power-run.sh` now snapshots and restores
  the device settings it changes (via the new `tools/device-state.sh`), so a test
  device is left exactly as it was, even if a run is interrupted.
- Docs refreshed (README, PLAN, AGENTS, `tools/README.md`).

### v0.1.0

- First working shape: voice-first, offline GPX/TCX/KML navigation with a
  screen-off foreground service; dark OLED map by default; pre-cached turn
  previews; 3×2 HUD with a north-up turn preview; map scale bar & compass;
  speech-marker debug overlay; ghost-ride simulator; rear-radar (BLE) support.

## Status

See [PLAN.md](PLAN.md) for the live milestone list and “next move” notes.
