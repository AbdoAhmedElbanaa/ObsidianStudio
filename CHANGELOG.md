# Changelog — Obsidian Studio

All notable changes across every release of **Obsidian Studio** (`com.abdoelbanaa.obsidianstudio`) are documented in this file.  
جميع التغييرات والتحسينات والإصلاحات لكل إصدارات **Obsidian Studio** موثّقة أدناه بترتيب زمني عكسي من الأحدث إلى الإصدار الأول.

---

## [v1.5.1-WakelockFast] — `versionCode = 13` — 2026-12-07

**Commit:** `851ac11` · **Tag:** `v1.5.1-WakelockFast`  
**APK:** `ObsidianStudio-v1.5.1-WakelockFast-release.apk`  
**SHA-256:** `a66e8ca3b1309421d27965b44f36b3c328032ba5b0673771ce8be364755be2ed`

> **ملخص عربي:** حل مشكلة تأخر عودة الإنترنت للواتساب والواي فاي بعد الخروج من التطبيق، مع بطاقة إصلاح فوري بضغطة زر، وتسريع قراءة وكتابة قسم **Wakelock Studio** بمقدار **20× إلى 100×** (~30–60ms للقراءة و~12ms للتحديث السريع).

### Fixed — Wi-Fi & WhatsApp Instant Reconnect
- Removed Wi-Fi & cellular data-path wakelocks (`qcom_rx_wakelock`, `wlan_ipa`, `wlan_wow_wl`, `pmo_wow_wl`, `NETLINK`, `IPA_WS`, etc.) from `batterypro_safe` and `ObsidianAiRuntime` safe blocklists so background sockets and instant messengers (WhatsApp, Telegram, Signal, etc.) never stall on resume.
- Changed default `dozePresetId` to `"stock"` instead of aggressive `quick_balanced` Doze delays.
- Added automatic migration of legacy `batterypro_safe` configs on app startup to immediately strip previously saved network data-path locks.
- Added `WakelockCatalog.WIFI_DATA_PATH_LOCKS` & `INSTANT_MESSAGING_PACKAGES` plus a 1-tap **"Fix Wi-Fi & WhatsApp Now"** recovery card (`applyInstantWifiWhatsappFix()`) in `WakelockPowerScreen`.

### Performance — 20×–100× Faster Wakelock Studio I/O
- Rewrote `loadWakelockStudioState()` to read `/sys/kernel/debug/wakeup_sources` in a single syscall plus C-speed `grep` for non-zero `blocked_count`, slashing load latency from **4–8 seconds down to ~30–60 ms** (eliminating 4,200+ `mksh` sysfs reads under `/sys/class/wakeup/wakeup*`).
- Added **`~12 ms` `loadWakelockBlockerQuickState()`** for near-instant UI updates after toggling individual wakelock rules.
- Consolidated blocker and kernel power writes into single-roundtrip atomic root scripts (`writeWakelockBlockerAtomic()` and `applyFullWakelockPowerConfig()`) that skip unchanged sysfs nodes instead of running 13 sequential `RootShell.exists()` roundtrips.

### Testing
- Updated `ObsidianWakelockUnitTest` — **31 / 31 unit tests passing**, R8 + `lintVitalRelease` + `apksigner v2` verified.

---

## [v1.5.0-ObsidianAI2] — `versionCode = 12` — 2026-12-07

**Commits:** `6eb3870`, `82efe40`, `e01e9de` · **Tag:** `v1.5.0-ObsidianAI2`  
**APK:** `ObsidianStudio-v1.5.0-ObsidianAI2-release.apk`  
**SHA-256:** `b254e92d3f6e6409e2fc40b7f6559c34231c2da2015c28d6378691335d601350`

> **ملخص عربي:** ترقية شاملة لمحرك **Obsidian AI v2.0** ليصبح منسّقاً موحداً ومترابطاً مع جميع أنظمة التطبيق (المعالج، الرسوميات، الذاكرة، الشحن السريع، مانع الاستيقاظ، الاهتزاز، والشاشة) مع استعادة كاملة للحالة الأصلية وتقارير أغنى.

