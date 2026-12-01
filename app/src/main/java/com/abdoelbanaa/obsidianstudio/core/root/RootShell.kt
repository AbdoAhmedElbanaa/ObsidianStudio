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

object RootShell {

    private val _rootGranted = MutableStateFlow(false)
    val rootGranted: StateFlow<Boolean> = _rootGranted.asStateFlow()

    private val _auditLog = MutableStateFlow<List<ChangeAuditEntry>>(emptyList())
    val auditLog: StateFlow<List<ChangeAuditEntry>> = _auditLog.asStateFlow()

    private val originalValues = LinkedHashMap<String, String>()

    fun configure() {
        Shell.enableVerboseLogging = false
        Shell.setDefaultBuilder(
            Shell.Builder.create()
                .setFlags(Shell.FLAG_MOUNT_MASTER)
                .setTimeout(10)
        )
    }

    suspend fun probeRoot(): Boolean = withContext(Dispatchers.IO) {
        val granted = try {
            val shell = Shell.getShell()
            shell.isRoot
        } catch (_: Throwable) {
            false
        }
        _rootGranted.value = granted
        granted
    }

    suspend fun exec(vararg commands: String): ShellResult = withContext(Dispatchers.IO) {
        try {
            val res = Shell.cmd(*commands).exec()
            if (res.isSuccess && !_rootGranted.value) {
                _rootGranted.value = Shell.getShell().isRoot
            }
            ShellResult(res.isSuccess, res.out, res.err, res.code)
        } catch (t: Throwable) {
            ShellResult(false, emptyList(), listOf(t.message ?: "Shell error"), -1)
        }
    }

    fun execBlocking(vararg commands: String): ShellResult {
        return try {
            val res = Shell.cmd(*commands).exec()
            ShellResult(res.isSuccess, res.out, res.err, res.code)
        } catch (t: Throwable) {
            ShellResult(false, emptyList(), listOf(t.message ?: "Shell error"), -1)
        }
    }

    suspend fun readFile(path: String): String? = withContext(Dispatchers.IO) {
        try {
            val f = File(path)
            if (f.canRead()) {
                return@withContext f.readText().trim()
            }
        } catch (_: Throwable) {
        }
        val res = exec("cat ${shellQuote(path)} 2>/dev/null")
        if (res.success && res.out.isNotEmpty()) res.stdout.trim() else null
    }

    suspend fun exists(path: String): Boolean = withContext(Dispatchers.IO) {
        try {
            if (File(path).exists()) return@withContext true
        } catch (_: Throwable) {
        }
        exec("[ -e ${shellQuote(path)} ]").success
    }

    suspend fun listDir(path: String): List<String> = withContext(Dispatchers.IO) {
        try {
            val list = File(path).list()
            if (list != null) return@withContext list.sorted()
        } catch (_: Throwable) {
        }
        val res = exec("ls -1 ${shellQuote(path)} 2>/dev/null")
        if (res.success) res.out.filter { it.isNotBlank() }.sorted() else emptyList()
    }

    suspend fun writeNode(
        path: String,
        value: String,
        label: String = "",
        recordAudit: Boolean = true
    ): Boolean = withContext(Dispatchers.IO) {
        val oldVal = readFile(path) ?: ""
        if (recordAudit && !originalValues.containsKey(path) && oldVal.isNotEmpty()) {
            synchronized(originalValues) {
                originalValues.putIfAbsent(path, oldVal)
            }
        }
        val qPath = shellQuote(path)
        val qVal = shellQuote(value)
        val cmd = """
            if [ -e $qPath ]; then
                chmod 644 $qPath 2>/dev/null || true
                printf '%s' $qVal > $qPath 2>/dev/null || echo $qVal > $qPath
            else
                exit 2
            fi
        """.trimIndent()
        val res = exec(cmd)
        if (recordAudit) {
            val entry = ChangeAuditEntry(
                timestampMs = System.currentTimeMillis(),
                path = path,
                oldValue = oldVal,
                newValue = value,
                success = res.success,
                label = label.ifBlank { path.substringAfterLast('/') }
            )
            _auditLog.value = (listOf(entry) + _auditLog.value).take(200)
        }
        res.success
    }

    suspend fun writeBatch(
        knobs: Map<String, String>,
        recordAudit: Boolean = true
    ): Pair<Int, Int> = withContext(Dispatchers.IO) {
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

    fun shellQuote(input: String): String =
        "'" + input.replace("'", "'\\''") + "'"
}
