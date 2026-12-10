package pl.miccast.live

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * User-controlled microphone toggle. Does not start Google Home's mirroring
 * or bypass Android's per-session capture consent. If the Google Home Cast
 * session remains active, the toggle only controls the local microphone.
 */
class MicQuickTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        refreshState()
    }

    override fun onClick() {
        super.onClick()
        if (LiveMicService.isRunning) {
            startService(Intent(this, LiveMicService::class.java).setAction(LiveMicService.ACTION_STOP))
            qsTile?.apply {
                state = Tile.STATE_INACTIVE
                label = "MicCast OFF"
                updateTile()
            }
            return
        }

        // Bring the app to the foreground before requesting RECORD_AUDIO:
        // Android restricts background starts of microphone foreground services.
        val open = {
            val intent = Intent(this, LiveActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(LiveActivity.EXTRA_TOGGLE_FROM_TILE, true)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pi = PendingIntent.getActivity(
                    this, 23, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                startActivityAndCollapse(pi)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        }
        if (isLocked) unlockAndRun { open() } else open()
    }

    private fun refreshState() {
        qsTile?.apply {
            label = if (LiveMicService.isRunning) "MicCast ON" else "MicCast"
            state = if (LiveMicService.isRunning) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            icon = Icon.createWithResource(this@MicQuickTileService, android.R.drawable.ic_btn_speak_now)
            updateTile()
        }
    }
}