### Added — Unified Obsidian AI v2.0 Architecture
- Extended `AiModels` (`AiConfig v2.0`, `AiSubsystem`, `AiActiveSession`, `AiLiveFeedbackEvent`, `mediaBias`) with 100% JSON backward-compatibility.
- Built unified `ObsidianAiRuntime v2.0` orchestrating **CPU/Profiles**, **GPU/Adreno Idler**, **Memory/ZRAM/MGLRU**, **FastChargePro / Bypass / Night Cool Charging**, **WakelockPro Safe + QTI LPM C3/C4**, **AW8624 4D Haptics**, and **Display DC Dimming** with full `SessionMutationState` restoration on exit or 1-tap manual restore.
- Upgraded `ObsidianDatabase` to schema **v3** with automatic `media_bias` column migration.
- Added `ObsidianAiScreen` enhancements: live Active Session banner with 1-tap Restore, Usage Access readiness check, 6-subsystem Unified AI Ecosystem Matrix with direct screen navigation, and 6-workload quick triggers.
- Expanded `AiSettingsScreen` with Gaming Cool Charge & 4D Haptics, Compute Cool Charge, Media & Video Pack + DC Dimming, Thermal FastChargePro step-down, Low Battery / Night WakelockPro & Cool Overnight Charging, and `G/C/M` bias telemetry.
- Added live AI coordination strips & binding pills across `DashboardScreen`, `BatteryLabScreen`, `WakelockPowerScreen`, `VibrationScreen`, `ProfilesScreen`, and `TuningHubScreen`.
- Enriched `ReportGenerator` Section 6 with complete AI v2.0 ecosystem & active session telemetry.

### Fixed & Improved
- Calibrated `ObsidianNeuralModel` with `MEDIA` / `Dev` app-category priors, `obsidian_chg` thermal linkage, and safety-priority `THERMAL_GUARD` override so genuine overheating (`>= trigger + 2°C` or rising slope) always rescues even 100% 3D gaming without disturbing cool sessions.
- Coordinated `ObsidianMonitorService` Charge Guard, Per-App switcher, 60 s Vibration/Wakelock drift guards, and Quick Settings Tiles (`ObsidianProfileTileService`, `ChargeBypassTileService`) with `ObsidianAiRuntime` ownership flags to eliminate cross-subsystem fights while preserving zero-drain screen-off standby.
- Added collision-proof `itemsIndexed` keys across `ObsidianAiScreen`, `ProfilesScreen`, and `ReportsToolsScreen`.
- Expanded `ObsidianAiUnitTest` to **31 / 31 passing tests**.

---

## [v1.4.1-WakelockPro] — `versionCode = 11` — 2026-12-07

**Commits:** `f44a166`, `baa9bcd` · **Tag:** `v1.4.1-WakelockPro`  
**APK:** `ObsidianStudio-v1.4.1-WakelockPro-release.apk`  
**SHA-256:** `ef9b0e96b21aea8873c8e20a6afec0ae381b83c53ff743e394627109b7027605`

> **ملخص عربي:** حل نهائي لتجمد أوامر الروت (`libsu` STDIN deadlock) بإضافة عزل `</dev/null` ومؤقتات حماية وإعادة اتصال تلقائي، وتثبيت `ActionToast` داخل `Scaffold.snackbarHost` لضمان استجابة التطبيق الفورية 100%.

### Fixed — RootShell Reliability & ActionToast Host
- **STDIN Isolation (`RootShell`)**: Wrapped all `libsu` shell jobs in `{ ... } </dev/null` so subprocesses (`ksud`, `dumpsys`, `cmd appops`, `am`, `settings`, `dmesg`) never consume `libsu`'s `END_UUID` sentinel from STDIN and deadlock the root daemon.
- **Watchdog Timeouts & Retry**: Added bounded watchdog execution (`12 s` standard, `45 s` for ZRAM/FSTRIM via `execBestLong`), async dead-shell discard, `1x` automatic reconnect-and-retry, isolated `timeout 1 ... </dev/null` for `ksud -V`, and `execScriptIsolated` for Root Script Studio.
- **Printf Escapes**: Fixed literal newline characters inside `printf` calls for `force_relax`, `wake_unlock`, and `wakelock_blocker` clear.
- **Optimistic Snapshot Guard**: Guarded `sampleTelemetryShared()` with `optimisticVersion` so stale background ticks never overwrite newer optimistic UI mutations.
- **Scaffold `ActionToast` Host**: Mounted `ObsidianActionToastHost` inside `Scaffold.snackbarHost` with `imePadding`, `@Immutable ActionToastState`, `zIndex(100)`, and retained `renderedState` for smooth exit transitions, plus R8/ProGuard keep rules for `ActionToastState`/`ActionToastPhase`.
- **Cold-Start Resume Race**: Stopped `onAppResumed()` from force-closing an active root shell on cold start (`forceReconnect = false`), guarded `runAction` with `withTimeout`, and fixed toast dismissal ordering.
- Added `wrapNoStdin` unit test (**26 / 26 passing**).

