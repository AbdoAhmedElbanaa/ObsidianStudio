package com.abdoelbanaa.obsidianstudio.core.kernel

object KernelPaths {
    // CPUFreq (miatoll SM6250: policy0 = LITTLE 0..5, policy6 = BIG 6..7)
    const val CPU_ROOT = "/sys/devices/system/cpu"
    const val CPUFREQ_ROOT = "/sys/devices/system/cpu/cpufreq"
    const val CPUIDLE_GOV = "/sys/devices/system/cpu/cpuidle/current_governor"
    const val CPUIDLE_GOV_RO = "/sys/devices/system/cpu/cpuidle/current_governor_ro"
    const val CPUIDLE_AVAIL = "/sys/devices/system/cpu/cpuidle/available_governors"
    const val CPU0_CPUIDLE_DIR = "/sys/devices/system/cpu/cpu0/cpuidle"

    // QTI LPM Deep Sleep (C3 pc / C4 rail-pc / D4 cluster collapse)
    const val LPM_PARAMS_DIR = "/sys/module/lpm_levels/parameters"
    const val LPM_SLEEP_DISABLED = "$LPM_PARAMS_DIR/sleep_disabled"

    // CPU Boost & MSM Performance
    const val CPU_BOOST_DIR = "/sys/module/cpu_boost/parameters"
    const val CPU_BOOST_MS = "$CPU_BOOST_DIR/input_boost_ms"
    const val CPU_BOOST_FREQ = "$CPU_BOOST_DIR/input_boost_freq"
    const val CPU_BOOST_SCHED = "$CPU_BOOST_DIR/sched_boost_on_input"

    const val MSM_PERF_DIR = "/sys/module/msm_performance/parameters"
    const val MSM_PERF_MIN = "$MSM_PERF_DIR/cpu_min_freq"
    const val MSM_PERF_MAX = "$MSM_PERF_DIR/cpu_max_freq"

    // SchedTune & UCLAMP
    const val STUNE_ROOT = "/dev/stune"
    const val CPUCTL_ROOT = "/dev/cpuctl"

    // GPU Adreno 618 KGSL & Adreno Idler (Obsidian BatteryPro)
    const val KGSL_ROOT = "/sys/class/kgsl/kgsl-3d0"
    const val KGSL_DEVFREQ = "$KGSL_ROOT/devfreq"
    const val DEVFREQ_ROOT = "/sys/class/devfreq"
    const val ADRENO_IDLER_DIR = "/sys/module/adreno_idler/parameters"
    const val ADRENO_IDLER_ACTIVE = "$ADRENO_IDLER_DIR/adreno_idler_active"
    const val ADRENO_IDLER_DOWNDIFF = "$ADRENO_IDLER_DIR/adreno_idler_downdifferential"
    const val ADRENO_IDLER_IDLEWAIT = "$ADRENO_IDLER_DIR/adreno_idler_idlewait"
    const val ADRENO_IDLER_WORKLOAD = "$ADRENO_IDLER_DIR/adreno_idler_idleworkload"

    // Memory, ZRAM, MGLRU, PSI
    const val PROC_MEMINFO = "/proc/meminfo"
    const val ZRAM0 = "/sys/block/zram0"
    const val MGLRU_ENABLED = "/sys/kernel/mm/lru_gen/enabled"
    const val MGLRU_MIN_TTL = "/sys/kernel/mm/lru_gen/min_ttl_ms"
    const val VM_ROOT = "/proc/sys/vm"
    const val VM_STAT_INTERVAL = "$VM_ROOT/stat_interval"
    const val VM_DIRTY_WRITEBACK = "$VM_ROOT/dirty_writeback_centisecs"
    const val DROP_CACHES = "/proc/sys/vm/drop_caches"
    const val PSI_CPU = "/proc/pressure/cpu"
    const val PSI_MEM = "/proc/pressure/memory"
    const val PSI_IO = "/proc/pressure/io"

    // Display KCAL & Anti-Flicker
    const val KCAL_ROOT = "/sys/devices/platform/kcal_ctrl.0"
    const val ANTI_FLICKER_ROOT = "/sys/devices/platform/anti_flicker"
    val PANEL_INFO_CANDIDATES = listOf(
        "/sys/class/drm/card0-DSI-1/panel_info",
        "/sys/devices/platform/soc/soc:qcom,dsi-display-primary/panel_info"
    )
    val BACKLIGHT_CANDIDATES = listOf(
        "/sys/class/backlight/panel0-backlight",
        "/sys/class/backlight/wled:backlight"
    )

    // AW8624 Haptics (miatoll qupv3_se4_i2c @ 0x5a) & Generic Vibrator Fallbacks
    const val AW8624_DRIVER_DIR = "/sys/bus/i2c/drivers/aw8624_haptic"
    val HAPTIC_AW8624_GLOBS = listOf(
        "$AW8624_DRIVER_DIR/*-005a",
        "$AW8624_DRIVER_DIR/*",
        "/sys/devices/platform/soc/890000.i2c/i2c-*/*-005a",
        "/sys/devices/platform/soc/a8c000.i2c/i2c-*/*-005a"
    )
    val HAPTIC_FALLBACK_CANDIDATES = listOf(
        "/sys/class/qcom-haptics",
        "/sys/class/leds/vibrator"
    )
    val HAPTIC_CANDIDATES = HAPTIC_AW8624_GLOBS + HAPTIC_FALLBACK_CANDIDATES

    // Storage & F2FS
    val BLOCK_CANDIDATES = listOf("sda", "sde", "sdb", "sdc", "mmcblk0")
    const val SDA_SCHEDULER = "/sys/block/sda/queue/scheduler"
    const val F2FS_ROOT = "/sys/fs/f2fs"

