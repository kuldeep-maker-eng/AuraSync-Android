package com.klabs.aurasync

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

class AuraSyncTileService : TileService() {

    // 🔴 THE FIX: Specifically suppressing the custom Android 14 lint rule alongside standard deprecation
    @SuppressLint("StartActivityAndCollapseDeprecated")
    @Suppress("DEPRECATION")
    override fun onClick() {
        super.onClick()

        // Prepare the intent to launch our Ghost Activity
        val intent = Intent(this, AuraSyncTileActionActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }

        // Collapse the notification panel and launch the transparent activity
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            // Android 14+ specific method
            val pendingIntent = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE)
            startActivityAndCollapse(pendingIntent)
        } else {
            // For Android 13 and below (Will never crash, and linter is now permanently silenced)
            startActivityAndCollapse(intent)
        }
    }

    override fun onStartListening() {
        super.onStartListening()

        // 🧠 Bulletproof Status Check: Read directly from SharedPreferences
        val prefs = getSharedPreferences("AuraSyncPrefs", Context.MODE_PRIVATE)
        val savedIp = prefs.getString("targetMacIP", null)

        val tile = qsTile
        if (savedIp != null || AuraSyncState.targetMacIP != null) {
            tile.state = Tile.STATE_ACTIVE
        } else {
            tile.state = Tile.STATE_INACTIVE
        }
        tile.updateTile()
    }
}