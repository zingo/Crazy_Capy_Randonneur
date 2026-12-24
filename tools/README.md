# Developer tools

Developer-only helpers. Nothing here ships in the APK. This is the index and
reference for everything under `tools/` and the agent commands/skills under
`.agents/`.

- [Power measurement toolkit](#power-measurement-toolkit)
  - [The meter](#the-meter)
  - [`avhzy-monitor.py`](#avhzy-monitorpy)
  - [`ghost-power-run.sh`](#ghost-power-runsh)
  - [Device state — `device-state.sh`](#device-state--device-statesh)
  - [`power-report.sh` and baselines](#power-reportsh-and-baselines)
  - [Consistency and trust](#consistency-and-trust)
  - [Meter protocol notes](#meter-protocol-notes)
- [Emulator helper](#emulator-helper)
- [Agent commands and skills](#agent-commands-and-skills)
- [Adding a tool](#adding-a-tool)

---

## Power measurement toolkit

Compare battery/power draw between app builds, settings or other apps. The
meter sits inline between a USB power source and the device under test; the
scripts drive a repeatable ghost ride on the device while logging power.

### The meter

An AVHzY / YK-Lab **"Shizuku"** USB power meter (Korona YK003C, CT-3, Power-Z
KT002, …). It exposes a USB-CDC serial port (`/dev/ttyACM0`) and streams
~1 kHz samples; power is `voltage × current` and timestamps come from the
meter's own microsecond clock. `avhzy-monitor.py` auto-detects it by device name
(`korona`/`yk003c`/`shizuku`), falling back to the first `/dev/ttyACM*`; override
with `--port`. Requires `pyserial`.

A run from `ghost-power-run.sh` lands in `data/power/<tag>/` (committed); the
standalone `record` writes to the git-ignored `power-runs/`, condensed to 300 s
chunks by default.

### `avhzy-monitor.py`

The recorder and analysis engine.

```bash
# Record for 60 s to a CSV under power-runs/
./tools/avhzy-monitor.py record --label baseline --duration 60

# Compare runs side by side (label, start, screen %, avg/median/max W, mWh,
# mWh/h, and % change vs the baseline)
./tools/avhzy-monitor.py compare 'data/power/*/*.csv' --baseline baseline

# Prefix windows: the first 10 min / 30 min / 2 h / 4 h of a longer run
./tools/avhzy-monitor.py windows power-runs/<run>.csv \
    --durations 600,1800,7200,14400 --labels nano,small,medium,long
```

Subcommands: `record`, `compare`, `windows`, `report`, `diff`, `promote`,
`condense`.

`record` prints a live `V / A / W` line to stderr; the summary and CSV path go
to stdout. `--warmup SEC` (default 1) discards the start. CSV columns:
`timestamp_us,elapsed_ms,voltage_v,current_a,power_w`, with `#` header lines
carrying label/note/port/start time and run metadata (preset, screen %, speed,
start km, map mode, brightness, battery, device, app version).

**Condensed output.** At 1 kHz a raw run is ~45 KB/s (~2.7 MB/min, ~1.4 GB for
an 8.5 h `ultra`). Pass `--chunk SECONDS` (default **300**) to `record` and it
still samples at 1 kHz but writes one row per chunk of `n, sum_w, sum_w²,
min_w, max_w, on_n, sum_v, sum_a, wh` — so peaks are kept and mean/sd/min/max/
energy are exact. 5 min divides every preset window (fast 5, nano 10, small 30,
medium 120, long 240 min) evenly, so window boundaries land on chunk boundaries
and the windowed numbers come out the same as raw; files shrink ~1000×
(~1 KB per 10 min). `--chunk 0` writes raw 1 kHz rows as before. `condense`
shrinks existing raw CSVs the same way (`condense 'power-runs/*.csv'`). All
analysis (`compare`, `windows`, `report`) reads either format transparently.
Mean, min, max, energy and on % are exact for condensed files; the **median is
not recoverable** (a duty-cycled median needs the per-sample distribution) and
shows as `-`.

`compare` columns include `mWh` (total energy) and `mWh/h` (mean power × 1000,
time-normalised so different-length runs compare directly), plus `vs base`.

### `ghost-power-run.sh`

Automates a full run: pushes a route, brings the app to the foreground, starts a
ghost ride over adb, records power for a fixed duration while cycling the screen
to a target on-percentage, then stops and prints the report.

Presets set ride length, screen-on percentage and ghost speed. All but `fast`
use 15% screen at 20 km/h, so a longer run's prefix windows line up with the
shorter presets:

| preset | ride | screen on | speed |
|---|---|---|---|
| `fast` | 5 min | 100% | 40 km/h |
| `nano` | 10 min | 15% | 20 km/h |
| `small` | 30 min | 15% | 20 km/h |
| `medium` | 2 h | 15% | 20 km/h |
| `long` | 4 h | 15% | 20 km/h |
| `ultra` | whole route | 15% | 20 km/h |

```bash
tools/ghost-power-run.sh --label baseline --preset fast      # quick smoke test
tools/ghost-power-run.sh --label medium-run --preset medium  # 2 h, 15% screen
tools/ghost-power-run.sh --label whole-route --preset ultra  # ~8.5 h
tools/ghost-power-run.sh --label custom -d 900 --screen-percent 25 --light
tools/ghost-power-run.sh --label x --preset ultra --dry-run  # preview, no run
```

Each run now **cold-starts the app** (`am force-stop` before launch) so persisted
settings are actually loaded, and records the loaded GPS interval, radar/sensor
settings and preview-cache file count in the run metadata. The meter is waited
for and recorder startup retried up to 3 times if USB enumeration is briefly
missing.

The raw summary at the end includes warm-up; use the **trimmed report** printed
under `=== trimmed report ===` (warm-up excluded, with measured screen-on % and
flags) for comparisons. The script also prints measured screen-on and warns if it
differs from the target by >2 points, or if the battery ended at 100%/USB-full
(charge-limited). Compare only runs with matching actual duty and non-`charge`
flags.

Key flags: `--preset`, `--duration`, `--screen-percent`, `--screen-period`,
`--start-km`, `--brightness`, `--volume`, `--chunk`, `--time-scale`, `--speed`,
`--reverse`, `--light`, `--gps`, `--experiment NAME`, `--device SERIAL`, `--pin`,
`--wait-charge`, `--allow-charging`, `--out DIR`, `--no-compare`, `--dry-run`.

Default route: `tools/routes/ystad-onnekoppinge-harlosa.gpx` (~170 km,
exported from RideWithGPS). Every run starts at the same point along the route
(`--start-km N`, default `0`), so the map draws the identical area between runs.

Notes:
- Requires the **debug APK**: it uses `DebugControlReceiver`, a debug-only adb
  hook (`app/src/debug/`) that loads a GPX and starts/stops a ghost ride. It is
  absent from release builds.
- **Unlocking.** A secure lock screen shows after wake, hiding the app and
  blocking the foreground-service start/stop. The script adds the app to the
  battery-optimization allowlist
  (`dumpsys deviceidle whitelist +com.crazycapy.randonneur`), which alone lets
  the ride run while locked. To have the screen-on phase actually show the app,
  either set the device's **Screen lock to None** (best for a dedicated test
  device) or pass a PIN with `--pin 1234` / `SCREEN_PIN=1234` (a pattern lock
  can't be entered this way).
- `--screen-percent 100` keeps the screen on; `0` keeps it off. Screen off is
  the biggest single lever on power, so test both.
- **Brightness** is forced to manual mode and set to `--brightness PCT`
  (percentage 0-100, default **70%** — a sensible daylight/riding level) via
  `settings put system screen_brightness`. Pass `--brightness off` to leave the
  device's current setting alone. The applied value is recorded in the report's
  `bright` column.
- **Volume** (the `STREAM_MUSIC` the TTS voice and beeps use) is set once at the
  start and then left alone, and recorded in the `vol` column. Default **20%**
  (= 3/15 on this device); override with `--volume PCT` (0-100) or `--volume
  off` to leave the device untouched. adb's `--set` is a no-op here, so volume
  is set by paced volume key events until the target index is reached.
- The recording stops the moment the ride time is up, so wake/stop overhead
  doesn't dilute the measurement.
- **Warm-up.** Some devices keep the display lit for a couple of minutes while the
  app loads at startup, which inflates the `on %` of a duty-cycled run. `--warmup
  SEC` discards the first SEC seconds (default **180** for duty-cycled runs, `0`
  for 100%-screen) and the ride is extended by the same amount so the measured
  window is still the full `DURATION`.
- **Real-GPS mode (`--gps`).** Instead of the ghost simulator, start a real-GPS
  ride and drive it with an adb mock-location provider playing the same route
  (`tools/mock-route.sh`), so the app follows it through its *normal* navigation
  path (the debug hook gained a `START_GPS` action for this). Needs
  `ACCESS_FINE_LOCATION` granted on the device.
- **Experiments (`--experiment NAME`).** Tag a run with a free-text name — it's
  recorded in the CSV and shown in the report's **`exp`** column (and is part of
  the row identity), so experimental runs sit alongside, and stay distinct from,
  the proper baseline.
- **Charging-trimmed averages.** The meter reads USB input, so when the device
  top-offs mid-run those chunks overstate the app. The report drops chunks flagged
  as charging (>~1.2 W for a duty-cycled run) from the average and marks the row
  `charge` in `flags` — so A/B comparisons stay honest on a device that
  re-charges. (It's about *consistency* for code changes, not absolute accuracy.)
- **`--recharge-check` (option 1).** After the measured window, stop the app and
  keep the meter running until the battery returns to its start level — the total
  `mWh`/energy is then what the run took out of the battery, an independent
  cross-check on the trimmed average. Slow (refill time), so use it sparingly.
- **Screen-state sidecar.** Every run also records the *real* display on/off
  state (`tools/screen-state.sh`) into a per-run file next to the CSV, and the
  report derives `on %` from it rather than a fixed power threshold — so a
  low-draw screen-on state (e.g. real-GPS mode, ~1.1 W) isn't mis-read as "off".
  This is app-agnostic and is how any other nav app would be measured too.

### Device state — `device-state.sh`

A run changes on-device settings (brightness, media volume, stay-awake,
screen saver, wake gestures, the app's battery whitelist). `device-state.sh`
snapshots them so the device can be put back exactly as it was:

```bash
tools/device-state.sh show                       # print the live values
tools/device-state.sh save                        # snapshot -> power-runs/device-state-<serial>.env
tools/device-state.sh restore                     # re-apply the snapshot
```

`ghost-power-run.sh` calls `save` before touching anything and `restore` on
exit, so a normal run leaves no trace. **If a run is interrupted**, the
per-device file (`power-runs/device-state-<serial>.env`, git-ignored) is left
behind — restore later with `tools/device-state.sh restore` (the file records
which settings and values to put back). Pass `--keep-state` to skip the
automatic restore and leave the file in place on purpose. Captured keys:
`screen_brightness[_mode]`, `screen_off_timeout`, `volume_music`,
`stay_on_while_plugged_in`, `ambient_{touch,tilt}_to_wake`,
`screensaver_enabled`, `double_tap_to_wake`, `wake_gesture_enabled`, and whether
the app is on the deviceidle whitelist. Missing/`null` values are restored by
deleting the key.

### `mock-route.sh` — power-test *other* apps

`ghost-power-run.sh` drives this app's own ghost engine (perfect for measuring
this project standalone). To measure a **third-party** navigation app you need
the whole device to move — that's `mock-route.sh`: it plays a GPX as a **mock GPS
location** over adb (no root), so *any* app sees the device riding.

```bash
# start the other app + its navigation, then (with the meter recording):
tools/mock-route.sh --speed 20 --hz 1        # whole default route at 1 Hz
tools/mock-route.sh -r loop.gpx -d 600 --hz 2
tools/mock-route.sh --dry-run                # print the plan only
```

It grants the adb shell the mock-location appop
(`appops set --uid 2000 android:mock_location allow`), registers a `gps` test
provider (`cmd location providers add-test-provider gps`), feeds the interpolated
route via `set-test-provider-location` at the chosen rate, and removes the
provider on exit (`--keep` leaves it). The mock fix propagates to the **fused**
provider, so all apps see it (fixes carry `isMock=true`; a few apps warn on that).

Rate: default **1 Hz** (the Android/fused norm — at 20 km/h ≈ 5.5 m per fix).
Slower (0.2–0.5 Hz) is fine and lighter on the host. Keep the rate **identical**
across the apps/runs you compare — the callback rate drives wakeups and map
recentering, so it changes the measured power. (A mock provider delivers at the
rate *you* push, whereas a real device delivers at the rate the *app* requested.)

Note: the Wacom DTHA116 has **no GNSS** (only network/fused), so there's no real
GNSS radio power to reproduce on it — mock is the only way to drive a route.

**Measuring any other nav app, app-agnostically.** Start that app and its own
navigation, then run the three generic pieces together: `mock-route.sh` (drive
it), `screen-state.sh` (record the real display state), and
`tools/avhzy-monitor.py record --meta screen_log=… ` (the meter), tagging the run
with a `--meta experiment=NAME` — the report then shows it as an `exp`-tagged row
right next to this project's rows. For this project's *own* app,
`ghost-power-run.sh --gps` wires all of that together for you.

### `power-report.sh` and baselines

`docs/power/baseline.md` (plus `.txt` and a colour-coded, sortable `.html`) is the
committed reference table; the HTML is published by GitHub Pages at
**<https://zingo.github.io/Crazy_Capy_Randonneur/power/baseline.html>**.
`tools/power-report.sh` builds a local report from the committed runs
(`data/power/*/*.csv`), merges it into the baseline (so it stays a full table),
diffs the two, and can promote the local report to become the new baseline — all
driven off the `.md` files:

```bash
tools/power-report.sh                                # all committed runs (data/power/*/*.csv)
tools/power-report.sh 'data/power/*/*nano*'          # just nano runs
tools/power-report.sh 'data/power/*/*' --promote     # accept as the new baseline
```

Under the hood (all in `avhzy-monitor.py`):

```bash
avhzy-monitor.py report 'data/power/*/*.csv' -o docs/power/baseline.md --title "official baseline"
avhzy-monitor.py diff docs/power/baseline.md docs/power/baseline.md
# (power-baseline.sh is the one-command wrapper: data/power/*/*.csv -> docs/power/baseline.{md,txt,html})
```

The report is written as `power-runs/latest.md`, `.txt`, and a **colour-coded,
click-to-sort `latest.html`** (level = hue, light/dark = tone) — all generated
together, so `power-report.sh` and the baseline get the HTML view for free.
Each row is identified by its setting — `label` + `device` + `version` + `screen` /
`bright` / `speed` / `start` — so `diff` shows only real changes (added / removed /
changed, with Δ W and Δ %). Because the identity includes the device, **one
baseline can hold several devices at once**: a T20Mini `fast (dark)` row no longer
overwrites the Wacom one. The `version` column comes from `git describe`
(`# app_describe`), so it reads exactly like the tag: **`<tag>`** at the release
tag, **`<tag>-N-g<sha>`** when built past it, **`-dirty`** with uncommitted
changes. **Bump the tag for a power-affecting change.** Because it's part of the
row identity, patched runs stay distinct from the clean release (no extra git
column). `date` is the most recent run's date (from the CSV's `# started` header,
or the file's mtime if absent). The `on %` column is the
fraction of the run measured above 1 W; it should track the `screen` target and
reveals harness glitches (e.g. a screen that never slept reads ~100%). The report
**auto-excludes any level whose `on %` is more than ~6 points off the target**, so
a drifted run is dropped from that level (but still contributes to the shorter
levels whose window was clean). It **also drops charging-contaminated runs**: for
a duty-cycled level, any chunk (or window) whose mean power is far above the
expected off+on level — or over a ~1.2 W ceiling — means the device re-activated
its charger mid-run and silently inflated the average (a screen-state `on %` of
~15 % won't catch that, so this check is separate). The
`device` column is auto-detected (`ro.product.manufacturer` + `model`, Android
version) so runs from different phones/tablets stay distinguishable, and the
`bright` / `vol` columns record the screen brightness and media volume used.

**Reading the stats columns** (for judging a change from a re-run):
- `avg W` is the mean of the runs and `sd W` / `cv %` their **run-to-run** spread —
  this is the row's noise floor.
- `min W` / `med W` / `max W` are the lowest / median / highest **run** (whole-run
  means) — the range of the series, *not* values inside a single run. With `n=1`
  they equal `avg W` and `sd W` is `0`.
- `peak W` / `floor W` are the worst and lowest **instantaneous** sample across the
  runs — **diagnostics only**: `peak` flags transient anomalies, `floor`
  approximates the device's idle (screen-off) floor. Neither is meaningful for
  comparing builds across devices.
- `exp` is the run's `--experiment` tag (`-` for baseline runs) and is part of the
  row identity, so experiments and proper runs never overwrite each other.
- `batt` is the net battery-level drop over the window (mean across runs), read at
  the end of the measured window — a cross-check on `mWh` and a hint that a run
  charged mid-way (level barely moved). Coarse (integer %), so only meaningful on
  long runs; `-` for runs recorded before it was added.
- `on %` is the mean screen-on fraction (the validity gate). When a run has a
  screen-state sidecar it's computed from the **real display state**; otherwise it
  falls back to the fraction of the run above 1 W. `flags` is `ok`, or `Ngap` when
  a run had time gaps (a device/USB drop-out).
- To call a change **real**, compare `avg W` against the spread: for 1-before /
  1-after the uncertainty is ≈ `sd W`·√2, so only differences bigger than ~2× that
  are convincing. More repeats (n≥3) sharpen this a lot.

**Repeated runs are grouped by label.** Run a scenario N times with the *same*
`--label` and the report collapses them into one row: `n` = number of runs,
`avg W` = mean, `sd W` / `cv %` = run-to-run spread. Use distinct labels
(`small-r1`, …) to keep them as separate rows.

**Runs accumulate by setup.** The report groups runs by their settings (device,
mode, screen %, brightness, speed, start — volume is recorded but not part of
the key) and emits one row per preset level (`fast`/`nano`/`small`/`medium`/
`long`/`ultra`). This same setting identity is the row key for merge/`diff`, so
mixing devices in one report is safe. Every run long enough to cover a level contributes: its first N
seconds for a shorter level, or the whole run for the matching/longest one. So a
batch of `small` runs plus one `ultra` gives `nano`/`small` with
`n = small + ultra` while `medium`/`long` keep `n = medium` / `1`.

Keep the CSVs (don't delete them) and rerunning the report over them accumulates
more and more runs:

```bash
for i in $(seq 1 10); do tools/ghost-power-run.sh --label small --preset small; done
tools/power-baseline.sh                               # nano/small/medium/... accumulate
```

### Reproducibility

Everything here is scripted — **no manual number-crunching, no AI in the loop**.
A measurement is one command, and the table is one command; both are deterministic
given their inputs. The **only** non-deterministic factor is the **device**:
charging/top-off, USB drop-outs, screen-sleep reliability and thermal. The harness
mitigates these (charge-wait, device-state save/restore, warm-up, screen-state
`on %`, charging-trimmed averages + `charge`/`Ngap` flags) and the report
drops/annotates whatever it still can't trust.

```bash
# 1. measure — by default lands in data/power/<app-version>/ (read from the
#    device), so runs go into the right version folder automatically; -o overrides.
#    Writes a matched pair: <ts>-<label>_power.csv + <ts>-<label>_screen.csv.
tools/ghost-power-run.sh --label medium --preset medium            # ghost
tools/ghost-power-run.sh --gps --experiment my-idea --preset small # real GPS via mock

# 2. regenerate the committed table (+ .txt + sortable .html), deterministically
#    (built from the committed inputs in data/power/<tag>/ — the power CSVs and
#     the screen-state sidecars they reference; add/replace a run's files there
#     and re-run. The sidecars store only state transitions, so the set is small.)
tools/power-baseline.sh

# 3. or a local report diffed against the committed baseline
tools/power-report.sh
```

The same CSVs always produce the same table; only the device changes run to run.
A human/AI may *trigger* these commands, never edit the numbers.

### Findings (by device)

**Wacom DTHA116 (Android 14)** — the baseline device. From the committed
baseline and interleaved tests:

- **Light vs dark map: no measurable difference.** An interleaved light/dark
  `nano` test gave 0.6201 vs 0.6202 W, and a matched pair of full 8.5 h `ultra`
  runs gave 0.5408 (dark) vs 0.5412 (light) W. The ~1–2% "dark is lower" gaps
  seen in non-interleaved tables are measurement drift, not the map style.
- **Typical draw** at 15% screen / 70% brightness / 20 km/h: ~0.54 W (`long`,
  `ultra`), ~0.55 W (`medium`), ~0.58–0.64 W (`small`, `nano`). 100%-screen
  `fast` (40 km/h): ~2.31 W. The display dominates (screen-off draw ≈ 0.1–0.3 W).
- **Spread:** cv 0.02–0.04% (`fast`), ~0.1% (`long`/`ultra`), ~2% (duty-cycled
  short runs).

**DOOGEE T20Mini (Android 13)** — second test device, the API 33 (minSdk) floor.
Committed to the baseline (avg W, dark / light):

| level | dark | light | note |
|---|---|---|---|
| `fast` (100% screen) | 1.5594 (n=10) | 1.7907 (n=16) | light ≈ +16% |
| `nano` | 0.4906 (n=3) | 0.4783 (n=3) | |
| `small` | 0.3983 (n=3) | 0.4011 (n=3) | |
| `ultra` | 0.5361 (n=2) | 0.5434 (n=2) | light ≈ dark |

- **At 100% screen the T20 draws far less than the Wacom** (`fast` ~1.6–1.8 W vs
  2.31 W) — different panel/SoC — but at 15% screen they converge (`ultra` ~0.54 W
  on both).
- **`fast`: light draws ~+16% more than dark** (+0.25 W) — **confirmed**, not drift
  (interleaved light n=10 vs dark n=9, +15.6%; means several sd apart). Likely the
  panel responding to bright map content. At 15% screen the gap nearly vanishes
  (`ultra` dark 0.5361 vs light 0.5434, ~+1.4%). Worth the dark default here.
- **Duty-cycled runs need `--warmup`.** The screen cycle itself works (clean 9 s on
  / 51 s off), but the app keeps the display lit ~2–3 min while it loads at
  startup — the first 300 s chunk reads up to ~50% `on`, which inflates the
  whole-run `on %` and dropped earlier `nano`/`small` runs (23–40%). The harness
  now discards the first 180 s by default for duty-cycled runs (and extends the
  ride to match), so `nano`/`small`/`ultra` come out valid (on 12–19%). Ruled out
  as causes: wake locks (none), the screen saver, doze, and wake gestures. Always
  check `on %`.
- **The T20 also intermittently drops off USB.** A mid-run replug/re-enumeration
  corrupts the reading — a replugged 30-min run read ~60% `on` with a 6 W chunk
  max. The `flags`/`peak` columns catch the worst of it; re-run if it falls off.
- **Charging top-off is hit-or-miss too** — several `fast` runs were dropped
  (on % 63–93%) because charging re-activated mid-ride; the report's auto-exclude
  drops those runs.
- **Ghost vs real-GPS (mock) agree** once charging is trimmed out. T20 (light),
  trimmed averages: `nano` 0.455 vs 0.478, `small` 0.404 vs 0.401, `long` 0.381 vs
  0.368, `ultra` 0.385 vs 0.377 W (gps-mock vs ghost) — the **mock-GPS path tracks
  the ghost simulator**. The T20 charges as much as the app draws (over an 8.5 h
  ultra the battery stayed at 100 %, `batt` +0), so the raw USB-input average is
  inflated (≈0.54 W) — the trimmed average is the truthful **≈0.38–0.39 W**. Only
  100 %-screen `fast` is unusable in GPS mode (1.19 vs 3.72 W, cv 73 %, erratic
  rendering). The screen-state sidecar keeps `on %` correct (above).

To compare two builds, run the same preset(s) for both and `diff` the rows; a
difference under ~1% is noise unless it's a stable `fast`/`long` comparison.

### Consistency and trust

From the committed baseline: `fast` repeats are extremely tight (**cv 0.03%**),
the long levels settle to ~0.1% (`long`/`ultra`), while the duty-cycled short
levels (`nano`/`small`/`medium`) spread a few percent run-to-run. Rules of thumb:

- with a stable load (fixed brightness, same route start, screen always on, or a
  long duty-cycled run) a difference **< ~0.5%** is noise;
- for short duty-cycled runs (`nano`/`small`) **~2%** can be run-to-run spread —
  take several repeats and compare means;
- anything several percent off is real — but sanity-check `on %` first: a stuck
  screen (on % far from the target) is a harness glitch, not app behaviour. The
  harness verifies each screen-off actually slept (and retries) because
  `KEYCODE_SLEEP` occasionally fails to take; `on %` still reads a few points
  above the target from wake/settle latency (e.g. ~17% for a 15% target).
- **Long duty-cycled runs can drift.** On some devices the screen re-wakes during
  the off-phase over multi-hour runs, pushing `on %` up (observed ~32% on two of
  three `medium` runs). Always check `on %` against the target and discard runs
  that are far off before comparing `avg W`. `fast` (100% screen) is immune, and
  a clean full `ultra` is possible (the committed one ran at on % 16 throughout).

`fast` is 100% screen (a stable load); 15%-cycling runs may vary slightly more.

**Control the confounds.** The meter measures USB-side power, which includes the
device's battery charge/discharge — so absolute numbers drift with battery
level, temperature and screen brightness. For build-to-build comparisons keep
these constant:

- **The device must be net-discharging.** While it is charging, the USB input is
  power-capped, so the meter reads the charger, not the app: screen-off and
  screen-on power come out identical (e.g. 2.31 W both). Every run made while
  charging is invalid. Before each run the harness measures the screen-off draw
  and, by default, **waits** until it drops below 1.5 W (i.e. the device has
  settled to net-discharging), polling every 15 s, capped at `--wait-charge SEC`
  (default **3600**; `0` waits forever). `--no-wait` fails instead, and
  `--allow-charging` skips the check. `on %` also goes to ~100% when a capped
  run slips through.
- note the battery level and set brightness explicitly (`--brightness N`, both
  recorded in the CSV metadata); run from a stable supply (ideally full battery
  on charge, but a device that is net-discharging will drift).
- the harness runs `svc power stayon true` during a run so the screen timeout
  can't cut a `--screen-percent 100` run short (explicit `KEYCODE_SLEEP` still
  turns it off in the off-phase).
- compare runs made close together; a same-day, same-battery baseline is more
  trustworthy than one from hours earlier.

### Nice to have (not done)

**On-meter Lua graph.** The meter's own screen could show a rolling power graph
(so a couple of the 60 s screen on/off cycles are visible) plus the run average
and energy in a corner. The Shizuku platform runs Lua and exposes the screen
(`meter.readPower/readVoltage/readCurrent`, `screen.fillRect/drawRect/showString`,
`sys.gTick`, `delay.ms`, `color.*`, `font.*` — see the DingoCharge-Shizuku
project for real usage). Sketch: sample `meter.readPower()` at ~2 Hz into a
rolling buffer the width of the screen (≈2 cycles at 60 s), draw it as bars, and
print `avg mWh/h = mean W × 1000` and `run Wh` in the header.

Open questions before building it:
- **Screen geometry** — C3/Korona is 240×135, but CT-3 is 128×160 and
  DingoCharge's coordinates suggest 160×128 on some units; unverified for this
  meter.
- **`.lua` vs `.lc`** — whether the firmware runs plain `.lua` from `/lua/user/`
  or needs the on-meter compiler.
- **Coexistence** — whether a running Lua script blocks the serial streaming our
  logger depends on (test needed).

Install path if pursued: mount the meter as USB mass-storage, copy the script to
`/lua/user/`, then *Left-Long → Lua Script Execute*.

### Meter protocol notes

Frames are `A5 | int32-LE length | payload | XOR checksum | 5A`. A 28-byte
sample payload is `04 00 <reqId> 00`, float32 voltage, float32 current, 8
unknown bytes, then a uint64 microsecond timestamp. Commands used: stop
(`0x07`), reset record timer (`0x0C`), start sampling (`0x09`).

---

## Emulator helper

`tools/ensure-emulator.sh` reuses a running emulator when possible, otherwise
starts one (`Capy17`, 1536 MB / 1 core, KVM hardware acceleration, nice 19)
preferring a quickboot snapshot. Resumes a paused guest before use. Startup
fails clearly if `/dev/kvm` is not writable (add the user to `kvm` or an ACL).

```bash
tools/ensure-emulator.sh            # use/create emulator-5554
tools/ensure-emulator.sh emulator-5556
```

Env: `ANDROID_HOME` (default `~/Android/Sdk`), `CAPY_AVD` (default `Capy17`),
`CAPY_EMU_MEM` (MB), `CAPY_EMU_CORES`, `CAPY_EMU_NICE`.

### Memory hygiene

Use `tools/with-emulator.sh <command>` to start the emulator, run the command,
and then stop the emulator plus Gradle/Kotlin daemons. `tools/stop-dev.sh` does
the cleanup manually and prints current memory. Set `CAPY_EMU_KEEP=1` to keep
the emulator while iterating. Gradle is capped at 2 GB and Kotlin at 1 GB in
`gradle.properties`; raise only if a build runs out of memory.

---

## Agent commands and skills

Reusable workflows live in `.agents/` and are triggered by shorthand:

| shorthand | what it does | files |
|---|---|---|
| `flash` / `/flash` | build the debug APK and install it on the device | `.agents/commands/flash.md`, `.agents/skills/flash/SKILL.md` |
| `test` / `/test` | run the test suites | `.agents/commands/test.md` |
| `pr` / `/pr` | push the current branch and open a PR against `main` | `.agents/commands/pr.md`, `.agents/skills/pr/SKILL.md` |

---

## Adding a tool

- Put scripts in `tools/` (`<name>.sh` or `<name>.py`), make them executable.
- Every source file carries the Apache-2.0 SPDX header (see `AGENTS.md`).
- Document the tool here, and keep `--help` accurate.
- Keep repo-run artifacts git-ignored (`power-runs/`, `__pycache__/`).
- Prefer small, composable scripts; the power stack separates *record*
  (`avhzy-monitor.py`), *orchestrate* (`ghost-power-run.sh`) and *report*
  (`power-report.sh`).
