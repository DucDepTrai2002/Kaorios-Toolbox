package com.kousei.kaorios.data

enum class SyncState {
    IDLE,
    RUNNING,
    SUCCESS,
    FAILURE
}

object ToolboxSyncTileResolver {
    const val DECAY_MS = 60_000L // 60s decay for SUCCESS/FAILURE
    const val RUNNING_TIMEOUT_MS = 10 * 60_000L // 10 minutes timeout for stale RUNNING

    fun parseState(persistedState: String?): SyncState {
        if (persistedState.isNullOrEmpty()) return SyncState.IDLE
        return try {
            SyncState.valueOf(persistedState)
        } catch (_: IllegalArgumentException) {
            SyncState.IDLE
        }
    }

    fun resolveState(
        persistedState: SyncState,
        persistedTimestamp: Long,
        now: Long
    ): SyncState {
        if (now < persistedTimestamp) {
            return when (persistedState) {
                SyncState.RUNNING -> SyncState.FAILURE
                SyncState.SUCCESS, SyncState.FAILURE, SyncState.IDLE -> SyncState.IDLE
            }
        }

        val elapsed = now - persistedTimestamp
        return when (persistedState) {
            SyncState.RUNNING -> {
                if (elapsed > RUNNING_TIMEOUT_MS) {
                    SyncState.FAILURE
                } else {
                    SyncState.RUNNING
                }
            }
            SyncState.SUCCESS -> {
                if (elapsed > DECAY_MS) {
                    SyncState.IDLE
                } else {
                    SyncState.SUCCESS
                }
            }
            SyncState.FAILURE -> {
                if (elapsed > DECAY_MS) {
                    SyncState.IDLE
                } else {
                    SyncState.FAILURE
                }
            }
            SyncState.IDLE -> SyncState.IDLE
        }
    }

    fun resolveState(
        persistedState: String?,
        persistedTimestamp: Long,
        now: Long
    ): SyncState = resolveState(parseState(persistedState), persistedTimestamp, now)

    fun shouldReplaceWork(persistedState: String?, resolvedState: SyncState): Boolean =
        persistedState == SyncState.RUNNING.name && resolvedState == SyncState.FAILURE
}
