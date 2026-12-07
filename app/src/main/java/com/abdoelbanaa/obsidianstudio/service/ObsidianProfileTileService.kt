package com.abdoelbanaa.obsidianstudio.service

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.abdoelbanaa.obsidianstudio.ObsidianApplication
import kotlinx.coroutines.*

class ObsidianProfileTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        val app = application as? ObsidianApplication ?: return
        scope.launch {
            val currentId = app.preferences.settings.value.activeProfileId
            val next = app.profileEngine.nextCycleProfile(currentId)
            app.profileEngine.applyProfile(next)
            app.aiRuntime.notifyExternalProfileApplied(next.id)
            withContext(Dispatchers.Main) { updateTile() }
        }
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val app = application as? ObsidianApplication ?: return
        val active = app.profileEngine.findById(app.preferences.settings.value.activeProfileId)
        tile.label = active?.nameEn ?: "Obsidian Profile"
        tile.state = if (active?.id == "stock_obsidian") Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
        tile.updateTile()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