---

## [v1.4.0-WakelockPro] — `versionCode = 10` — 2026-12-07

**Commits:** `a656a26`, `a45fc5d`, `7b35780`, `7091970`, `930ed39`, `1d867ae`, `dd94166`, `d3baaa0` · **Tag:** `v1.4.0-WakelockPro`  
**APK:** `ObsidianStudio-v1.4.0-WakelockPro-release.apk`  
**SHA-256:** `fc15977736a4d4e69eead6188d5d9619644f99001f92f602ab13cd625780d71c`

> **ملخص عربي:** إطلاق استوديو **Wakelock & Power Studio** الكامل (4 تبويبات) مع نظام إشعارات التحميل الحية **ActionToast** لكل عمليات التطبيق وإصلاحات تقرير فحص `joyeuse` ومشكلة تكرار مفاتيح `NETLINK`.

### Added — Wakelock & Power Studio + Global Live ActionToast
- **Boeffla / Obsidian Wakelock Blocker v2.0 Integration**: Full support for `/sys/class/misc/boeffla_wakelock_blocker/*`, `/sys/kernel/wakeup_reasons/*`, `/sys/power/*`, and writable `workqueue.power_efficient`.
- **SM6250 Knowledge Base (`WakelockCatalog`)**: Bilingual AR/EN catalog of 50+ SM6250 / `joyeuse` wakeup sources mirroring kernel `strict_safety = 1` (including 33W charging locks `smb1396`/`div2_cp`/`CHG_PLCY_*`, NFC `0-0028`, and `otg_default`).
- **4-Tab `WakelockPowerScreen`**:
  1. *Monitor & Blocker*: Last resume reason, persisted overnight **Baseline Delta**, wildcard rules, `force_relax *blocked*`, `/sys/power/wake_lock` unlock, search/filter/sort.
  2. *Presets*: 5 FastChargePro-safe built-in presets + custom JSON import/export + independent Apply-on-Boot & screen-on-only 60 s Drift Guard.
  3. *Kernel Power*: Live FastChargePro strip, QTI LPM C3/C4/D4 + `cpuidle` table, `/sys/power/*`, `workqueue.power_efficient`, Adreno Idler, VM writeback, `printk`.
  4. *Android Doze & Apps*: `dumpsys deviceidle` controls + multiline `device_idle_constants` editor + whitelist, Partial Wakelocks, Top Alarms, bulk 3-command AppOps manager, and Standby Buckets.
- **Global `ActionToast` System (`ActionToast.kt`)**: Non-blocking floating live progress overlay (`LOADING` at `0 ms` → `✓ SUCCESS` with readback & real kernel `ms`, `! WARNING`, or `✕ ERROR`) unified across every ViewModel action with `0 ms` optimistic UI, auto-revert on failure, smart Settings/AI diff descriptions, and coalesced refreshes.

