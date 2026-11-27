package com.kousei.kaorios.data

import com.kousei.framework.KaoriosFramework
import com.kousei.kaorios.system.GlobalWriteResult
import com.kousei.kaorios.system.SystemManager

/**
 * Ghi Global cho PIF / Keybox / Security patch, bump thời gian framework, rồi force-stop Play Store + GMS.
 * Lưu ý: [SystemManager.putGlobalString] đã tự động bump [com.kousei.framework.KaoriosFramework.KAORIOS_TIME]
 * bên trong thông qua [com.kousei.framework.KaoriosFramework.putGlobalString], nên không cần gọi bump riêng.
 */
object IntegrityApplyHelper {

    private val INTEGRITY_KEYS = setOf(
        KaoriosFramework.KAORIOS_PIF_CONFIG,
        KaoriosFramework.KAORIOS_KEYBOX_XML,
        KaoriosFramework.KAORIOS_SECURITY_PATCH
    )

    fun applyGlobalWithPlayStoreRestart(systemManager: SystemManager, key: String, value: String): GlobalWriteResult {
        val stored = when (key) {
            KaoriosFramework.KAORIOS_SECURITY_PATCH ->
                SecurityPatchFormatter.toDigitsOnlyYyyyMmDdOrEmpty(value)
            else -> value
        }
        val r1 = systemManager.putGlobalString(key, stored)
        if (!r1.valueWritten) return r1
        if (key in INTEGRITY_KEYS) {
            systemManager.forceStopPlayStoresAfterIntegrityChange()
        }
        return r1
    }
}
