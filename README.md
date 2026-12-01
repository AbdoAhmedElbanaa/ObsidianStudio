# Obsidian Studio

**Obsidian Studio** is a native Kotlin + Jetpack Compose **Material 3 Expressive** kernel manager, hardware telemetry dashboard, battery/charging power lab, and diagnostic reporting suite built specifically for **Obsidian Kernel** (`miatoll` / Qualcomm SM6250, Linux `4.14.357-Obsidian-v1` / `5.15.207-Obsidian`).

## Highlights

- **Obsidian AI Engine (v1.1.0 — Dual-Layer On-Device Real-Time AI)**:
  - **In-Kernel Fixed-Point Classifier (`/sys/kernel/obsidian_ai/`)** + **Userspace `16→24→6` MLP Neural Network** (< 25µs inference, 100% offline, auto-pauses on screen-off for zero deep-sleep drain).
  - **Actionable Heads-Up Prompts**: Detects Gaming, Heavy Compute/Dev, Predictive Thermal Stress (`dT/dt`), and Low Battery in real time with 3 direct notification actions (*Boost Now* / *Always Auto* / *Dismiss*) and **Online Feedback Learning** synced to kernel Q10 weights.
  - **Dedicated AI Hub & Standalone AI Settings Page**: Live 6-class probability bars, 4 operating modes (*Smart Hybrid*, *Advisory Prompt*, *Full Auto Silent*, *Monitor Only*), confidence/hold/exit-restore/cooldown sliders, Gaming Pack (including Auto Bypass Charging while plugged in), Smart Time-of-Day Schedules (Night Quiet / Work / Gaming Prime), Learned App Memory, and Live Discovery Timeline.
- **Material 3 Expressive & Bilingual UI**: Full **Arabic (RTL with embedded Expo Arabic 5-weight font)** and **English (LTR)** with instant in-app switching, **Obsidian Dark**, **Pure AMOLED Black**, **Dynamic Material You**, and **Light** themes.
- **Live Mission-Control Dashboard**: Single-roundtrip batched `libsu 6.0` telemetry reader (< 15ms/tick) driving live Canvas Bezier graphs, radial gauges, per-core LITTLE (`0–5`) & BIG (`6–7`) bar meters, Adreno 618 GPU load, RAM/ZRAM ratio, MGLRU, PSI stalls, power wattage, thermal peaks, and network RX/TX rates.
- **Complete 10-Subsystem Kernel Tuning**:
  1. **CPU & 14-Governor Studio**: Categorized picker + dynamic per-policy `sysfs` parameter editor for all 14 Obsidian governors (`gaming`, `devkit`, `schedhorizon`, `pixutil`, `schedsave`, `elementalx`, `alucard`, `schedutil`, `interactive`, `ondemand`, `conservative`, `performance`, `powersave`, `userspace`), per-core hotplug, `time_in_state`, CPU Input Boost, MSM Performance, CPU Idle (`menu`/`teo`), SchedTune, UCLAMP & scheduler sysctls.
  2. **Adreno 618 GPU (KGSL) & Devfreq Buses**: Min/Max MHz, power levels, gaming locks (`force_no_nap`, `throttling`, `idle_timer`), and DDR/LLCC/Memlat Devfreq bus governors.
  3. **Memory, ZRAM & MGLRU**: Live `mm_stat` ratio, safe ZRAM reconfiguration (`lz4`, `lz4kd`, `lz4hc`, 1–6 GB), MGLRU bitmask + `min_ttl_ms`, PSI monitors, `compact`, `drop_caches`, and full `/proc/sys/vm/*` controls.
  4. **Display (KCAL & Anti-Flicker) & AW8624 Haptics**: Live RGB/Sat/Val/Cont/Hue KCAL preview + 5 presets, DC Dimming / Anti-Flicker, and AW8624 haptic gain/LRA diagnostics + interactive pulse tester.
  5. **Storage I/O, F2FS & TCP Network**: Block schedulers, `read_ahead_kb`, `nr_requests`, F2FS tunables, `FSTRIM`, TCP congestion (`bbr`, `cubic`, `westwood`), `qdisc`, BPF JIT & WireGuard inspection.
  6. **Thermal Matrix**: Live color-coded searchable grid of all `thermal_zone*` sensors + live curve + Xiaomi `sconfig` profile switcher.
  7. **Obsidian Integrity & Raw Sysfs Explorer**: KazeSU / SuSFS / NoMount / SELinux inspector, Raw `/sys` & `/proc/sys` bookmarked editor, Root Script Studio, and Session Change Audit Trail with one-tap Rollback.
- **Battery & Power Lab**: Real battery health % (`charge_full / charge_full_design`), cycle count, Bypass Charging (`input_suspend`), max charge current cap, background **Smart Charge Guard** (auto-stop/resume + thermal cutoff), SQLite SOT/Drain analytics, and top kernel wakelocks.
- **Profiles & Automation**: 5 curated Obsidian profiles (*Gaming Pro*, *Dev & Compile*, *Daily Smooth*, *Ultra Battery*, *Stock Obsidian*), custom JSON import/export, Per-App auto-profile watcher, Apply-on-Boot with **Boot-Loop Safety Guard**, and Quick Settings Tiles.
- **Diagnostic Reports & `dmesg` Viewer**: One-tap exportable **Markdown**, **JSON**, and **HTML** audit/battery/stability reports + live filterable `dmesg` viewer.

## Building

```bash
./gradlew testDebugUnitTest assembleDebug assembleRelease
```

Requires JDK 21+ and Android SDK 37 (`compileSdk = 37`, `minSdk = 29`).