### Fixed — Live `joyeuse` Audit & Duplicate `LazyColumn` Key Crash
- **Duplicate `NETLINK` Crash Fix**: Merged duplicate `struct wakeup_source` instances sharing the same name in `KernelParsers` AND used indexed prefixed keys in `LazyColumn` to completely eliminate `IllegalArgumentException: Key "NETLINK" was already used`.
- **Virtual `soc` Thermal Filter**: Rejected Qualcomm virtual `soc` (`98.0°C` battery %) and `cdev` zones in `KernelParsers`.
- **Spoofed `/proc/config.gz` Live Integrity Probes**: Detected ARMv8.2 LSE (`/proc/cpuinfo`), CRC32-CE (`/proc/crypto`), `rq_stats OFF`, SuSFS, and NoMount via live hardware/sysfs probes without breaking kernel config spoofing.
- **No Recursive `su -v`**: Queried `/data/adb/ksud -V` directly instead of invoking `su -v` inside an existing `uid=0` shell.
- **Accurate Idle Drain Analytics**: Treated `Full` / `usbPresent` / `chargingSuspended` as charging and averaged only negative discharge currents while filtering post-unplug spikes.
- **Cleaner Reports**: Sanitized multiline sysfs values (e.g. `cont_drv`), added boot uptime & plugged-in context beside Deep Sleep, and included FastChargePro/WakelockPro/Doze/resume summaries.
- Added 9 unit tests in `ObsidianWakelockUnitTest` (**25 / 25 passing**).

---

## [v1.3.0-FastChargePro] — `versionCode = 9` — 2026-12-07

**Commits:** `a250429`, `5c9a82b` · **Tag:** `v1.3.0-FastChargePro`  
**APK:** `ObsidianStudio-v1.3.0-FastChargePro-release.apk`  
**SHA-256:** `01916535866abeaa1194af8368b19806f91daaff62ba815845f474165eee411d`

> **ملخص عربي:** إضافة استوديو **الشحن السريع والحقيقي (`FastChargePro / obsidian_chg`)** مع 3 أوضاع شحن وميزة الشحن الحقيقي 100% المضادة للنسبة الوهمية ومراقب حقيقة الشحن الحي حتى 36W.

### Added
- **Fast & True Charging Studio** inside `BatteryLabScreen` powered by `/sys/kernel/obsidian_chg/*`:
  - 3-mode selector (*Stock* / *Fast* / *Max Turbo*).
  - **True-Charge 100% Anti-Phantom** toggle.
  - USB / PC SDP boost toggle.
  - Critical thermal guard slider (`44–50 °C`, default `48/49 °C`, written before mode unlock for safety).
  - Custom `FCC` ceiling chips routing `setMaxChargeCurrentMa()` through `custom_fcc_ma` when supported.
  - Independent `Apply on Boot` persistence via `BootApplyReceiver`.
- **Live Charging Truth Monitor**: Single-`cat` telemetry in `BatchTelemetryReader` displaying Input Wattage, SMB1398 2:1 Charge Pump state, **Raw vs UI vs CC SOC**, `Iterm`, and active `FCC` / `ICL` / `FV` voters.
- Expanded `BatteryLabScreen` live power chart ceiling from `25 W` to **`36 W`**.
- Added live *Fast / Turbo* & *True-Chg / True-CV* status pills to `DashboardScreen` and default `/sys/kernel/obsidian_chg/*` sysfs bookmarks.
- Added unit tests for `ChargingTruthTelemetry` parsing, clamping, and config roundtrip (**16 / 16 passing**).

---

## [v1.2.0-BatteryPro] — `versionCode = 8` — 2026-12-07

**Commits:** `ba7ca5f`, `affbe3c`, `da92fc4`, `cc58d53` · **Tag:** `v1.2.0-BatteryPro`  
**APK:** `ObsidianStudio-v1.2.0-BatteryPro-release.apk`  
**SHA-256:** `d3042baed79d9660ce226fa3a085d4b4d28ebd796aef96e48679f9edb1d1c020`

> **ملخص عربي:** دعم كامل لنواة **BatteryPro V2** (استوديو Adreno Idler، سكون المعالج العميق QTI LPM C3/C4، EAS، والقضاء التام على استيقاظ التطبيق في الخلفية عند إطفاء الشاشة).

