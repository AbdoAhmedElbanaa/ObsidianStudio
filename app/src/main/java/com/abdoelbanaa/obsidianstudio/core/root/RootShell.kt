package com.abdoelbanaa.obsidianstudio.core.root

import com.abdoelbanaa.obsidianstudio.core.model.ChangeAuditEntry
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

data class ShellResult(
    val success: Boolean,
    val out: List<String>,
    val err: List<String>,
    val code: Int
) {
    val stdout: String get() = out.joinToString("\n")
    val stderr: String get() = err.joinToString("\n")
}

data class RootDiagnostics(
    val granted: Boolean = false,
    val uid: Int = -1,
    val seContext: String = "",
    val strategy: String = "",
    val suVersion: String = "",
    val lastError: String = ""
)

/**
 * Hardened persistent uid=0 root shell engine tailored for KazeSU, KernelSU, APatch & Magisk.
 *
 * Guarantees:
 * - Never caches a non-root /system/bin/sh fallback as the active root shell.
 * - Tries multiple su escalation strategies (/system/bin/su --mount-master, /system/bin/su, su, etc.)
 *   and explicitly verifies `id -u` == 0 before marking root as granted.
 * - Routes ALL sysfs/procfs reads, directory listings, existence checks, and writes through the
 *   verified uid=0 root shell so Android 14–17 SELinux restrictions never return empty data.
 */
object RootShell {

    private val _rootGranted = MutableStateFlow(false)
    val rootGranted: StateFlow<Boolean> = _rootGranted.asStateFlow()

    private val _diagnostics = MutableStateFlow(RootDiagnostics())
    val diagnostics: StateFlow<RootDiagnostics> = _diagnostics.asStateFlow()

    private val _auditLog = MutableStateFlow<List<ChangeAuditEntry>>(emptyList())
    val auditLog: StateFlow<List<ChangeAuditEntry>> = _auditLog.asStateFlow()

    private val originalValues = LinkedHashMap<String, String>()
    private val shellLock = Any()

    @Volatile
    private var rootShell: Shell? = null

    @Volatile
    private var fallbackNonRootShell: Shell? = null

    fun configure() {
        Shell.enableVerboseLogging = false
        try {
            Shell.setDefaultBuilder(
                Shell.Builder.create()
                    .setFlags(Shell.FLAG_MOUNT_MASTER)
                    .setTimeout(10)
            )
        } catch (_: Throwable) {
            // Builder already initialized
        }
    }

    /**
     * Force-closes any dead or non-root shell and attempts fresh uid=0 escalation.
     * Safe to call on launch, onResume, or when the user taps "Retry Root".
     */
    suspend fun probeRoot(forceReconnect: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        synchronized(shellLock) {
            if (!forceReconnect) {
                val cur = rootShell
                if (cur != null && cur.isAlive && verifyUidZero(cur)) {
                    _rootGranted.value = true
                    return@withContext true
                }
            }

            closeQuietly(rootShell)
            rootShell = null
            try {
                Shell.getCachedShell()?.let { cached ->
                    if (!cached.isRoot || forceReconnect) closeQuietly(cached)
                }
            } catch (_: Throwable) {
            }

            val strategies: List<Pair<String, () -> Shell>> = listOf(
                "/system/bin/su --mount-master" to {
                    Shell.Builder.create().setTimeout(8).build("/system/bin/su", "--mount-master")
                },
                "/system/bin/su" to {
                    Shell.Builder.create().setTimeout(8).build("/system/bin/su")
                },
                "su --mount-master" to {
                    Shell.Builder.create().setTimeout(8).build("su", "--mount-master")
                },
                "su" to {
                    Shell.Builder.create().setTimeout(8).build("su")
                },
                "/sbin/su" to {
                    Shell.Builder.create().setTimeout(8).build("/sbin/su")
                },
                "/debug_ramdisk/su" to {
                    Shell.Builder.create().setTimeout(8).build("/debug_ramdisk/su")
                },
                "/data/adb/ksu/bin/su" to {
                    Shell.Builder.create().setTimeout(8).build("/data/adb/ksu/bin/su")
                },
                "libsu default" to {
                    Shell.Builder.create().setFlags(Shell.FLAG_MOUNT_MASTER).setTimeout(8).build()
                }
            )

            var lastErr = "No su binary returned uid=0"
            for ((name, factory) in strategies) {
                var candidate: Shell? = null
                try {
                    candidate = factory()
                    if (candidate.isAlive && verifyUidZero(candidate)) {
                        val idRes = candidate.newJob()
                            .add("id -Z 2>/dev/null; su -v 2>/dev/null || su -V 2>/dev/null || echo KazeSU/SU")
                            .to(mutableListOf(), mutableListOf())
                            .exec()
                        val seCtx = idRes.out.getOrNull(0).orEmpty().trim()
                        val suVer = idRes.out.getOrNull(1).orEmpty().trim()
                        rootShell = candidate
                        _rootGranted.value = true
                        _diagnostics.value = RootDiagnostics(
                            granted = true,
                            uid = 0,
                            seContext = seCtx,
                            strategy = name,
                            suVersion = suVer,
                            lastError = ""
                        )
                        return@withContext true
                    } else {
                        closeQuietly(candidate)
                    }
                } catch (t: Throwable) {
                    lastErr = "$name: ${t.message ?: t.javaClass.simpleName}"
                    closeQuietly(candidate)
                }
            }

            _rootGranted.value = false
            _diagnostics.value = RootDiagnostics(
                granted = false,
                uid = android.os.Process.myUid(),
                seContext = "",
                strategy = "none",
                suVersion = "",
                lastError = lastErr
            )
            false
        }
    }