    // Battery & Power Supply
    const val BATTERY_ROOT = "/sys/class/power_supply/battery"
    const val USB_ROOT = "/sys/class/power_supply/usb"
    const val BMS_ROOT = "/sys/class/power_supply/bms"
    val BYPASS_CHARGE_NODES = listOf(
        "$BATTERY_ROOT/battery_charging_enabled", // Obsidian BYPASS_VOTER (0=bypass, 1=charge)
        "$BATTERY_ROOT/charging_enabled",
        "$BATTERY_ROOT/input_suspend"             // Fallback (1=suspend, 0=resume)
    )

    // Obsidian Fast-Charge & True-Charge Engine (/sys/kernel/obsidian_chg/)
    const val OBSIDIAN_CHG_ROOT = "/sys/kernel/obsidian_chg"
    const val OBSIDIAN_CHG_MODE = "$OBSIDIAN_CHG_ROOT/fast_charge_mode"
    const val OBSIDIAN_CHG_TRUE_CHARGE = "$OBSIDIAN_CHG_ROOT/true_charge_enabled"
    const val OBSIDIAN_CHG_USB_FAST = "$OBSIDIAN_CHG_ROOT/usb_fast_charge"
    const val OBSIDIAN_CHG_CUSTOM_FCC = "$OBSIDIAN_CHG_ROOT/custom_fcc_ma"
    const val OBSIDIAN_CHG_CRIT_TEMP = "$OBSIDIAN_CHG_ROOT/crit_temp_c"
    const val OBSIDIAN_CHG_STATUS = "$OBSIDIAN_CHG_ROOT/status"

    // Thermal
    const val THERMAL_ROOT = "/sys/class/thermal"
    const val XIAOMI_THERMAL_SCONFIG = "/sys/class/thermal/thermal_message/sconfig"

    // Network
    const val TCP_CONG = "/proc/sys/net/ipv4/tcp_congestion_control"
    const val TCP_AVAIL_CONG = "/proc/sys/net/ipv4/tcp_available_congestion_control"
    const val DEFAULT_QDISC = "/proc/sys/net/core/default_qdisc"
    const val BPF_JIT_ENABLE = "/proc/sys/net/core/bpf_jit_enable"
    const val PROC_NET_DEV = "/proc/net/dev"

    // Kernel & Security
    const val PROC_VERSION = "/proc/version"
    const val PROC_OSRELEASE = "/proc/sys/kernel/osrelease"
    const val SELINUX_ENFORCE = "/sys/fs/selinux/enforce"
    const val ENTROPY_AVAIL = "/proc/sys/kernel/random/entropy_avail"
    const val PRINTK = "/proc/sys/kernel/printk"
    const val WAKEUP_SOURCES = "/sys/kernel/debug/wakeup_sources"

    // Wakelock Blocker (Obsidian v2.0 / Boeffla-compatible misc device)
    const val BOEFFLA_WL_DIR = "/sys/class/misc/boeffla_wakelock_blocker"
    const val BOEFFLA_WL_LIST = "$BOEFFLA_WL_DIR/wakelock_blocker"
    const val BOEFFLA_WL_DEFAULT = "$BOEFFLA_WL_DIR/wakelock_blocker_default"
    const val BOEFFLA_WL_ENABLED = "$BOEFFLA_WL_DIR/enabled"
    const val BOEFFLA_WL_SAFETY = "$BOEFFLA_WL_DIR/strict_safety"
    const val BOEFFLA_WL_STATS = "$BOEFFLA_WL_DIR/stats"
    const val BOEFFLA_WL_RESET_STATS = "$BOEFFLA_WL_DIR/reset_stats"
    const val BOEFFLA_WL_FORCE_RELAX = "$BOEFFLA_WL_DIR/force_relax"
    const val BOEFFLA_WL_DEBUG = "$BOEFFLA_WL_DIR/debug"
    const val BOEFFLA_WL_VERSION = "$BOEFFLA_WL_DIR/version"

    // Wakeup Stats, Reasons & Kernel Power Management
    const val WAKEUP_CLASS_DIR = "/sys/class/wakeup"
    const val WAKEUP_REASONS_DIR = "/sys/kernel/wakeup_reasons"
    const val LAST_RESUME_REASON = "$WAKEUP_REASONS_DIR/last_resume_reason"
    const val LAST_SUSPEND_TIME = "$WAKEUP_REASONS_DIR/last_suspend_time"
    const val SYS_POWER_DIR = "/sys/power"
    const val SYS_POWER_WAKE_LOCK = "$SYS_POWER_DIR/wake_lock"
    const val SYS_POWER_WAKE_UNLOCK = "$SYS_POWER_DIR/wake_unlock"
    const val SYS_POWER_MEM_SLEEP = "$SYS_POWER_DIR/mem_sleep"
    const val SYS_POWER_PM_ASYNC = "$SYS_POWER_DIR/pm_async"
    const val SYS_POWER_FREEZE_TIMEOUT = "$SYS_POWER_DIR/pm_freeze_timeout"
    const val SYS_POWER_AUTOSLEEP = "$SYS_POWER_DIR/autosleep"
    const val SYS_POWER_WAKEUP_COUNT = "$SYS_POWER_DIR/wakeup_count"
    const val WQ_POWER_EFFICIENT = "/sys/module/workqueue/parameters/power_efficient"

    fun policyDir(policyId: Int) = "$CPUFREQ_ROOT/policy$policyId"
    fun policyGovDir(policyId: Int, governor: String) = "$CPUFREQ_ROOT/policy$policyId/$governor"
}