### Added
- **Adreno Idler Studio** in GPU screen: live toggle, 3 quick presets (*BatteryPro* / *Ultra Battery* / *Gaming Off*), and `workload` / `idlewait` / `downdifferential` sliders (`/sys/module/adreno_idler/parameters/*`).
- **QTI LPM Deep Sleep (C3/C4) & EAS** in CPU Tuning screen: `sleep_disabled` toggle, EAS badge, and live CPU0 `cpuidle` C-state residency table.
- **BatteryPro V2 Integrity Verification**: Live pills in Dashboard, Integrity screen, and Diagnostic Reports for EAS, LPM C3/C4, Adreno Idler, ARMv8.2 LSE, CRC32 CE, Deadline I/O, and `rq_stats OFF`.
- Upgraded all 5 built-in profiles (*Obsidian BatteryPro Default*, *Daily Smooth*, *Ultra Battery*, *Dev & Compile*, *Gaming Pro*) to align with BatteryPro V2 (`MGLRU` off by default, asymmetric `schedutil` rate limits, KGSL `idle_timer`, `deadline` I/O, VM `stat_interval` / `dirty_writeback`).
- Added `ObsidianCoreUnitTest` unit tests for BatteryPro V2 parsers, C-states, sysfs paths, and 1000 ms AI defaults.

### Performance — Zero-Drain Standby Lifecycle
- Hooked `MainActivity` `ON_START` / `ON_STOP` lifecycle to start/cancel `ObsidianViewModel` polling (zero background root wakeups when app is hidden).
- Rewrote `ObsidianMonitorService` screen-off loop around `BroadcastReceiver` events (`SCREEN_ON`/`OFF`, `POWER_CONNECTED`/`DISCONNECTED`): zero timers while unplugged in standby, and lightweight 4-node `readQuickBatteryForGuard()` every 45 s only while plugged in with Charge Guard enabled.
- Aligned `AiConfig` / `KernelAiBridge` default sample interval to `1000 ms` matching `obsidian_ai.c`, and restored Xiaomi `sconfig = 0` + `Adreno Idler = Y` on gaming exit.

---

## [v1.1.5-ObsidianAI] — `versionCode = 7` — 2026-12-01

**Commit:** `8b6145f` · **Tag:** `v1.1.5-ObsidianAI`  
**APK:** `ObsidianStudio-v1.1.5-AI-release.apk`  
**SHA-256:** `299acd4b41e85d8f82fd58e894990967e854637279ca320ed8b63094a2d7ed5d`

> **ملخص عربي:** فصل قسمي الشاشة والاهتزاز في استوديوهين مستقلين، وتطوير **استوديو الاهتزاز AW8624** مع تخصيص اهتزازات النظام والاستعادة التلقائية عند الإقلاع والانجراف ومختبر اختبار الاهتزاز.

### Added
- Split **Display Studio** (KCAL + Anti-Flicker / DC Dimming) and **Vibration & AW8624 Studio** into standalone sections in Tuning Hub.
- Built standalone `VibrationScreen` with persistent auto-save (`SharedPreferences.commit()`), sync verification badge, independent Apply-on-Boot restoration, and Drift Auto-Restore guard against `aw8624_recover_work` resets.
- Added full per-category Android System vibration customization (Calls, Notifications, Touch/Back, Alarms, Keyboard, Media) + 6 built-in presets & custom user presets.
- Added interactive **Vibration Test Lab** (Android `Vibrator` API effects + direct AW8624 `activate_test` hardware pulses) and safe on-demand F0 / LRA / VBAT diagnostics with automatic re-sync.
- Added optional Display KCAL / DC Dimming Boot Persistence (OFF by default to prevent XiaomiParts conflicts) + `kcal_min` slider.

### Fixed
- Fixed AW8624 kernel save issues via dynamic `aw8624_haptic/*-005a` path discovery ahead of `/sys/class/leds/vibrator`, strict kernel range clamping (`ulevel 0–128`, `gain 0–255`, `brake 0–7`, `cont_drv 20–127`), and removing destructive auto-reads of `f0` & `lra_resistance` on screen open.

---

## [v1.1.4-ObsidianAI] — `versionCode = 6` — 2026-12-01

**Commit:** `89b5fd9` · **Tag:** `v1.1.4-ObsidianAI`

### Fixed
- Aligned `schedutil` / governor `util_margin` profile values to the kernel's true percentage range (`100–200%`).
- Respected QTI `cpuidle` configuration without clobbering platform idle parameters.

---

## [v1.1.3-ObsidianAI] — `versionCode = 5` — 2026-12-01

**Commit:** `840e29a`

### Performance & Fixed
- Fixed persistent `su` session termination bug.
- Batched sysfs I/O for **30× faster** telemetry and tuning updates.
- Preferred hardware `BYPASS_VOTER` for Bypass Charging when exposed by kernel.
- Added initial optimistic UI updates for immediate toggle responsiveness.