    private fun verifyUidZero(shell: Shell): Boolean {
        return try {
            val out = mutableListOf<String>()
            val res = shell.newJob().add("id -u").to(out, mutableListOf()).exec()
            res.isSuccess && out.firstOrNull()?.trim() == "0"
        } catch (_: Throwable) {
            false
        }
    }

    private fun ensureShellForExec(requireRoot: Boolean): Shell? {
        val current = rootShell
        if (current != null && current.isAlive) return current

        synchronized(shellLock) {
            val again = rootShell
            if (again != null && again.isAlive) return again

            // Attempt synchronous quick reconnect to /system/bin/su
            val quickCandidates = listOf(
                arrayOf("/system/bin/su", "--mount-master"),
                arrayOf("/system/bin/su"),
                arrayOf("su")
            )
            for (cmd in quickCandidates) {
                var s: Shell? = null
                try {
                    s = Shell.Builder.create().setTimeout(6).build(*cmd)
                    if (s.isAlive && verifyUidZero(s)) {
                        rootShell = s
                        _rootGranted.value = true
                        return s
                    } else {
                        closeQuietly(s)
                    }
                } catch (_: Throwable) {
                    closeQuietly(s)
                }
            }

            _rootGranted.value = false
            if (requireRoot) return null

            val nonRoot = fallbackNonRootShell
            if (nonRoot != null && nonRoot.isAlive) return nonRoot
            return try {
                val sh = Shell.Builder.create().setFlags(Shell.FLAG_NON_ROOT_SHELL).setTimeout(6).build("/system/bin/sh")
                fallbackNonRootShell = sh
                sh
            } catch (_: Throwable) {
                null
            }
        }
    }

    suspend fun exec(vararg commands: String): ShellResult = withContext(Dispatchers.IO) {
        execInternal(requireRoot = false, commands = commands)
    }

    suspend fun execRoot(vararg commands: String): ShellResult = withContext(Dispatchers.IO) {
        execInternal(requireRoot = true, commands = commands)
    }

    fun execBlocking(vararg commands: String): ShellResult =
        execInternal(requireRoot = false, commands = commands)

    private fun execInternal(requireRoot: Boolean, vararg commands: String): ShellResult {
        val shell = ensureShellForExec(requireRoot)
            ?: return ShellResult(
                success = false,
                out = emptyList(),
                err = listOf("Root shell unavailable (grant Obsidian Studio in KazeSU Manager)"),
                code = -13
            )
        return try {
            val out = mutableListOf<String>()
            val err = mutableListOf<String>()
            val res = shell.newJob().add(*commands).to(out, err).exec()
            ShellResult(res.isSuccess, out, err, res.code)
        } catch (t: Throwable) {
            // Reset broken shell so next call reconnects cleanly
            synchronized(shellLock) {
                if (shell === rootShell) {
                    closeQuietly(rootShell)
                    rootShell = null
                }
            }
            ShellResult(false, emptyList(), listOf(t.message ?: "Shell execution error"), -1)
        }
    }

