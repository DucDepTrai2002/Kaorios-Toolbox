package com.kousei.kaorios.data

import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.kousei.kaorios.R

class ToolboxSyncTileService : TileService() {

    typealias SyncState = com.kousei.kaorios.data.SyncState

    override fun onStartListening() {
        super.onStartListening()
        val prefs = applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val stateName = prefs.getString(KEY_STATE, SyncState.IDLE.name)
        val timestamp = prefs.getLong(KEY_TIMESTAMP, 0L)
        val now = System.currentTimeMillis()

        val state = ToolboxSyncTileResolver.resolveState(stateName, timestamp, now)
        if (state == SyncState.FAILURE && stateName == SyncState.RUNNING.name) {
            recordState(applicationContext, SyncState.FAILURE)
            try {
                WorkManager.getInstance(applicationContext).cancelUniqueWork(WORK_NAME)
            } catch (_: Throwable) {
            }
        }

        renderState(state)
    }

    override fun onClick() {
        super.onClick()
        val prefs = applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val currentState = prefs.getString(KEY_STATE, SyncState.IDLE.name)
        val timestamp = prefs.getLong(KEY_TIMESTAMP, 0L)
        val now = System.currentTimeMillis()
        val resolved = ToolboxSyncTileResolver.resolveState(currentState, timestamp, now)

        if (resolved == SyncState.FAILURE && currentState == SyncState.RUNNING.name) {
            try {
                WorkManager.getInstance(applicationContext).cancelUniqueWork(WORK_NAME)
            } catch (_: Throwable) {
            }
        }

        // Prevent duplicate work when already running
        if (resolved == SyncState.RUNNING) {
            renderState(SyncState.RUNNING)
            return
        }

        recordState(applicationContext, SyncState.RUNNING)
        renderState(SyncState.RUNNING)

        val policy = if (ToolboxSyncTileResolver.shouldReplaceWork(currentState, resolved)) {
            ExistingWorkPolicy.REPLACE
        } else {
            ExistingWorkPolicy.KEEP
        }
        val request = OneTimeWorkRequestBuilder<ToolboxManualSyncWorker>().build()
        WorkManager.getInstance(applicationContext).enqueueUniqueWork(
            WORK_NAME,
            policy,
            request
        )
    }

    private fun renderState(state: SyncState) {
        val tile = qsTile ?: return
        tile.icon = Icon.createWithResource(this, R.drawable.ic_tile_sync)
        tile.label = getString(R.string.tile_sync_label)
        val (tileState, subtitleRes) = when (state) {
            SyncState.IDLE -> Tile.STATE_INACTIVE to R.string.tile_sync_subtitle_idle
            SyncState.RUNNING -> Tile.STATE_ACTIVE to R.string.tile_sync_subtitle_updating
            SyncState.SUCCESS -> Tile.STATE_ACTIVE to R.string.tile_sync_subtitle_success
            SyncState.FAILURE -> Tile.STATE_INACTIVE to R.string.tile_sync_subtitle_failed
        }
        tile.state = tileState
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = getString(subtitleRes)
        }
        tile.updateTile()
    }

    companion object {
        private const val WORK_NAME = "toolbox_manual_sync_work"
        private const val PREFS_NAME = "toolbox_qs_tile"
        private const val KEY_STATE = "tile_sync_state"
        private const val KEY_TIMESTAMP = "tile_sync_timestamp"
        const val DECAY_MS = ToolboxSyncTileResolver.DECAY_MS
        const val RUNNING_TIMEOUT_MS = ToolboxSyncTileResolver.RUNNING_TIMEOUT_MS

        fun resolveState(
            persistedState: String?,
            persistedTimestamp: Long,
            now: Long
        ): SyncState = ToolboxSyncTileResolver.resolveState(persistedState, persistedTimestamp, now)

        fun resolveState(
            persistedState: SyncState,
            persistedTimestamp: Long,
            now: Long
        ): SyncState = ToolboxSyncTileResolver.resolveState(persistedState, persistedTimestamp, now)

        fun recordState(context: Context, state: SyncState) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_STATE, state.name)
                .putLong(KEY_TIMESTAMP, System.currentTimeMillis())
                .apply()
        }

        fun notifySyncFinished(context: Context, success: Boolean) {
            recordState(context, if (success) SyncState.SUCCESS else SyncState.FAILURE)
            try {
                requestListeningState(context, ComponentName(context, ToolboxSyncTileService::class.java))
            } catch (_: Throwable) {
                // requestListeningState may fail if ACTIVE_TILE metadata missing or other system issue
            }
        }
    }
}
