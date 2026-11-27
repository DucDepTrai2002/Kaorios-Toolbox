package com.kousei.kaorios.data

/**
 * Result of a manual Toolbox data sync operation.
 * Distinguishes network/validation failures from successful no-change syncs.
 */
sealed interface ToolboxSyncResult {
    /**
     * Sync completed successfully.
     * @param dataChanged true if new generation was downloaded and published,
     *                    false if remote generation matched local (up-to-date)
     * @param keyboxChanged true if Keybox was updated (when independent API is used)
     * @param warnings Non-fatal issues (e.g., Keybox API unavailable but LKG exists)
     */
    data class Success(
        val dataChanged: Boolean,
        val keyboxChanged: Boolean = false,
        val warnings: List<String> = emptyList()
    ) : ToolboxSyncResult {
        val presentation: ToolboxSyncPresentation get() = when {
            warnings.isEmpty() -> ToolboxSyncPresentation.SUCCESS
            dataChanged || keyboxChanged -> ToolboxSyncPresentation.PARTIAL
            else -> ToolboxSyncPresentation.KEYBOX_RETAINED
        }
    }

    /**
     * Sync failed due to network error, validation failure, or other exception.
     * Last-known-good local data remains intact.
     * @param reason Human-readable failure reason (optional, for logging)
     */
    data class Failure(val reason: String? = null) : ToolboxSyncResult
}

enum class ToolboxSyncPresentation { SUCCESS, PARTIAL, KEYBOX_RETAINED }
