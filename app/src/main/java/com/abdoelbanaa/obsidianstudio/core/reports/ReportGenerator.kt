package com.abdoelbanaa.obsidianstudio.core.reports

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.abdoelbanaa.obsidianstudio.core.ai.AiDecisionEvent
import com.abdoelbanaa.obsidianstudio.core.ai.AiInferenceResult
import com.abdoelbanaa.obsidianstudio.core.data.ObsidianDatabase
import com.abdoelbanaa.obsidianstudio.core.model.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Serializable
data class FullDiagnosticBundle(
    val generatedAtIso: String,
    val reportType: String,
    val snapshot: HardwareSnapshot,
    val integrity: ObsidianIntegrityState,
    val batterySummary: BatteryAnalyticsSummary,
    val cpuClusters: List<CpuClusterState>,
    val recentDmesgIssues: List<DmesgLine>,
    val recentAuditEntries: List<ChangeAuditEntry>,
    val aiLiveState: AiInferenceResult? = null,
    val recentAiDecisions: List<AiDecisionEvent> = emptyList()
)

class ReportGenerator(
    private val context: Context,
    private val db: ObsidianDatabase
) {
    private val json = Json { prettyPrint = true; encodeDefaults = true }

    fun generateAndSave(
        reportType: String,
        title: String,
        snapshot: HardwareSnapshot,
        integrity: ObsidianIntegrityState,
        batterySummary: BatteryAnalyticsSummary,
        cpuClusters: List<CpuClusterState>,
        dmesgIssues: List<DmesgLine>,
        auditEntries: List<ChangeAuditEntry>,
        aiLiveState: AiInferenceResult? = null,
        aiDecisions: List<AiDecisionEvent> = emptyList()
    ): SavedReportMeta {
        val now = System.currentTimeMillis()
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(now))
        val iso = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US).format(Date(now))

        val dir = File(context.filesDir, "reports").apply { mkdirs() }
        val base = "obsidian_${reportType}_$stamp"

        val bundle = FullDiagnosticBundle(
            generatedAtIso = iso,
            reportType = reportType,
            snapshot = snapshot,
            integrity = integrity,
            batterySummary = batterySummary,
            cpuClusters = cpuClusters,
            recentDmesgIssues = dmesgIssues.take(80),
            recentAuditEntries = auditEntries.take(50),
            aiLiveState = aiLiveState,
            recentAiDecisions = aiDecisions.take(30)
        )

        val mdContent = buildMarkdown(title, bundle)
        val jsonContent = json.encodeToString(bundle)
        val htmlContent = buildHtml(title, bundle)

        val mdFile = File(dir, "$base.md").apply { writeText(mdContent) }
        val jsonFile = File(dir, "$base.json").apply { writeText(jsonContent) }
        val htmlFile = File(dir, "$base.html").apply { writeText(htmlContent) }

        val summary = "Kernel: ${integrity.utsRelease.ifBlank { snapshot.kernelVersion }} | " +
            "Bat: ${snapshot.batteryPct}% (${String.format(Locale.US, "%.1f", snapshot.batteryTempC)}°C) | " +
            "Govs: ${snapshot.littleGov}/${snapshot.bigGov} | ZRAM: ${String.format(Locale.US, "%.2fx", snapshot.zramRatio)}"

        val meta = SavedReportMeta(
            title = title,
            reportType = reportType,
            createdAtMs = now,
            markdownPath = mdFile.absolutePath,
            jsonPath = jsonFile.absolutePath,
            htmlPath = htmlFile.absolutePath,
            summaryText = summary
        )
        val rowId = db.insertReport(meta)
        return meta.copy(id = rowId)
    }

    fun buildMarkdown(title: String, b: FullDiagnosticBundle): String = buildString {
        val s = b.snapshot
        val i = b.integrity
        val bat = b.batterySummary
        appendLine("# Obsidian Studio — $title")
        appendLine()
        appendLine("- **Generated:** ${b.generatedAtIso}")
        appendLine("- **Device:** ${i.deviceModel} (`${i.socHardware}`)")
        appendLine("- **Kernel:** `${i.kernelBanner.ifBlank { s.kernelVersion }}`")
        appendLine("- **UTS Release:** `${i.utsRelease}`")
        appendLine("- **Root / KazeSU:** ${if (s.rootGranted) "Granted" else "No Root"} (${i.suVersion.ifBlank { "N/A" }}) | **SuSFS:** ${i.susfsVersion.ifBlank { "N/A" }} | **NoMount:** ${i.nomountDetected}")
        appendLine("- **BatteryPro V2 Features:** EAS=`${i.easActive}` | LPM C3/C4=`${i.lpmDeepSleepActive}` | Adreno Idler=`${i.adrenoIdlerActive}` | ARMv8.2 LSE=`${i.lseAtomicsActive}` | CRC32 CE=`${i.crc32CeActive}` | rq_stats OFF=`${i.rqStatsDisabled}` | I/O=`${i.defaultIoScheduler.ifBlank { "N/A" }}`")
        appendLine()
        appendLine("## 1. CPU & Governors")
        appendLine("- **LITTLE (policy0):** `${s.littleGov}` @ ${s.littleCurKhz / 1000} / ${s.littleMaxKhz / 1000} MHz")
        appendLine("- **BIG (policy6):** `${s.bigGov}` @ ${s.bigCurKhz / 1000} / ${s.bigMaxKhz / 1000} MHz")
        appendLine("- **Available Governors (${i.availableGovernors.size}):** ${i.availableGovernors.joinToString(", ")}")
        for (c in b.cpuClusters) {
            appendLine("### Policy ${c.policyId} (${c.governor})")
            for ((k, v) in c.governorParams) {
                appendLine("- `$k` = `$v`")
            }
        }
        appendLine()
        appendLine("## 2. GPU, Memory, ZRAM & PSI")
        appendLine("- **GPU:** ${s.gpuFreqMhz}/${s.gpuMaxFreqMhz} MHz | Busy: ${String.format(Locale.US, "%.0f%%", s.gpuBusyPct)} | Gov: `${s.gpuGov}` | Temp: ${String.format(Locale.US, "%.1f°C", s.gpuTempC)}")
        appendLine("- **RAM:** ${s.ramUsedMb}/${s.ramTotalMb} MB (Available: ${s.ramAvailableMb} MB, Cached: ${s.ramCachedMb} MB)")
        appendLine("- **ZRAM:** ${s.zramDiskMb} MB (`${s.zramAlgo}`) | Orig: ${String.format(Locale.US, "%.1f", s.zramOrigMb)} MB -> Compr: ${String.format(Locale.US, "%.1f", s.zramComprMb)} MB (**${String.format(Locale.US, "%.2fx", s.zramRatio)}**)")
        appendLine("- **MGLRU:** ${if (s.mglruEnabled) "Enabled" else "Disabled"}")
        appendLine("- **PSI (avg10):** CPU `${s.psiCpu.someAvg10}%` | MEM `${s.psiMem.someAvg10}%` (full `${s.psiMem.fullAvg10}%`) | IO `${s.psiIo.someAvg10}%`")
        appendLine()
        appendLine("## 3. Battery, Power & Thermal Analytics")
        appendLine("- **Battery:** ${s.batteryPct}% (${s.batteryStatus}) | ${s.batteryCurrentMa} mA @ ${s.batteryVoltageMv} mV (**${String.format(Locale.US, "%.2f W", s.batteryPowerW)}**) | Temp: ${String.format(Locale.US, "%.1f°C", s.batteryTempC)}")
        appendLine("- **Health:** ${s.batteryChargeFullMah}/${s.batteryDesignMah} mAh (${String.format(Locale.US, "%.1f%%", s.batteryHealthPct)}) | Cycles: ${s.batteryCycles} | Charger: ${s.chargerType}")
        appendLine("- **Session Analytics (${bat.sampleCount} samples):** SOT `${bat.sotMinutes} min` | Screen-Off `${bat.screenOffMinutes} min` | Deep Sleep `${String.format(Locale.US, "%.1f%%", bat.deepSleepPct)}`")
        appendLine("- **Drain Rates:** Active `${String.format(Locale.US, "%.2f%%/hr", bat.activeDrainPctPerHr)}` (avg ${bat.avgActiveCurrentMa} mA) | Idle `${String.format(Locale.US, "%.2f%%/hr", bat.idleDrainPctPerHr)}` (avg ${bat.avgIdleCurrentMa} mA)")
        appendLine("- **Hottest Sensor:** `${s.hottestZoneName}` @ ${String.format(Locale.US, "%.1f°C", s.hottestTempC)}")
        if (bat.wakelocks.isNotEmpty()) {
            appendLine("### Top Kernel Wakelocks")
            for (w in bat.wakelocks.take(10)) {
                appendLine("- `${w.name}`: ${w.totalTimeMs / 1000}s (${w.activeCount} wakes)")
            }
        }
        appendLine()
        appendLine("## 4. Kernel Diagnostics (`dmesg` Warnings & Errors: ${b.recentDmesgIssues.size})")
        if (b.recentDmesgIssues.isEmpty()) {
            appendLine("- No recent kernel errors or warnings captured.")
        } else {
            appendLine("```text")
            for (d in b.recentDmesgIssues.take(40)) {
                appendLine("[${d.level}][${d.timestamp}] ${d.message}")
            }
            appendLine("```")
        }
        if (b.recentAuditEntries.isNotEmpty()) {
            appendLine()
            appendLine("## 5. Recent Tuning Audit Trail")
            for (a in b.recentAuditEntries.take(20)) {
                appendLine("- `${a.path}`: `${a.oldValue}` -> `${a.newValue}` (${if (a.success) "OK" else "FAIL"})")
            }
        }
        b.aiLiveState?.let { ai ->
            appendLine()
            appendLine("## 6. Obsidian AI Engine Telemetry")
            appendLine("- **Detected Workload:** `${ai.winner.titleEn}` (${ai.confidencePct}%, MLP `${ai.inferenceMicros}us`)")
            appendLine("- **Thermal Sensors:** Skin `${String.format(Locale.US, "%.1f°C", ai.features.socTempC)}` | Bat `${String.format(Locale.US, "%.1f°C", ai.features.batTempC)}` | CPU Die `${String.format(Locale.US, "%.1f°C", ai.kernelLink.tempCpuC)}` | GPU `${String.format(Locale.US, "%.1f°C", ai.kernelLink.tempGpuC)}` | Slope `${String.format(Locale.US, "%+.1f°C/min", ai.features.tempSlopeCPerMin)}`")
            appendLine("- **Kernel AI Module (`/sys/kernel/obsidian_ai`):** ${if (ai.kernelLink.available) "Linked (${ai.kernelLink.totalInferences} inf, ${ai.kernelLink.totalTransitions} transitions, avg ${ai.kernelLink.avgInferenceUs}us)" else "Userspace Fallback"}")
            if (b.recentAiDecisions.isNotEmpty()) {
                appendLine("### Recent AI Discoveries & Actions")
                for (ev in b.recentAiDecisions.take(15)) {
                    appendLine("- `${ev.detectedClass.titleEn}` (${ev.confidencePct}%) -> **${ev.actionTaken}** (${ev.appLabel.ifBlank { ev.packageName }}): ${ev.details}")
                }
            }
        }
    }

    fun buildHtml(title: String, b: FullDiagnosticBundle): String {
        val mdEscaped = buildMarkdown(title, b)
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
        val s = b.snapshot
        return """
            <!DOCTYPE html>
            <html lang="en">
            <head>
            <meta charset="utf-8"/>
            <title>Obsidian Studio — $title</title>
            <style>
                body { font-family: -apple-system, Roboto, sans-serif; background:#0f1117; color:#e5e7eb; padding:24px; line-height:1.55; }
                .card { background:#181b25; border:1px solid #2d3245; border-radius:16px; padding:18px; margin-bottom:16px; }
                h1 { color:#a78bfa; margin-top:0; }
                .grid { display:grid; grid-template-columns:repeat(auto-fit,minmax(180px,1fr)); gap:12px; }
                .kpi { background:#11141d; border-radius:12px; padding:12px; border:1px solid #262b3d; }
                .kpi .lbl { color:#9ca3af; font-size:12px; }
                .kpi .val { color:#34d399; font-size:20px; font-weight:700; }
                pre { white-space:pre-wrap; background:#0b0d13; padding:14px; border-radius:12px; border:1px solid #262b3d; font-size:12px; }
            </style>
            </head>
            <body>
                <div class="card">
                    <h1>Obsidian Studio — $title</h1>
                    <p>${b.generatedAtIso} · ${b.integrity.deviceModel} · <code>${b.integrity.utsRelease.ifBlank { s.kernelVersion }}</code></p>
                    <div class="grid">
                        <div class="kpi"><div class="lbl">CPU Governors</div><div class="val">${s.littleGov} / ${s.bigGov}</div></div>
                        <div class="kpi"><div class="lbl">Battery</div><div class="val">${s.batteryPct}% (${String.format(Locale.US, "%.1f°C", s.batteryTempC)})</div></div>
                        <div class="kpi"><div class="lbl">ZRAM Ratio</div><div class="val">${String.format(Locale.US, "%.2fx", s.zramRatio)} (${s.zramAlgo})</div></div>
                        <div class="kpi"><div class="lbl">Deep Sleep</div><div class="val">${String.format(Locale.US, "%.1f%%", s.deepSleepPct)}</div></div>
                    </div>
                </div>
                <div class="card"><pre>$mdEscaped</pre></div>
            </body>
            </html>
        """.trimIndent()
    }

    fun shareFile(filePath: String, mimeType: String) {
        val file = File(filePath)
        if (!file.exists()) return
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Share Obsidian Report").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