    /**
     * Always reads via verified uid=0 root shell when root is active so SELinux never blocks
     * or truncates virtual /sys or /proc reads.
     */
    suspend fun readFile(path: String): String? = withContext(Dispatchers.IO) {
        val qPath = shellQuote(path)
        if (_rootGranted.value || rootShell?.isAlive == true) {
            val res = execRoot("cat $qPath 2>/dev/null")
            if (res.success) {
                val txt = res.stdout.trim()
                if (txt.isNotEmpty()) return@withContext txt
                // Check if file exists and is genuinely empty vs missing
                if (execRoot("[ -e $qPath ]").success) return@withContext ""
            }
            return@withContext null
        }

        // Non-root best-effort fallback
        val res = exec("cat $qPath 2>/dev/null")
        if (res.success && res.out.isNotEmpty()) return@withContext res.stdout.trim()
        try {
            val f = File(path)
            if (f.canRead()) return@withContext f.readText().trim()
        } catch (_: Throwable) {
        }
        null
    }

    /**
     * Single-roundtrip batched root reader for a list of sysfs/procfs paths.
     */
    suspend fun readMultiple(paths: List<String>): Map<String, String> = withContext(Dispatchers.IO) {
        if (paths.isEmpty()) return@withContext emptyMap()
        val script = buildString {
            for ((idx, p) in paths.withIndex()) {
                val qp = shellQuote(p)
                appendLine("echo \"@@K$idx@@\"")
                appendLine("cat $qp 2>/dev/null")
            }
            appendLine("echo \"@@END@@\"")
        }
        val res = exec(script)
        val result = LinkedHashMap<String, String>()
        var currentIdx = -1
        val buf = StringBuilder()

        fun flush() {
            if (currentIdx in paths.indices) {
                val value = buf.toString().trim()
                if (value.isNotEmpty()) {
                    result[paths[currentIdx]] = value
                }
            }
            buf.clear()
        }

        for (line in res.out) {
            if (line == "@@END@@") {
                flush()
                break
            }
            if (line.startsWith("@@K") && line.endsWith("@@")) {
                flush()
                currentIdx = line.substring(3, line.length - 2).toIntOrNull() ?: -1
            } else if (currentIdx >= 0) {
                if (buf.isNotEmpty()) buf.append('\n')
                buf.append(line)
            }
        }
        flush()
        result
    }

