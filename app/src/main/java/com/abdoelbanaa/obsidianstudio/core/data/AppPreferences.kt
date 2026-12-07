package com.abdoelbanaa.obsidianstudio.core.data

import android.content.Context
import android.content.SharedPreferences
import com.abdoelbanaa.obsidianstudio.core.ai.AiConfig
import com.abdoelbanaa.obsidianstudio.core.model.AppLanguage
import com.abdoelbanaa.obsidianstudio.core.model.AppThemeMode
import com.abdoelbanaa.obsidianstudio.core.model.DisplayConfig
import com.abdoelbanaa.obsidianstudio.core.model.FastChargeConfig
import com.abdoelbanaa.obsidianstudio.core.model.VibrationConfig
import com.abdoelbanaa.obsidianstudio.core.model.VibrationPreset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class UserSettings(
    val language: AppLanguage = AppLanguage.ARABIC,
    val themeMode: AppThemeMode = AppThemeMode.OBSIDIAN_DARK,
    val pollIntervalMs: Long = 1500L,
    val activeProfileId: String = "stock_obsidian",
    val applyOnBoot: Boolean = false,
    val bootDelaySeconds: Int = 20,
    val bootLoopGuardTripped: Boolean = false,
    val monitorServiceEnabled: Boolean = false,
    val chargeGuardEnabled: Boolean = false,
    val chargeStopPct: Int = 80,
    val chargeResumePct: Int = 75,
    val chargeMaxTempC: Float = 42f,
    val perAppEnabled: Boolean = false,
    val sysfsBookmarks: Set<String> = DEFAULT_BOOKMARKS
) {
    companion object {
        val DEFAULT_BOOKMARKS = setOf(
            "/sys/devices/system/cpu/cpufreq/policy0/scaling_governor",
            "/sys/devices/system/cpu/cpufreq/policy6/scaling_governor",
            "/sys/module/lpm_levels/parameters/sleep_disabled",
            "/sys/module/adreno_idler/parameters/adreno_idler_active",
            "/sys/class/kgsl/kgsl-3d0/devfreq/governor",
            "/sys/class/kgsl/kgsl-3d0/idle_timer",
            "/sys/block/sda/queue/scheduler",
            "/sys/kernel/obsidian_chg/fast_charge_mode",
            "/sys/kernel/obsidian_chg/true_charge_enabled",
            "/sys/kernel/obsidian_chg/status",
            "/proc/sys/vm/stat_interval",
            "/proc/sys/vm/dirty_writeback_centisecs",
            "/proc/sys/vm/swappiness",
            "/proc/sys/net/ipv4/tcp_congestion_control",
            "/sys/devices/platform/kcal_ctrl.0/kcal"
        )
    }
}

class AppPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("obsidian_studio_prefs", Context.MODE_PRIVATE)

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val _settings = MutableStateFlow(readAll())
    val settings: StateFlow<UserSettings> = _settings.asStateFlow()

    private val _aiConfig = MutableStateFlow(readAiConfig())
    val aiConfig: StateFlow<AiConfig> = _aiConfig.asStateFlow()

    private val _vibrationConfig = MutableStateFlow(readVibrationConfig())
    val vibrationConfig: StateFlow<VibrationConfig> = _vibrationConfig.asStateFlow()

    private val _customVibrationPresets = MutableStateFlow(readCustomVibrationPresets())
    val customVibrationPresets: StateFlow<List<VibrationPreset>> = _customVibrationPresets.asStateFlow()

    private val _displayConfig = MutableStateFlow(readDisplayConfig())
    val displayConfig: StateFlow<DisplayConfig> = _displayConfig.asStateFlow()

    private val _fastChargeConfig = MutableStateFlow(readFastChargeConfig())
    val fastChargeConfig: StateFlow<FastChargeConfig> = _fastChargeConfig.asStateFlow()

    private fun readAiConfig(): AiConfig {
        val raw = prefs.getString("ai_config_json", null) ?: return AiConfig()
        return try {
            json.decodeFromString<AiConfig>(raw)
        } catch (_: Throwable) {
            AiConfig()
        }
    }

    fun updateAiConfig(transform: (AiConfig) -> AiConfig) {
        val next = transform(_aiConfig.value)
        prefs.edit().putString("ai_config_json", json.encodeToString(next)).apply()
        _aiConfig.value = next
    }

    private fun readVibrationConfig(): VibrationConfig {
        val raw = prefs.getString("vibration_config_json", null) ?: return VibrationConfig()
        return try {
            json.decodeFromString<VibrationConfig>(raw)
        } catch (_: Throwable) {
            VibrationConfig()
        }
    }

    fun updateVibrationConfig(transform: (VibrationConfig) -> VibrationConfig): VibrationConfig {
        val next = transform(_vibrationConfig.value)
        prefs.edit().putString("vibration_config_json", json.encodeToString(next)).commit()
        _vibrationConfig.value = next
        return next
    }

    private fun readCustomVibrationPresets(): List<VibrationPreset> {
        val raw = prefs.getString("vibration_custom_presets_json", null) ?: return emptyList()
        return try {
            json.decodeFromString<List<VibrationPreset>>(raw)
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun saveCustomVibrationPreset(preset: VibrationPreset) {
        val current = _customVibrationPresets.value.filterNot { it.id == preset.id }
        val next = listOf(preset.copy(isBuiltIn = false)) + current
        prefs.edit().putString("vibration_custom_presets_json", json.encodeToString(next)).commit()
        _customVibrationPresets.value = next
    }

    fun deleteCustomVibrationPreset(id: String) {
        val next = _customVibrationPresets.value.filterNot { it.id == id }
        prefs.edit().putString("vibration_custom_presets_json", json.encodeToString(next)).commit()
        _customVibrationPresets.value = next
    }

    private fun readDisplayConfig(): DisplayConfig {
        val raw = prefs.getString("display_config_json", null) ?: return DisplayConfig()
        return try {
            json.decodeFromString<DisplayConfig>(raw)
        } catch (_: Throwable) {
            DisplayConfig()
        }
    }

    fun updateDisplayConfig(transform: (DisplayConfig) -> DisplayConfig): DisplayConfig {
        val next = transform(_displayConfig.value)
        prefs.edit().putString("display_config_json", json.encodeToString(next)).commit()
        _displayConfig.value = next
        return next
    }

    private fun readFastChargeConfig(): FastChargeConfig {
        val raw = prefs.getString("fast_charge_config_json", null) ?: return FastChargeConfig()
        return try {
            val decoded = json.decodeFromString<FastChargeConfig>(raw)
            decoded.copy(
                mode = decoded.mode.coerceIn(0, 2),
                critTempC = decoded.critTempC.coerceIn(44, 50),
                customFccMa = if (decoded.customFccMa <= 0) 0 else decoded.customFccMa.coerceIn(1000, 6000)
            )
        } catch (_: Throwable) {
            FastChargeConfig()
        }
    }

    fun updateFastChargeConfig(transform: (FastChargeConfig) -> FastChargeConfig): FastChargeConfig {
        val rawNext = transform(_fastChargeConfig.value)
        val next = rawNext.copy(
            mode = rawNext.mode.coerceIn(0, 2),
            critTempC = rawNext.critTempC.coerceIn(44, 50),
            customFccMa = if (rawNext.customFccMa <= 0) 0 else rawNext.customFccMa.coerceIn(1000, 6000)
        )
        prefs.edit().putString("fast_charge_config_json", json.encodeToString(next)).commit()
        _fastChargeConfig.value = next
        return next
    }

    private fun readAll(): UserSettings = UserSettings(
        language = AppLanguage.fromCode(prefs.getString("language", AppLanguage.ARABIC.code)),
        themeMode = AppThemeMode.fromCode(prefs.getString("theme_mode", AppThemeMode.OBSIDIAN_DARK.code)),
        pollIntervalMs = prefs.getLong("poll_interval_ms", 1500L).coerceIn(500L, 5000L),
        activeProfileId = prefs.getString("active_profile_id", "stock_obsidian") ?: "stock_obsidian",
        applyOnBoot = prefs.getBoolean("apply_on_boot", false),
        bootDelaySeconds = prefs.getInt("boot_delay_sec", 20).coerceIn(5, 60),
        bootLoopGuardTripped = prefs.getBoolean("boot_guard_tripped", false),
        monitorServiceEnabled = prefs.getBoolean("monitor_service", false),
        chargeGuardEnabled = prefs.getBoolean("charge_guard_enabled", false),
        chargeStopPct = prefs.getInt("charge_stop_pct", 80).coerceIn(50, 99),
        chargeResumePct = prefs.getInt("charge_resume_pct", 75).coerceIn(40, 95),
        chargeMaxTempC = prefs.getFloat("charge_max_temp_c", 42f).coerceIn(35f, 50f),
        perAppEnabled = prefs.getBoolean("per_app_enabled", false),
        sysfsBookmarks = prefs.getStringSet("sysfs_bookmarks", UserSettings.DEFAULT_BOOKMARKS)
            ?: UserSettings.DEFAULT_BOOKMARKS
    )

    fun update(transform: (UserSettings) -> UserSettings) {
        val next = transform(_settings.value)
        prefs.edit()
            .putString("language", next.language.code)
            .putString("theme_mode", next.themeMode.code)
            .putLong("poll_interval_ms", next.pollIntervalMs)
            .putString("active_profile_id", next.activeProfileId)
            .putBoolean("apply_on_boot", next.applyOnBoot)
            .putInt("boot_delay_sec", next.bootDelaySeconds)
            .putBoolean("boot_guard_tripped", next.bootLoopGuardTripped)
            .putBoolean("monitor_service", next.monitorServiceEnabled)
            .putBoolean("charge_guard_enabled", next.chargeGuardEnabled)
            .putInt("charge_stop_pct", next.chargeStopPct)
            .putInt("charge_resume_pct", next.chargeResumePct)
            .putFloat("charge_max_temp_c", next.chargeMaxTempC)
            .putBoolean("per_app_enabled", next.perAppEnabled)
            .putStringSet("sysfs_bookmarks", next.sysfsBookmarks)
            .apply()
        _settings.value = next
    }

    fun isBootAttemptPending(): Boolean = prefs.getBoolean("boot_attempt_pending", false)

    fun setBootAttemptPending(pending: Boolean) {
        prefs.edit().putBoolean("boot_attempt_pending", pending).apply()
    }
}
