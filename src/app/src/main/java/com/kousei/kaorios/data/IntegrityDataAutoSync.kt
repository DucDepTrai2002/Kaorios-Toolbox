package com.kousei.kaorios.data

import android.content.Context
import com.kousei.framework.KaoriosFramework
import com.kousei.kaorios.system.GlobalWriteResult
import com.kousei.kaorios.system.SettingsManager
import com.kousei.kaorios.system.SystemManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Sau khi Toolbox-data được làm mới, áp dụng file local vào Settings nếu công tắc auto bật.
 */
object IntegrityDataAutoSync {

    suspend fun syncPif(context: Context, systemManager: SystemManager): GlobalWriteResult = withContext(Dispatchers.IO) {
        val dataDir = File(context.filesDir, "Toolbox-data")
        val pifFile = File(dataDir, "Pif-props.json")
        if (pifFile.exists()) {
            val pifText = runCatching { pifFile.readText(Charsets.UTF_8) }.getOrNull().orEmpty()
            if (pifText.isNotBlank()) {
                return@withContext IntegrityApplyHelper.applyGlobalWithPlayStoreRestart(
                    systemManager,
                    KaoriosFramework.KAORIOS_PIF_CONFIG,
                    FrameworkSettingsHelper.normalizePifConfig(pifText.trim())
                )
            }
        }
        GlobalWriteResult(success = true, suggestFallback = false)
    }

    suspend fun syncKeybox(context: Context, systemManager: SystemManager): GlobalWriteResult = withContext(Dispatchers.IO) {
        val dataDir = File(context.filesDir, "Toolbox-data")
        val kb = File(dataDir, "Keybox.xml")
        try {
            KeyboxXmlValidator.validate(kb)
            val cleaned = FrameworkSettingsHelper.cleanAndValidateKeybox(kb.readText(Charsets.UTF_8))
            val profile = systemManager.getGlobalString(KaoriosFramework.KAORIOS_KEYBOX_ACTIVE_PROFILE, null)
            var slotsResult = GlobalWriteResult(success = true, suggestFallback = false)
            for ((slot, setting) in listOf(
                "hw" to KaoriosFramework.KAORIOS_KEYBOX_HW_XML,
                "rkp" to KaoriosFramework.KAORIOS_KEYBOX_RKP_XML
            )) {
                val slotFile = File(dataDir, "Keybox-$slot.xml")
                if (slotFile.isFile) {
                    val slotXml = FrameworkSettingsHelper.cleanAndValidateKeybox(slotFile.readText(Charsets.UTF_8))
                    slotsResult = slotsResult.combinedWith(systemManager.putGlobalString(setting, slotXml))
                }
            }
            val activeFile = File(dataDir, if (profile.equals("rkp", true)) "Keybox-rkp.xml" else "Keybox-hw.xml")
            val activeXml = if (activeFile.isFile) {
                FrameworkSettingsHelper.cleanAndValidateKeybox(activeFile.readText(Charsets.UTF_8))
            } else cleaned
            val profileResult = if (profile != null && !activeFile.isFile) {
                val profileKey = if (profile.equals("rkp", ignoreCase = true)) {
                    KaoriosFramework.KAORIOS_KEYBOX_RKP_XML
                } else {
                    KaoriosFramework.KAORIOS_KEYBOX_HW_XML
                }
                systemManager.putGlobalString(profileKey, cleaned)
            } else GlobalWriteResult(success = true, suggestFallback = false)
            slotsResult.combinedWith(profileResult).combinedWith(IntegrityApplyHelper.applyGlobalWithPlayStoreRestart(
                systemManager, KaoriosFramework.KAORIOS_KEYBOX_XML, activeXml
            ))
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            GlobalWriteResult(success = false, suggestFallback = false)
        }
    }