    suspend fun exists(path: String): Boolean = withContext(Dispatchers.IO) {
        val qPath = shellQuote(path)
        if (_rootGranted.value || rootShell?.isAlive == true) {
            return@withContext execRoot("[ -e $qPath ]").success
        }
        if (exec("[ -e $qPath ]").success) return@withContext true
        try {
            File(path).exists()
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun listDir(path: String): List<String> = withContext(Dispatchers.IO) {
        val qPath = shellQuote(path)
        if (_rootGranted.value || rootShell?.isAlive == true) {
            val res = execRoot("ls -1 $qPath 2>/dev/null")
            if (res.success) return@withContext res.out.map { it.trim() }.filter { it.isNotEmpty() }.sorted()
            return@withContext emptyList()
        }
        val res = exec("ls -1 $qPath 2>/dev/null")
        if (res.success && res.out.isNotEmpty()) {
            return@withContext res.out.map { it.trim() }.filter { it.isNotEmpty() }.sorted()
        }
        try {
            val list = File(path).list()
            if (!list.isNullOrEmpty()) return@withContext list.sorted()
        } catch (_: Throwable) {
        }
        emptyList()
    }

    suspend fun writeNode(
        path: String,
        value: String,
        label: String = "",
        recordAudit: Boolean = true
    ): Boolean = withContext(Dispatchers.IO) {
        if (!_rootGranted.value && !probeRoot(forceReconnect = false)) {
            if (recordAudit) {
                recordAuditEntry(path, "", value, false, "${label.ifBlank { path.substringAfterLast('/') }} (No Root)")
            }
            return@withContext false
        }

        val oldVal = readFile(path) ?: ""
        if (recordAudit && !originalValues.containsKey(path) && oldVal.isNotEmpty()) {
            synchronized(originalValues) {
                originalValues.putIfAbsent(path, oldVal)
            }
        }

        val qPath = shellQuote(path)
        val qVal = shellQuote(value)
        val cmd = """
            if [ ! -e $qPath ]; then
                echo "MISSING:$path" >&2
                exit 2
            fi
            chmod 0644 $qPath 2>/dev/null || chmod 0666 $qPath 2>/dev/null || true
            if echo $qVal > $qPath 2>/dev/null; then
                exit 0
            fi
            if printf '%s' $qVal > $qPath 2>/dev/null; then
                exit 0
            fi
            echo "WRITE_FAILED:$path" >&2
            exit 1
        """.trimIndent()

        val res = execRoot(cmd)
        val verified = if (res.success) (readFile(path) ?: value) else ""
        if (recordAudit) {
            val detailLabel = label.ifBlank { path.substringAfterLast('/') }
            val shownNew = if (res.success) verified.ifBlank { value } else "$value (${res.stderr.ifBlank { "err=${res.code}" }})"
            recordAuditEntry(path, oldVal, shownNew, res.success, detailLabel)
        }
        res.success
    }

    private fun recordAuditEntry(path: String, oldVal: String, newVal: String, success: Boolean, label: String) {
        val entry = ChangeAuditEntry(
            timestampMs = System.currentTimeMillis(),
            path = path,
            oldValue = oldVal,
            newValue = newVal,
            success = success,
            label = label
        )
        _auditLog.value = (listOf(entry) + _auditLog.value).take(200)
    }

    suspend fun writeBatch(
        knobs: Map<String, String>,
        recordAudit: Boolean = true
    ): Pair<Int, Int> = withContext(Dispatchers.IO) {
        if (!_rootGranted.value && !probeRoot(forceReconnect = false)) {
            return@withContext 0 to knobs.size
        }
        var applied = 0
        var failed = 0
        for ((path, value) in knobs) {
            if (writeNode(path, value, recordAudit = recordAudit)) {
                applied++
            } else {
                failed++
            }
        }
        applied to failed
    }

    suspend fun rollbackAllChanges(): Pair<Int, Int> = withContext(Dispatchers.IO) {
        val snapshot = synchronized(originalValues) { LinkedHashMap(originalValues) }
        var restored = 0
        var failed = 0
        for ((path, orig) in snapshot) {
            if (writeNode(path, orig, label = "Rollback", recordAudit = true)) {
                restored++
            } else {
                failed++
            }
        }
        restored to failed
    }

    fun clearAuditLog() {
        _auditLog.value = emptyList()
    }

    /**
     * Reads decompressed /proc/config.gz reliably even on Android builds where `zcat` is missing.
     */
    suspend fun readKernelConfigText(): String = withContext(Dispatchers.IO) {
        val cmd = """
            if [ -r /proc/config.gz ]; then
                gzip -dc /proc/config.gz 2>/dev/null \
                    || /data/adb/ksu/bin/busybox zcat /proc/config.gz 2>/dev/null \
                    || zcat /proc/config.gz 2>/dev/null \
                    || gunzip -c /proc/config.gz 2>/dev/null
            fi
        """.trimIndent()
        val res = if (_rootGranted.value) execRoot(cmd) else exec(cmd)
        if (res.out.size > 20) return@withContext res.stdout

        // Pure JVM GZIP fallback via base64 /proc/config.gz
        val b64Res = if (_rootGranted.value) {
            execRoot("base64 /proc/config.gz 2>/dev/null | tr -d '\\n'")
        } else {
            exec("base64 /proc/config.gz 2>/dev/null | tr -d '\\n'")
        }
        val b64 = b64Res.stdout.trim()
        if (b64.isNotEmpty()) {
            try {
                val rawBytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
                java.util.zip.GZIPInputStream(java.io.ByteArrayInputStream(rawBytes)).bufferedReader().use {
                    return@withContext it.readText()
                }
            } catch (_: Throwable) {
            }
        }
        ""
    }

    private fun closeQuietly(shell: Shell?) {
        try {
            shell?.close()
        } catch (_: Throwable) {
        }
    }

    fun shellQuote(input: String): String =
        "'" + input.replace("'", "'\\''") + "'"
}
