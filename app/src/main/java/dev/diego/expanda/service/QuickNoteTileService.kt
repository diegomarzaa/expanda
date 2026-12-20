package dev.diego.expanda.service

import android.app.PendingIntent
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import dev.diego.expanda.R
import dev.diego.expanda.ui.notes.QuickNoteActivity

/** Quick settings button that opens an empty note over whatever is on screen. */
class QuickNoteTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) unlockAndRun(::openNote) else openNote()
    }

    private fun openNote() {
        val intent = Intent(this, QuickNoteActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(
                PendingIntent.getActivity(this, 1, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
            )
        } else {
            @Suppress("DEPRECATION")
            @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(intent)
        }
    }

    companion object {
        /** Asks Android to offer adding the button, so the user does not have to edit the panel. */
        @RequiresApi(Build.VERSION_CODES.TIRAMISU)
        fun requestAdd(context: Context) {
            context.getSystemService(StatusBarManager::class.java)?.requestAddTileService(
                ComponentName(context, QuickNoteTileService::class.java),
                context.getString(R.string.qn_tile_label),
                Icon.createWithResource(context, R.drawable.ic_qs_note),
                context.mainExecutor,
            ) {}
        }
    }
}