    suspend fun syncSecurityPatch(
        context: Context,
        systemManager: SystemManager,
        prefs: IntegrityAutoUpdatePreferences
    ): GlobalWriteResult = withContext(Dispatchers.IO) {
        val patch: String? = when (prefs.securityPatchSource) {
            IntegrityAutoUpdatePreferences.SECURITY_PATCH_SOURCE_TODAY ->
                SecurityPatchFormatter.todayYyyyMmDd()
            IntegrityAutoUpdatePreferences.SECURITY_PATCH_SOURCE_FROM_PIF -> {
                val dataDir = File(context.filesDir, "Toolbox-data")
                val pifFile = File(dataDir, "Pif-props.json")
                val pifText = if (pifFile.exists()) {
                    runCatching { pifFile.readText(Charsets.UTF_8) }.getOrNull().orEmpty()
                } else ""
                val map = FrameworkSettingsHelper.parsePifConfigToMap(pifText)
                SecurityPatchFormatter.compactFromPifSecurityPatchField(map["SECURITY_PATCH"])
            }
            else -> SecurityPatchFormatter.todayYyyyMmDd()
        }
        if (!patch.isNullOrBlank()) {
            return@withContext IntegrityApplyHelper.applyGlobalWithPlayStoreRestart(
                systemManager,
                KaoriosFramework.KAORIOS_SECURITY_PATCH,
                patch
            )
        }
        GlobalWriteResult(success = true, suggestFallback = false)
    }

    suspend fun syncAfterToolboxDataRefresh(
        context: Context,
        systemManager: SystemManager,
        prefs: IntegrityAutoUpdatePreferences,
        keyboxChanged: Boolean,
        dataChanged: Boolean = true
    ): Boolean = DataManager.syncMutex.withLock {
        withContext(Dispatchers.IO) {
            val dataDir = File(context.filesDir, "Toolbox-data")
            var applied = true
            suspend fun apply(marker: File, operation: suspend () -> GlobalWriteResult) {
                try {
                    if (operation().success) {
                        if (marker.exists() && !marker.delete()) applied = false
                    } else applied = false
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    applied = false
                }
            }
            val pif = File(dataDir, DataManager.PENDING_PIF_APPLY)
            val patch = File(dataDir, DataManager.PENDING_PATCH_APPLY)
            val keybox = File(dataDir, DataManager.PENDING_KEYBOX_APPLY)
            if (prefs.autoUpdatePif && (dataChanged || pif.isFile)) {
                apply(pif) { syncPif(context, systemManager) }
            }
            // Only a successfully validated download can leave a pending Keybox apply.
            if (prefs.autoUpdateKeybox && (keyboxChanged || keybox.isFile)) {
                apply(keybox) { syncKeybox(context, systemManager) }
            }
            if (prefs.autoUpdateSecurityPatch && (dataChanged || patch.isFile)) {
                apply(patch) { syncSecurityPatch(context, systemManager, prefs) }
            }
            applied
        }
    }

    suspend fun executeManualSync(
        context: Context,
        systemManager: SystemManager = SystemManager(context, SettingsManager(context).isFallbackEnabled),
        prefs: IntegrityAutoUpdatePreferences = IntegrityAutoUpdatePreferences(context),
        onProgress: ((String) -> Unit)? = null
    ): ToolboxSyncResult = withContext(Dispatchers.IO) {
        try {
            val result = DataManager.manualSync(context, onProgress = onProgress)
            when (result) {
                is ToolboxSyncResult.Success -> {
                    val applyFailed = !syncAfterToolboxDataRefresh(
                        context, systemManager, prefs, result.keyboxChanged, result.dataChanged
                    )

                    if (applyFailed) {
                        ToolboxSyncTileService.notifySyncFinished(context, success = false)
                        return@withContext ToolboxSyncResult.Failure("Failed to apply updated integrity settings")
                    }
                    ToolboxSyncTileService.notifySyncFinished(context, success = true)
                }
                is ToolboxSyncResult.Failure -> {
                    ToolboxSyncTileService.notifySyncFinished(context, success = false)
                }
            }
            result
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ToolboxSyncTileService.notifySyncFinished(context, success = false)
            ToolboxSyncResult.Failure(e.message ?: "Unknown error")
        }
    }
}
