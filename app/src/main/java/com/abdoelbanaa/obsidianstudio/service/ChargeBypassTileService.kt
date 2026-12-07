package com.abdoelbanaa.obsidianstudio.service

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.abdoelbanaa.obsidianstudio.ObsidianApplication
import com.abdoelbanaa.obsidianstudio.core.kernel.KernelPaths
import com.abdoelbanaa.obsidianstudio.core.root.RootShell
import kotlinx.coroutines.*

class ChargeBypassTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartListening() {
        super.onStartListening()
        scope.launch { refreshTile() }
    }

    override fun onClick() {
        super.onClick()
        val app = application as? ObsidianApplication ?: return
        scope.launch {
            val cur = isBypassActive()
            val nextBypass = !cur
            if (app.kernelRepository.setChargeBypass(nextBypass)) {
                app.aiRuntime.notifyExternalChargeBypassChanged(nextBypass)
            }
            refreshTile()
        }
    }

    private suspend fun isBypassActive(): Boolean {
        val vals = RootShell.readMultiple(KernelPaths.BYPASS_CHARGE_NODES)
        return (vals["${KernelPaths.BATTERY_ROOT}/battery_charging_enabled"]?.trim() == "0") ||
            (vals["${KernelPaths.BATTERY_ROOT}/charging_enabled"]?.trim() == "0") ||
            (vals["${KernelPaths.BATTERY_ROOT}/input_suspend"]?.trim() == "1")
    }

    private suspend fun refreshTile() {
        val suspended = isBypassActive()
        withContext(Dispatchers.Main) {
            val tile = qsTile ?: return@withContext
            tile.state = if (suspended) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            tile.label = if (suspended) "Bypass ON" else "Charge Bypass"
            tile.updateTile()
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
