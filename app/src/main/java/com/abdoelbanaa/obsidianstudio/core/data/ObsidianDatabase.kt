package com.abdoelbanaa.obsidianstudio.core.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.abdoelbanaa.obsidianstudio.core.ai.*
import com.abdoelbanaa.obsidianstudio.core.model.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class ObsidianDatabase(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Volatile
    private var cachedLatestSampleMs: Long = -1L

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE telemetry_samples (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                timestamp_ms INTEGER NOT NULL,
                battery_pct INTEGER NOT NULL,
                current_ma INTEGER NOT NULL,
                voltage_mv INTEGER NOT NULL,
                temp_c REAL NOT NULL,
                cpu_load_pct REAL NOT NULL,
                gpu_busy_pct REAL NOT NULL,
                hottest_temp_c REAL NOT NULL,
                screen_on INTEGER NOT NULL,
                charging INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_samples_ts ON telemetry_samples(timestamp_ms)")

        db.execSQL(
            """
            CREATE TABLE kernel_profiles (
                id TEXT PRIMARY KEY,
                name_en TEXT NOT NULL,
                name_ar TEXT NOT NULL,
                desc_en TEXT NOT NULL,
                desc_ar TEXT NOT NULL,
                category TEXT NOT NULL,
                knobs_json TEXT NOT NULL,
                created_at_ms INTEGER NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE per_app_rules (
                package_name TEXT PRIMARY KEY,
                app_label TEXT NOT NULL,
                profile_id TEXT NOT NULL,
                enabled INTEGER NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE saved_reports (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                report_type TEXT NOT NULL,
                created_at_ms INTEGER NOT NULL,
                markdown_path TEXT NOT NULL,
                json_path TEXT NOT NULL,
                html_path TEXT NOT NULL,
                summary_text TEXT NOT NULL
            )
            """.trimIndent()
        )
        createAiTables(db)
    }

    private fun createAiTables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS ai_decisions (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                timestamp_ms INTEGER NOT NULL,
                detected_class INTEGER NOT NULL,
                confidence_pct INTEGER NOT NULL,
                package_name TEXT NOT NULL,
                app_label TEXT NOT NULL,
                action_taken TEXT NOT NULL,
                details TEXT NOT NULL,
                inference_us INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_ai_dec_ts ON ai_decisions(timestamp_ms)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS ai_app_memory (
                package_name TEXT PRIMARY KEY,
                app_label TEXT NOT NULL,
                policy TEXT NOT NULL,
                gaming_bias REAL NOT NULL,
                compute_bias REAL NOT NULL,
                accept_count INTEGER NOT NULL,
                dismiss_count INTEGER NOT NULL,
                last_seen_ms INTEGER NOT NULL,
                media_bias REAL NOT NULL DEFAULT 0.0
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            createAiTables(db)
        }
        if (oldVersion < 3) {
            try {
                db.execSQL("ALTER TABLE ai_app_memory ADD COLUMN media_bias REAL NOT NULL DEFAULT 0.0")
            } catch (_: Throwable) {
                // Column already exists on fresh v3 installs
            }
        }
    }

    // --- Telemetry Samples ---

    fun insertTelemetrySample(sample: TelemetrySample) {
        val cv = ContentValues().apply {
            put("timestamp_ms", sample.timestampMs)
            put("battery_pct", sample.batteryPct)
            put("current_ma", sample.currentMa)
            put("voltage_mv", sample.voltageMv)
            put("temp_c", sample.tempC)
            put("cpu_load_pct", sample.cpuLoadPct)
            put("gpu_busy_pct", sample.gpuBusyPct)
            put("hottest_temp_c", sample.hottestTempC)
            put("screen_on", if (sample.screenOn) 1 else 0)
            put("charging", if (sample.charging) 1 else 0)
        }
        writableDatabase.insert("telemetry_samples", null, cv)
        cachedLatestSampleMs = sample.timestampMs
        // Retain last 7 days
        val cutoff = System.currentTimeMillis() - 7L * 24L * 3600L * 1000L
        writableDatabase.delete("telemetry_samples", "timestamp_ms < ?", arrayOf(cutoff.toString()))
    }

    fun getTelemetrySamplesSince(sinceMs: Long, limit: Int = 2000): List<TelemetrySample> {
        val list = mutableListOf<TelemetrySample>()
        readableDatabase.rawQuery(
            "SELECT * FROM telemetry_samples WHERE timestamp_ms >= ? ORDER BY timestamp_ms ASC LIMIT ?",
            arrayOf(sinceMs.toString(), limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    TelemetrySample(
                        id = c.getLong(0),
                        timestampMs = c.getLong(1),
                        batteryPct = c.getInt(2),
                        currentMa = c.getInt(3),
                        voltageMv = c.getInt(4),
                        tempC = c.getFloat(5),
                        cpuLoadPct = c.getFloat(6),
                        gpuBusyPct = c.getFloat(7),
                        hottestTempC = c.getFloat(8),
                        screenOn = c.getInt(9) == 1,
                        charging = c.getInt(10) == 1
                    )
                )
            }
        }
        return list
    }

    fun getLatestTelemetryTimestampMs(): Long {
        val cached = cachedLatestSampleMs
        if (cached >= 0L) return cached
        readableDatabase.rawQuery("SELECT MAX(timestamp_ms) FROM telemetry_samples", null).use { c ->
            val v = if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else 0L
            cachedLatestSampleMs = v
            return v
        }
    }

    fun clearTelemetrySamples() {
        writableDatabase.delete("telemetry_samples", null, null)
        cachedLatestSampleMs = 0L
    }

    // --- Custom Profiles ---

    fun saveCustomProfile(profile: KernelProfile) {
        val cv = ContentValues().apply {
            put("id", profile.id)
            put("name_en", profile.nameEn)
            put("name_ar", profile.nameAr)
            put("desc_en", profile.descriptionEn)
            put("desc_ar", profile.descriptionAr)
            put("category", profile.category)
            put("knobs_json", json.encodeToString(profile.knobs))
            put("created_at_ms", profile.createdAtMs)
        }
        writableDatabase.insertWithOnConflict("kernel_profiles", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun getCustomProfiles(): List<KernelProfile> {
        val list = mutableListOf<KernelProfile>()
        readableDatabase.rawQuery("SELECT * FROM kernel_profiles ORDER BY created_at_ms DESC", null).use { c ->
            while (c.moveToNext()) {
                val knobs = try {
                    json.decodeFromString<Map<String, String>>(c.getString(6))
                } catch (_: Throwable) {
                    emptyMap()
                }
                list.add(
                    KernelProfile(
                        id = c.getString(0),
                        nameEn = c.getString(1),
                        nameAr = c.getString(2),
                        descriptionEn = c.getString(3),
                        descriptionAr = c.getString(4),
                        category = c.getString(5),
                        isBuiltIn = false,
                        knobs = knobs,
                        createdAtMs = c.getLong(7)
                    )
                )
            }
        }
        return list
    }

    fun deleteCustomProfile(id: String) {
        writableDatabase.delete("kernel_profiles", "id = ?", arrayOf(id))
    }

    // --- Per-App Rules ---

    fun savePerAppRule(rule: PerAppRule) {
        val cv = ContentValues().apply {
            put("package_name", rule.packageName)
            put("app_label", rule.appLabel)
            put("profile_id", rule.profileId)
            put("enabled", if (rule.enabled) 1 else 0)
        }
        writableDatabase.insertWithOnConflict("per_app_rules", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun getPerAppRules(): List<PerAppRule> {
        val list = mutableListOf<PerAppRule>()
        readableDatabase.rawQuery("SELECT * FROM per_app_rules ORDER BY app_label ASC", null).use { c ->
            while (c.moveToNext()) {
                list.add(
                    PerAppRule(
                        packageName = c.getString(0),
                        appLabel = c.getString(1),
                        profileId = c.getString(2),
                        enabled = c.getInt(3) == 1
                    )
                )
            }
        }
        return list
    }

    fun deletePerAppRule(packageName: String) {
        writableDatabase.delete("per_app_rules", "package_name = ?", arrayOf(packageName))
    }

    // --- Saved Reports ---

    fun insertReport(meta: SavedReportMeta): Long {
        val cv = ContentValues().apply {
            put("title", meta.title)
            put("report_type", meta.reportType)
            put("created_at_ms", meta.createdAtMs)
            put("markdown_path", meta.markdownPath)
            put("json_path", meta.jsonPath)
            put("html_path", meta.htmlPath)
            put("summary_text", meta.summaryText)
        }
        return writableDatabase.insert("saved_reports", null, cv)
    }

    fun getSavedReports(): List<SavedReportMeta> {
        val list = mutableListOf<SavedReportMeta>()
        readableDatabase.rawQuery("SELECT * FROM saved_reports ORDER BY created_at_ms DESC", null).use { c ->
            while (c.moveToNext()) {
                list.add(
                    SavedReportMeta(
                        id = c.getLong(0),
                        title = c.getString(1),
                        reportType = c.getString(2),
                        createdAtMs = c.getLong(3),
                        markdownPath = c.getString(4),
                        jsonPath = c.getString(5),
                        htmlPath = c.getString(6),
                        summaryText = c.getString(7)
                    )
                )
            }
        }
        return list
    }

    fun deleteReport(id: Long) {
        writableDatabase.delete("saved_reports", "id = ?", arrayOf(id.toString()))
    }

    // --- Obsidian AI Decisions & Online App Memory ---

    fun insertAiDecision(event: AiDecisionEvent): Long {
        val cv = ContentValues().apply {
            put("timestamp_ms", event.timestampMs)
            put("detected_class", event.detectedClass.kernelId)
            put("confidence_pct", event.confidencePct)
            put("package_name", event.packageName)
            put("app_label", event.appLabel)
            put("action_taken", event.actionTaken)
            put("details", event.details)
            put("inference_us", event.inferenceMicros)
        }
        val id = writableDatabase.insert("ai_decisions", null, cv)
        writableDatabase.execSQL(
            "DELETE FROM ai_decisions WHERE id NOT IN (SELECT id FROM ai_decisions ORDER BY timestamp_ms DESC LIMIT 250)"
        )
        return id
    }

    fun getRecentAiDecisions(limit: Int = 80): List<AiDecisionEvent> {
        val list = mutableListOf<AiDecisionEvent>()
        readableDatabase.rawQuery(
            "SELECT * FROM ai_decisions ORDER BY timestamp_ms DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    AiDecisionEvent(
                        id = c.getLong(0),
                        timestampMs = c.getLong(1),
                        detectedClass = AiWorkloadClass.fromKernelId(c.getInt(2)),
                        confidencePct = c.getInt(3),
                        packageName = c.getString(4),
                        appLabel = c.getString(5),
                        actionTaken = c.getString(6),
                        details = c.getString(7),
                        inferenceMicros = c.getLong(8)
                    )
                )
            }
        }
        return list
    }

    fun clearAiDecisions() {
        writableDatabase.delete("ai_decisions", null, null)
    }

    fun saveAiAppMemory(entry: AiAppMemoryEntry) {
        val cv = ContentValues().apply {
            put("package_name", entry.packageName)
            put("app_label", entry.appLabel)
            put("policy", entry.policy.code)
            put("gaming_bias", entry.gamingBias)
            put("compute_bias", entry.computeBias)
            put("accept_count", entry.acceptCount)
            put("dismiss_count", entry.dismissCount)
            put("last_seen_ms", entry.lastSeenMs)
            put("media_bias", entry.mediaBias)
        }
        writableDatabase.insertWithOnConflict("ai_app_memory", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun getAiAppMemory(packageName: String): AiAppMemoryEntry? {
        if (packageName.isBlank()) return null
        readableDatabase.rawQuery(
            "SELECT package_name, app_label, policy, gaming_bias, compute_bias, accept_count, dismiss_count, last_seen_ms, media_bias FROM ai_app_memory WHERE package_name = ?",
            arrayOf(packageName)
        ).use { c ->
            if (c.moveToFirst()) {
                return AiAppMemoryEntry(
                    packageName = c.getString(0),
                    appLabel = c.getString(1),
                    policy = AiAppPolicy.fromCode(c.getString(2)),
                    gamingBias = c.getFloat(3),
                    computeBias = c.getFloat(4),
                    acceptCount = c.getInt(5),
                    dismissCount = c.getInt(6),
                    lastSeenMs = c.getLong(7),
                    mediaBias = if (c.columnCount > 8) c.getFloat(8) else 0f
                )
            }
        }
        return null
    }

    fun getAllAiAppMemories(): List<AiAppMemoryEntry> {
        val list = mutableListOf<AiAppMemoryEntry>()
        readableDatabase.rawQuery(
            "SELECT package_name, app_label, policy, gaming_bias, compute_bias, accept_count, dismiss_count, last_seen_ms, media_bias FROM ai_app_memory ORDER BY last_seen_ms DESC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    AiAppMemoryEntry(
                        packageName = c.getString(0),
                        appLabel = c.getString(1),
                        policy = AiAppPolicy.fromCode(c.getString(2)),
                        gamingBias = c.getFloat(3),
                        computeBias = c.getFloat(4),
                        acceptCount = c.getInt(5),
                        dismissCount = c.getInt(6),
                        lastSeenMs = c.getLong(7),
                        mediaBias = if (c.columnCount > 8) c.getFloat(8) else 0f
                    )
                )
            }
        }
        return list
    }

    fun deleteAiAppMemory(packageName: String) {
        writableDatabase.delete("ai_app_memory", "package_name = ?", arrayOf(packageName))
    }

    fun clearAllAiAppMemories() {
        writableDatabase.delete("ai_app_memory", null, null)
    }

    companion object {
        private const val DB_NAME = "obsidian_studio.db"
        private const val DB_VERSION = 3
    }
}
