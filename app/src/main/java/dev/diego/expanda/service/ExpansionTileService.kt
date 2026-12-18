package dev.diego.expanda.service

import dev.diego.expanda.R
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dev.diego.expanda.ExpandaApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class ExpansionTileService : TileService() {
    private val app by lazy { application as ExpandaApplication }
    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observation: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        observation?.cancel()
        observation = uiScope.launch {
            app.settingsRepository.settings.collectLatest {
                val active = AccessibilityStatus.isEnabled(this@ExpansionTileService) &&
                    it.expansionEnabled &&
                    !it.isPaused
                updateTile(active)
            }
        }
    }

    override fun onStopListening() {
        observation?.cancel()
        observation = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        if (!AccessibilityStatus.isEnabled(this)) {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pending = PendingIntent.getActivity(
                    this,
                    0,
                    intent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                startActivityAndCollapse(pending)
            } else {
                @Suppress("DEPRECATION")
                @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
                startActivityAndCollapse(intent)
            }
            return
        }
        val settings = app.settingsRepository
        val enable = !settings.settings.value.expansionEnabled || settings.settings.value.isPaused
        app.applicationScope.launch {
            if (enable) {
                settings.resume()
                settings.setEnabled(true)
            } else {
                settings.setEnabled(false)
            }
        }
    }

    override fun onDestroy() {
        uiScope.cancel()
        super.onDestroy()
    }

    private fun updateTile(active: Boolean) {
        val serviceEnabled = AccessibilityStatus.isEnabled(this)
        qsTile?.apply {
            state = when {
                !serviceEnabled -> Tile.STATE_INACTIVE
                active -> Tile.STATE_ACTIVE
                else -> Tile.STATE_INACTIVE
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                subtitle = when {
                    !serviceEnabled -> getString(R.string.svc_tile_enable)
                    active -> getString(R.string.svc_tile_on)
                    else -> getString(R.string.svc_tile_off)
                }
            }
            updateTile()
        }
    }
}
