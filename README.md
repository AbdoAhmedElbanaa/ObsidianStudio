# Obsidian Studio

<div align="center">

**Native Material 3 Expressive Kernel Manager, Unified On-Device AI v2.0 Orchestrator, Hardware Telemetry Dashboard, Fast-Charge & Wakelock Power Lab for Obsidian Kernel (`miatoll` / Qualcomm SM6250)**

[![Latest Release](https://img.shields.io/badge/release-v1.5.1--WakelockFast-7C4DFF?style=for-the-badge)](https://github.com/AbdoAhmedElbanaa/ObsidianStudio/releases/latest)
[![Android](https://img.shields.io/badge/Android-10%20--%2017%20(API%2029--37)-3DDC84?style=for-the-badge&logo=android&logoColor=white)](app/build.gradle.kts)
[![UI](https://img.shields.io/badge/Jetpack%20Compose-Material%203%20Expressive-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)](app/build.gradle.kts)
[![Kernel](https://img.shields.io/badge/Obsidian%20Kernel-SM6250%204.14%20%2F%205.15-FF6D00?style=for-the-badge&logo=linux&logoColor=white)](https://github.com/FinalEditing/kernel_xiaomi_sm6250)
[![Root](https://img.shields.io/badge/Root-KazeSU%20%2F%20KernelSU%20%C2%B7%20libsu%206.0-E53935?style=for-the-badge)](https://github.com/FinalEditing/KazeSU)
[![Unit Tests](https://img.shields.io/badge/Unit%20Tests-31%20%2F%2031%20Passing-2E7D32?style=for-the-badge)](app/src/test/java/com/abdoelbanaa/obsidianstudio)

[English](#english-overview) · [العربية](#النسخة-العربية) · [Full Changelog](CHANGELOG.md) · [Releases](https://github.com/AbdoAhmedElbanaa/ObsidianStudio/releases)

</div>

---

<a id="english-overview"></a>
## English Overview

**Obsidian Studio** (`com.abdoelbanaa.obsidianstudio`) is a native Kotlin + Jetpack Compose **Material 3 Expressive** control center engineered specifically for **Obsidian Kernel** (`miatoll` / Redmi Note 9 Pro `joyeuse`, Qualcomm SM6250, Linux `4.14.357-Obsidian` / `5.15.207-Obsidian`) with **KazeSU / SuSFS / NoMount**.

Every tuning action runs through a **hardened `libsu 6.0` STDIN-isolated root shell** with bounded watchdogs, automatic reconnect-and-retry, **0 ms optimistic UI updates**, and a **global floating `ActionToast` overlay** that shows live progress and morphs into verified sysfs readback with real kernel execution time (`ms`).

### Companion Ecosystem

| Component | Repository | Role |
|---|---|---|
| **Obsidian Studio (This App)** | [AbdoAhmedElbanaa/ObsidianStudio](https://github.com/AbdoAhmedElbanaa/ObsidianStudio) · [FinalEditing/ObsidianStudio](https://github.com/FinalEditing/ObsidianStudio) | Kernel manager, AI v2.0 orchestrator, telemetry, charging & wakelock lab |
| **Obsidian Kernel (`miatoll`)** | [FinalEditing/kernel_xiaomi_sm6250](https://github.com/FinalEditing/kernel_xiaomi_sm6250) | BatteryPro V2, FastChargePro (`obsidian_chg`), Wakelock Blocker v2.0, `obsidian_ai`, SuSFS |
| **KazeSU Manager & Driver** | [FinalEditing/KazeSU](https://github.com/FinalEditing/KazeSU) | Manual-hook root, stealth, KPM, SuSFS runtime verification |

---

### Core Highlights (`v1.5.1-WakelockFast`)

#### 1. Obsidian AI Engine v2.0 — Unified Cross-Subsystem Orchestrator
- **Dual-Layer Offline Inference**: Combines the in-kernel fixed-point classifier (`/sys/kernel/obsidian_ai/`) with a userspace **`16 → 24 → 6` ReLU + Softmax MLP** (`ObsidianNeuralModel`, `< 25 µs` latency, 100% offline, zero screen-off drain).
- **6 Real-Time Workload Classes**: `GAMING`, `HEAVY_COMPUTE`, `MEDIA`, `DAILY_SMOOTH`, `BATTERY_SAVER`, and safety-priority **`THERMAL_GUARD`** (skin-temp + `dT/dt` thermal slope override that always rescues genuine overheating even under 100% 3D load).
- **Unified Multi-Subsystem Orchestration (`ObsidianAiRuntime v2.0`)**: Coordinates **CPU & Profiles**, **GPU & Adreno Idler**, **Memory/ZRAM/MGLRU**, **FastChargePro / Auto-Bypass / Night Cool Charging**, **WakelockPro Safe + QTI LPM C3/C4**, **AW8624 4D Haptics**, and **Display DC Dimming** with full baseline snapshot & **1-tap Restore** (`SessionMutationState`).
- **Conflict-Free Coordination**: `ObsidianMonitorService`, Per-App switcher, Quick Settings Tiles, and 60 s drift guards respect live AI ownership flags so background tasks never fight active AI sessions.
- **Online Feedback Learning**: SQLite v3 (`ai_decisions`, `ai_app_memory` with `G/C/M` biases) syncs calibrated Q10 biases back to `/sys/kernel/obsidian_ai/weights`.
- **Actionable Heads-Up Prompts & Smart Schedules**: Direct notification actions (*Boost Now* / *Always Auto* / *Dismiss*), 4 operating modes (*Smart Hybrid*, *Advisory Prompt*, *Full Auto Silent*, *Monitor Only*), and Night Quiet / Work / Gaming Prime schedules.

#### 2. Wakelock & Power Studio (`v1.5.1-WakelockFast` — 20×–100× Faster I/O)
- **Obsidian / Boeffla-Compatible Wakelock Blocker v2.0 (`/sys/class/misc/boeffla_wakelock_blocker/`)**: RCU-protected $O(1)$ blocker with `strict_safety = 1` kernel-mirrored protection for display, buttons, `alarmtimer`, `autosleep`, and all SM6250 / `joyeuse` 33W charging sources (`qcom-step-chg`, `qpnp-smb5`, `smb1398`, `smb1396`, `div2_cp`, `CHG_PLCY_*`, `usbpd*`, `obsidian_chg`).
- **Wi-Fi & WhatsApp Instant Reconnect Protection**: Preserves Wi-Fi/cellular data-path wakelocks (`qcom_rx_wakelock`, `wlan_ipa`, `wlan_wow_wl`, `pmo_wow_wl`, `NETLINK`, `IPA_WS`, etc.) and keeps Android Doze at `stock` by default, auto-migrates legacy presets on startup, and offers a **1-tap "Fix Wi-Fi & WhatsApp Now"** recovery card.
- **Ultra-Fast Batched Reads & Atomic Writes**: Reads full Wakelock Studio state in **~30–60 ms** (down from 4–8 s) via single-syscall `/sys/kernel/debug/wakeup_sources` + C-speed `grep` for non-zero `blocked_count`, plus **~12 ms** quick blocker refresh and single-roundtrip atomic writes skipping unchanged sysfs values.
- **4-Tab Bilingual Studio**:
  1. **Monitor & Blocker**: Last resume reason, overnight persisted **Baseline Delta** tracker, 50+ SM6250 source catalog, wildcard rules, `force_relax *blocked*`, `/sys/power/wake_lock` unlock, search/filter/sort.
  2. **Presets**: 5 FastChargePro-safe built-in presets + custom JSON import/export + independent Apply-on-Boot & screen-on-only 60 s Drift Guard.
  3. **Kernel Power**: Live FastChargePro status strip, QTI LPM C3/C4/D4 toggle + `cpuidle` residency table, `/sys/power/*`, `workqueue.power_efficient`, Adreno Idler, VM writeback, and `printk`.
  4. **Android Doze & Apps**: `dumpsys deviceidle` controls (`force-idle`, `step`, `unforce`, `device_idle_constants` editor, whitelist), live Partial Wakelocks & Top Alarms, bulk 3-command AppOps manager (`WAKE_LOCK`, `RUN_IN_BACKGROUND`, `RUN_ANY_IN_BACKGROUND`), and Standby Buckets.

#### 3. Fast & True Charging Studio (`FastChargePro / obsidian_chg`)
- **Universal Fast-Charge Controls (`/sys/kernel/obsidian_chg/`)**: 3-mode selector (*Stock* / *Fast* / *Max Turbo*), **True-Charge 100% Anti-Phantom** toggle, USB/PC SDP boost, 44–50 °C critical thermal cutoff guard (written before mode unlock), custom FCC ceiling chips, and independent Apply-on-Boot restore.
- **Live Charging Truth Monitor**: Real-time Input Wattage (36 W live chart), SMB1398 2:1 charge-pump status, **Raw vs UI vs CC SOC**, `Iterm`, and active `FCC` / `ICL` / `FV` voters.
- **Battery Health, Bypass Charging & Smart Charge Guard**: Real battery wear (`charge_full / charge_full_design`), cycle count, hardware `BYPASS_VOTER` / `input_suspend` Bypass Charging + Quick Settings Tile, background **Smart Charge Guard** (zero timers when unplugged, lightweight 4-node 45 s check only while charging), and SQLite SOT / accurate idle-drain analytics.

#### 4. Live ActionToast Overlay & Hardened Root Architecture
- **Global `ObsidianActionToastHost`**: Mounted in `Scaffold.snackbarHost` (`zIndex(100)`, `imePadding`), starts at `0 ms` with a live progress spinner and active counter, then morphs in-place into **`✓` verified readback + kernel `ms`**, **`!` warning** (`strict_safety`), or **`✕` error** with automatic optimistic rollback.
- **Deadlock-Free `RootShell` (`libsu 6.0.0`)**: Wraps all root shell jobs in `{ ... } </dev/null` to prevent subprocesses from consuming `libsu`'s `END_UUID` sentinel, enforces bounded watchdogs (12 s standard / 45 s ZRAM & FSTRIM), verifies `id -u == 0`, and auto-reconnects on failure or `ON_RESUME`.
- **Zero-Drain Lifecycle**: UI telemetry polling starts/stops strictly with `ON_START` / `ON_STOP` — zero background root wakeups when the app is closed or screen is off.

#### 5. Complete 12-Subsystem Kernel Tuning & Diagnostics

| Subsystem | Key Controls & Features |
|---|---|
| **Live Mission-Control Dashboard** | Single-roundtrip batched telemetry (`< 15 ms`), Bezier charts, radial gauges, per-core LITTLE (`0–5`) & BIG (`6–7`) meters, Adreno 618 load, ZRAM/MGLRU/PSI, power W, thermal peaks, network RX/TX, and live FastCharge / LPM / Adreno Idler / AI status pills |
| **CPU & 14-Governor Studio** | 14 governors (`gaming`, `devkit`, `schedhorizon`, `pixutil`, `schedsave`, `elementalx`, `alucard`, `schedutil`, `interactive`, `ondemand`, `conservative`, `performance`, `powersave`, `userspace`), dynamic per-policy sysfs editor, `util_margin` (100–200%), EAS badge, QTI LPM C3/C4 residency, CPU Boost, MSM Performance, SchedTune, UCLAMP |
| **Adreno 618 GPU & Devfreq** | Min/Max MHz, power levels, `force_no_nap`, `throttling`, `idle_timer`, **Adreno Idler Studio** (toggle, 3 presets, `workload`/`idlewait`/`downdifferential` sliders), and DDR/LLCC/Memlat Devfreq buses |
| **Memory, ZRAM & MGLRU** | Live `mm_stat` ratio, safe ZRAM reconfiguration (`lz4`, `lz4kd`, `lz4hc`, 1–6 GB), MGLRU bitmask + `min_ttl_ms`, PSI monitors, `compact`, `drop_caches`, VM `swappiness` / `stat_interval` / `dirty_writeback` |
| **Display Studio** | Live RGB / Saturation / Value / Contrast / Hue KCAL preview + 5 presets + `kcal_min`, DC Dimming / Anti-Flicker, optional boot restore (OFF by default to prevent XiaomiParts conflicts) |
| **Vibration & AW8624 Studio** | Standalone linear haptics studio with dynamic `aw8624_haptic/*-005a` discovery, strict kernel clamping, per-category Android haptics (Calls, Notifications, Touch, Alarms, Keyboard, Media), 6 built-in + custom presets, interactive Test Lab, safe on-demand F0/LRA/VBAT diagnostics, Boot Restore & Drift Auto-Restore |
| **Wakelock & Power Studio** | Boeffla/Obsidian Blocker v2.0, Wi-Fi/WhatsApp instant-fix guard, overnight Baseline Delta, QTI LPM, `/sys/power/*`, Android Doze, Partial Wakelocks, Top Alarms, bulk AppOps & Standby Buckets |
| **Storage I/O & Network** | Block schedulers (`deadline`, etc.), `read_ahead_kb`, `nr_requests`, F2FS tunables, `FSTRIM`, TCP congestion (`bbr`, `cubic`, `westwood`, `bic`, `htcp`), `qdisc`, BPF JIT & WireGuard status |
| **Thermal Matrix** | Searchable color-coded `thermal_zone*` grid (filters virtual `soc` & BCL zones), live curve, Xiaomi `sconfig` profile switcher |
| **Profiles & Automation** | 5 curated BatteryPro V2 profiles (*Obsidian BatteryPro Default*, *Daily Smooth*, *Ultra Battery*, *Dev & Compile*, *Gaming Pro*), custom JSON import/export, Per-App watcher, Boot-Loop Safety Guard, Quick Settings Tiles |
| **Integrity & Raw Sysfs Tools** | Live probes for KazeSU, SuSFS, NoMount, SELinux, ARMv8.2 LSE, CRC32-CE, `rq_stats OFF`, Deadline I/O (compatible with spoofed `/proc/config.gz`), Raw `/sys` bookmarked editor, isolated Root Script Studio, Session Audit Log & Rollback |
| **Reports & `dmesg` Viewer** | Exportable **Markdown**, **JSON**, and **HTML** reports covering Battery/FastChargePro/WakelockPro/AI v2.0/Stability + live searchable `dmesg` viewer |

#### 6. Material 3 Expressive & Bilingual UI
- **Full Arabic (RTL with 5-weight embedded Expo Arabic font)** and **English (LTR)** with instant live in-app switching.
- **4 Curated Themes**: *Obsidian Dark*, *Pure AMOLED Black*, *Dynamic Material You*, and *Light*.

---

### Release History Summary

See **[CHANGELOG.md](CHANGELOG.md)** for the full commit-by-commit breakdown of all 13 versions.

| Version | `versionCode` | Date | Highlights |
|---|:---:|---|---|
| **`v1.5.1-WakelockFast`** | `13` | 2026-12-07 | Instant Wi-Fi/WhatsApp reconnect fix + 1-tap recovery card, stock Doze default, ~20×–100× faster Wakelock Studio reads (`~30–60 ms`) & atomic single-roundtrip writes |
| **`v1.5.0-ObsidianAI2`** | `12` | 2026-12-07 | Obsidian AI v2.0 unified cross-subsystem orchestrator, calibrated `MEDIA` & safety-priority `THERMAL_GUARD`, SQLite v3, live AI coordination across all screens (31/31 tests) |
| **`v1.4.1-WakelockPro`** | `11` | 2026-12-07 | Hardened STDIN-isolated `libsu` RootShell with watchdog timeouts & retry, isolated `Scaffold.snackbarHost` ActionToast, cold-start resume fix |
| **`v1.4.0-WakelockPro`** | `10` | 2026-12-07 | Complete 4-tab Wakelock & Power Studio, Boeffla/Obsidian Blocker v2.0, global live `ActionToast` overlay, `joyeuse` live audit fixes, unique `LazyColumn` keys (`NETLINK` fix) |
| **`v1.3.0-FastChargePro`** | `9` | 2026-12-07 | Universal Fast-Charge & True-Charge 100% Anti-Phantom Studio (`/sys/kernel/obsidian_chg/`), Live Charging Truth Monitor, 36 W power chart, boot restore |
| **`v1.2.0-BatteryPro`** | `8` | 2026-12-07 | BatteryPro V2 kernel support: Adreno Idler Studio, QTI LPM C3/C4 residency, EAS, zero-drain standby lifecycle, BatteryPro integrity badges |
| **`v1.1.5-ObsidianAI`** | `7` | 2026-12-01 | Standalone Display & AW8624 Vibration Studios, per-category Android haptics, Vibration Test Lab, Boot & Drift Auto-Restore |
| **`v1.1.4-ObsidianAI`** | `6` | 2026-12-01 | Align `util_margin` to kernel `100–200%` range and respect QTI `cpuidle` |
| **`v1.1.3-ObsidianAI`** | `5` | 2026-12-01 | Persistent `su` termination fix, 30× faster batched sysfs I/O, hardware `BYPASS_VOTER`, optimistic UI |
| **`v1.1.2-ObsidianAI`** | `4` | 2026-12-01 | Filter BCL zones, accurate GPU/SuSFS probes, AI thermal guard calibration, auto-start session analytics |
| **`v1.1.1-ObsidianAI`** | `3` | 2026-12-01 | Enforce verified `uid=0` KazeSU root I/O, R8 `libsu` keep rules, auto-reconnect on `ON_RESUME` |
| **`v1.1.0-ObsidianAI`** | `2` | 2026-12-01 | Initial Obsidian AI Engine (`16→24→6` MLP + `/sys/kernel/obsidian_ai/` bridge + standalone AI Settings) |
| **`v1.0.0-Obsidian`** | `1` | 2026-12-01 | Initial release of Obsidian Studio (Material 3 Expressive, bilingual AR/EN, 10-subsystem tuning, Battery Lab, Reports) |

---

### Project Structure

```text
app/src/
├── main/java/com/abdoelbanaa/obsidianstudio/
│   ├── core/
│   │   ├── ai/          # ObsidianNeuralModel, AiDecisionEngine, KernelAiBridge, ObsidianAiRuntime v2.0
│   │   ├── analytics/   # BatteryAnalyticsEngine (SOT, active & idle drain)
│   │   ├── data/        # AppPreferences (JSON persistence), ObsidianDatabase (SQLite v3)
│   │   ├── kernel/      # KernelPaths, KernelParsers, KernelRepository, GovernorMetadata, WakelockCatalog
│   │   ├── model/       # Immutable telemetry, tuning, FastCharge, Wakelock & Profile models
│   │   ├── profiles/    # ProfileEngine (5 BatteryPro V2 profiles + custom JSON)
│   │   ├── reports/     # ReportGenerator (Markdown / JSON / HTML diagnostic reports)
│   │   └── root/        # RootShell (STDIN-isolated libsu 6.0 watchdog), BatchTelemetryReader
│   ├── service/         # ObsidianMonitorService, BootApplyReceiver, AiNotificationActionReceiver, QS Tiles
│   └── ui/
│       ├── components/  # ActionToast, Charts, ObsidianIcons, TuningWidgets
│       ├── screens/     # Dashboard, CPU, Hardware, Display, Vibration, BatteryLab, WakelockPower, AI, Profiles, Reports
│       ├── theme/       # Material 3 Expressive themes, Expo Arabic typography, L10n (AR/EN)
│       └── ObsidianViewModel.kt
└── test/java/com/abdoelbanaa/obsidianstudio/
    ├── ObsidianAiUnitTest.kt
    ├── ObsidianCoreUnitTest.kt
    └── ObsidianWakelockUnitTest.kt
```

---

### Building from Source

#### Requirements
- **JDK 21+** (bytecode target JVM 17)
- **Android SDK 37** (`compileSdk = 37`, `buildToolsVersion = "37.0.0"`, `minSdk = 29`, `targetSdk = 37`)

#### Commands

```bash
# Run all 31 unit tests
./gradlew --no-daemon testDebugUnitTest

# Build debug & release APKs (R8 minify + resource shrinking enabled on release)
./gradlew --no-daemon assembleDebug assembleRelease
```

Optional release signing environment variables (when `app/obsidian-release.jks` is present):

```bash
export OBSIDIAN_KS_PASS="..."
export OBSIDIAN_KEY_ALIAS="..."
export OBSIDIAN_KEY_PASS="..."
```

---

<a id="النسخة-العربية"></a>
## النسخة العربية — أوبسيديان ستوديو (Obsidian Studio)

**أوبسيديان ستوديو** هو تطبيق إدارة نواة أندرويد أصلي مكتوب بلغة Kotlin و**Jetpack Compose (Material 3 Expressive)**، مصمم خصيصاً لنواة **Obsidian Kernel** على معالج **Qualcomm SM6250 (`miatoll` / Redmi Note 9 Pro `joyeuse`)** بنواتَي `4.14.357-Obsidian` و`5.15.207-Obsidian` مع دعم كامل لـ **KazeSU** و**SuSFS** و**NoMount**.

### أبرز المميزات في الإصدار الأحدث (`v1.5.1-WakelockFast`)

- **محرك الذكاء الاصطناعي Obsidian AI v2.0 (منسّق موحّد لجميع أنظمة الجهاز):**
  - استدلال مزدوج الطبقة يعمل **100% محلياً دون إنترنت** وبصفر استنزاف في السكون (مُصنّف ثابت النقطة داخل النواة `/sys/kernel/obsidian_ai/` + شبكة عصبية `16 → 24 → 6` بزمن استجابة `< 25 µs`).
  - يدير 6 فئات عمل حية (**الألعاب، التطوير والحوسبة الثقيلة، الوسائط والفيديو، الاستخدام اليومي السلس، توفير البطارية، ودرع الحرارة الوقائي** بأولوية قصوى للسلامة).
  - تنسيق موحّد ومترابط عبر المعالج والرسوميات (Adreno Idler) والذاكرة والشحن السريع (`FastChargePro` والشحن التمريري/الليلي البارد) ومانع الاستيقاظ (`WakelockPro Safe` و`LPM C3/C4`) والاهتزاز (`AW8624 4D`) وتعتيم الشاشة (`DC Dimming`) مع استعادة فورية بضغطة زر.
- **استوديو Wakelock والطاقة (`v1.5.1-WakelockFast` — أسرع 20× إلى 100×):**
  - دعم كامل لمحرك **Boeffla/Obsidian Wakelock Blocker v2.0** مع حماية النواة الصارمة `strict_safety = 1` لمنع حجب مصادر الشحن السريع أو الشاشة أو المنبهات.
  - **حماية الاتصال الفوري لـ Wi-Fi وواتساب:** عدم حجب قوافل بيانات الشبكة (`qcom_rx_wakelock`, `wlan_ipa`, `wlan_wow_wl`, `pmo_wow_wl`, `NETLINK`, `IPA_WS`) مع إبقاء `Doze` على الإعداد الأصلي `stock` وبطاقة إصلاح فوري بضغطة زر (**إصلاح الواي فاي وواتساب الآن**).
  - قراءة كاملة في **`~30–60 ms`** (بدلاً من 4–8 ثوانٍ) وكتابة ذرية مجمّعة في أمر واحد، مع أداة **Baseline Delta** لقياس السكون الليلي، والتحكم بـ `QTI LPM C3/C4/D4` و`Doze` و`AppOps` و`Standby Buckets`.
- **استوديو الشحن السريع والحقيقي (`FastChargePro / obsidian_chg`):**
  - 3 أوضاع للشحن (*الأصلي* / *سريع* / *أقصى سرعة Turbo*)، ميزة **الشحن الحقيقي 100% (مضاد النسبة الوهمية)**، تسريع شحن USB/PC، درع الحرارة الحرجة (`44–50°C`)، سقف تيار مخصص `FCC`، الشحن التمريري (`Bypass Charging`)، حارس الشحن الذكي، ومراقب حقيقة الشحن الحي (حتى `36 W` ومضخة `SMB1398 2:1`).
- **نظام إشعارات التحميل الحية `ActionToast` واستجابة فورية `0ms`:**
  - يظهر مؤشر تحميل فوري غير حاجز للتفاعل عند كل تعديل، ويتحول فور التحقق من النواة إلى علامة `✓` مع **القيمة المقروءة فعلياً وزمن التنفيذ بالمللي ثانية**، مع استرجاع تلقائي عند فشل أي كتابة.
  - محرك روت مُحصّن (`libsu 6.0` مع عزل `STDIN` بـ `</dev/null` ومؤقتات مراقبة وإعادة اتصال تلقائي) وصفر استيقاظ في الخلفية عند إغلاق التطبيق أو إطفاء الشاشة.
- **12 قسماً متكاملاً للتحكم والمراقبة:** لوحة قيادة حية، 14 حاكماً للمعالج (`CPU`)، معالج الرسوميات و**Adreno Idler**، الذاكرة و`ZRAM`/`MGLRU`، الشاشة (`KCAL` و`DC Dimming`)، استوديو الاهتزاز المستقل **`AW8624`** واهتزازات النظام مع الاستعادة التلقائية عند الإقلاع والانجراف، التخزين (`F2FS`/`FSTRIM`) والشبكة (`TCP BBR/Cubic/Westwood`)، مصفوفة الحرارة، البروفايلات والتبديل التلقائي لكل تطبيق، فحص سلامة `KazeSU`/`SuSFS`/`NoMount` ومستعرض `sysfs` الخام، وتقارير التشخيص (`Markdown` / `JSON` / `HTML`) وعارض `dmesg`.
- **واجهة ثنائية اللغة (عربي RTL بخط Expo Arabic بـ 5 أوزان + إنجليزي LTR)** مع 4 ثيمات (الداكن، AMOLED الأسود، Material You، والفاتح).

للاطلاع على سجل التغييرات التفصيلي لجميع الإصدارات الـ 13 (من `v1.0.0` حتى `v1.5.1`)، راجع **[CHANGELOG.md](CHANGELOG.md)**.