---

## [v1.1.2-ObsidianAI] — `versionCode = 4` — 2026-12-01

**Commit:** `945889a`

### Fixed
- Filtered Qualcomm BCL (Battery Current Limit) pseudo-zones out of thermal peak calculations.
- Fixed Adreno GPU frequency/load and SuSFS detection accuracy.
- Calibrated Obsidian AI thermal guard thresholds.
- Auto-started SQLite battery session analytics cleanly on launch.

---

## [v1.1.1-ObsidianAI] — `versionCode = 3` — 2026-12-01

**Commit:** `71045f8`

### Fixed
- Enforced verified `uid=0` KazeSU / KernelSU root I/O on Android 14–17: stopped caching non-root fallback shells, added multi-strategy `su` escalation (`/system/bin/su --mount-master`, `/system/bin/su`, `su`), and verified `id -u == 0`.
- Routed all `readFile` / `exists` / `listDir` / `writeNode` calls through the verified root shell with read-back verification and `ChangeAuditEntry` error reporting.
- Added `proguard-rules.pro` keep rules for `com.topjohnwu.superuser.**` under R8 minify.
- Added `bms` + `cpuinfo_cur_freq` fallbacks, batched governor param reads, `msm_performance` min/max clamp sync, auto-reconnect on `ON_RESUME`, and live UID/SELinux diagnostics + KazeSU Manager launcher on Dashboard.

---

## [v1.1.0-ObsidianAI] — `versionCode = 2` — 2026-12-01

**Commit:** `fd13e39`

### Added
- **Obsidian AI Engine v1.1.0**: Dual-layer offline real-time AI spanning `/sys/kernel/obsidian_ai/` and userspace `16 → 24 → 6` ReLU+Softmax MLP (`ObsidianNeuralModel`, `< 25 µs`).
- `KernelAiBridge` reading `/sys/kernel/obsidian_ai/{features,state,stats,weights}` with fallback to `BatchTelemetryReader`.
- Online Feedback Learner + SQLite v2 (`ai_decisions`, `ai_app_memory`) syncing Q10 weights back to kernel.
- Actionable Heads-Up Prompts (*Boost Now* / *Always Auto* / *Dismiss*) via `AiNotificationActionReceiver`, Auto-Restore on exit, and Gaming Auto Bypass Charging.
- Dedicated **Obsidian AI** tab + standalone **`AiSettingsScreen`** (4 operating modes, sliders, enhancement packs, smart time schedules, app memory, discovery timeline) + 5 unit tests in `ObsidianAiUnitTest`.

---

## [v1.0.0-Obsidian] — `versionCode = 1` — 2026-12-01

**Commit:** `f1e93d7`

### Added
- Initial release of **Obsidian Studio** — native Kotlin + Jetpack Compose **Material 3 Expressive** kernel manager for **Obsidian Kernel (`miatoll` / SM6250)**.
- Bilingual **Arabic (RTL, 5-weight Expo Arabic font)** & **English (LTR)** UI with 4 themes (*Obsidian Dark*, *Pure AMOLED Black*, *Dynamic Material You*, *Light*).
- Single-roundtrip `libsu 6.0.0` telemetry reader driving custom Canvas Bezier charts, radial gauges, per-core bars & `time_in_state` charts.
- Complete 10-subsystem kernel tuning: CPU & 14-Governor Studio, Adreno 618 GPU & Devfreq, Memory/ZRAM/MGLRU/PSI, Display KCAL & AW8624 Haptics, Storage I/O/F2FS/FSTRIM & TCP Network, Thermal Matrix & Xiaomi `sconfig`, KazeSU/SuSFS/NoMount Integrity, Raw Sysfs Explorer, Root Script Studio & Session Rollback.
- Battery & Power Lab (health/wear, Bypass Charging, Smart Charge Guard, SQLite SOT/Drain analytics, top wakelocks).
- 5 curated Obsidian profiles + JSON import/export + Per-App switcher + Apply-on-Boot with Boot-Loop Safety Guard + Quick Settings Tiles.
- Exportable Markdown / JSON / HTML diagnostic reports & filterable `dmesg` viewer.
