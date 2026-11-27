package com.kousei.kaorios.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

/** Minimal PIF device preset from the validated Kow catalog. */
data class PifDevicePreset(
    val name: String,
    val manufacturer: String = "Google",
    val brand: String = "google",
    val model: String,
    val device: String,
    val product: String,
    val fingerprint: String,
    val securityPatch: String,
    val deviceInitialSdkInt: String
) {
    /**
     * Serializes this preset to a minimal flat PIF JSON string expected by PlayIntegritySpoofService.
     */
    fun toJsonString(): String {
        val obj = JSONObject()
        obj.put("MANUFACTURER", manufacturer)
        obj.put("BRAND", brand)
        obj.put("MODEL", model)
        obj.put("PRODUCT", product)
        obj.put("DEVICE", device)
        obj.put("FINGERPRINT", fingerprint)
        obj.put("SECURITY_PATCH", securityPatch)
        obj.put("DEVICE_INITIAL_SDK_INT", deviceInitialSdkInt)
        return obj.toString(2)
    }

    fun toPropsString(): String {
        return listOf(
            "MANUFACTURER=$manufacturer",
            "BRAND=$brand",
            "MODEL=$model",
            "PRODUCT=$product",
            "DEVICE=$device",
            "FINGERPRINT=$fingerprint",
            "SECURITY_PATCH=$securityPatch",
            "DEVICE_INITIAL_SDK_INT=$deviceInitialSdkInt"
        ).joinToString("\n")
    }
}

object PifDeviceCatalog {

    const val PIF_DEVICES_FILENAME = "pif-devices.json"

    private val productPattern = Regex("[a-z0-9]+_beta")
    private val patchPattern = Regex("\\d{4}-\\d{2}-\\d{2}")
    private val modelPattern = Regex("Pixel [A-Za-z0-9 ]+")

    internal fun isSafeProduct(product: String): Boolean = productPattern.matches(product)

    fun parsePresetsJson(jsonString: String): List<PifDevicePreset> {
        val devices = JSONObject(jsonString).optJSONArray("devices") ?: return emptyList()
        if (devices.length() == 0) return emptyList()
        val presets = ArrayList<PifDevicePreset>(devices.length())
        val seen = HashSet<String>()
        for (i in 0 until devices.length()) {
            val obj = devices.optJSONObject(i) ?: return emptyList()
            fun field(key: String, defaultVal: String = ""): String =
                (obj.opt(key) as? String)?.trim() ?: defaultVal
            val product = field("PRODUCT")
            val model = field("MODEL")
            val sdk = field("DEVICE_INITIAL_SDK_INT")
            val device = product.removeSuffix("_beta")
            val fingerprint = field("FINGERPRINT")
            if (!isSafeProduct(product) || !seen.add(product) || field("MANUFACTURER") != "Google" ||
                field("BRAND") != "google" || !modelPattern.matches(model) ||
                field("DEVICE") != device || sdk.toIntOrNull()?.let { it in 1..100 } != true ||
                !fingerprint.matches(Regex("google/$product/$device:CANARY/[A-Z0-9._-]+/[0-9]+:user/release-keys")) ||
                !patchPattern.matches(field("SECURITY_PATCH")) ||
                runCatching { LocalDate.parse(field("SECURITY_PATCH")) }.isFailure) return emptyList()

            presets.add(PifDevicePreset(
                name = "$model ($product)",
                model = model,
                device = device,
                product = product,
                fingerprint = fingerprint,
                securityPatch = field("SECURITY_PATCH"),
                deviceInitialSdkInt = sdk
            ))
        }
        return presets
    }

    internal fun fromKowManifest(manifest: String, download: (String) -> String): String {
        val entries = JSONArray(manifest)
        if (entries.length() == 0) throw java.io.IOException("Empty Kow device list")
        val devices = JSONArray()
        val seen = HashSet<String>()
        for (i in 0 until entries.length()) {
            val entry = entries.getJSONObject(i)
            val product = entry.optString("product")
            val model = entry.optString("model")
            if (!isSafeProduct(product) || !modelPattern.matches(model) || !seen.add(product)) {
                throw java.io.IOException("Invalid Kow device list entry")
            }
            val props = HashMap<String, String>()
            for (line in download("${KOW_PROP_BASE}${product}.prop").lineSequence()) {
                if (line.isBlank()) continue
                val split = line.indexOf('=')
                if (split <= 0) throw java.io.IOException("Invalid Kow device profile")
                val key = line.substring(0, split)
                if (key in props) throw java.io.IOException("Duplicate Kow device property")
                props[key] = line.substring(split + 1).trim()
            }
            val device = product.removeSuffix("_beta")
            devices.put(JSONObject().apply {
                put("MANUFACTURER", props["MANUFACTURER"])
                put("BRAND", "google")
                put("MODEL", props["MODEL"])
                put("PRODUCT", product)
                put("DEVICE", device)
                put("FINGERPRINT", props["FINGERPRINT"])
                put("SECURITY_PATCH", props["SECURITY_PATCH"])
                put("DEVICE_INITIAL_SDK_INT", props["DEVICE_INITIAL_SDK_INT"])
            })
            if (props["MODEL"] != model) throw java.io.IOException("Mismatched Kow device model")
        }
        return JSONObject().put("devices", devices).toString().also {
            if (parsePresetsJson(it).size != entries.length()) throw java.io.IOException("Invalid Kow device catalog")
        }
    }

    internal const val KOW_LIST_URL = "https://raw.githubusercontent.com/KOWX712/PlayIntegrityFix/bot/device_list.json"
    internal const val KOW_PROP_BASE = "https://raw.githubusercontent.com/KOWX712/PlayIntegrityFix/bot/device_prop/"

    fun loadPifPresets(context: Context): List<PifDevicePreset> =
        loadPifPresets(File(context.filesDir, "Toolbox-data"))

    internal fun loadPifPresets(dataDir: File): List<PifDevicePreset> {
        val file = File(dataDir, PIF_DEVICES_FILENAME)
        if (!file.isFile || file.length() == 0L) return emptyList()
        return runCatching { parsePresetsJson(file.readText(Charsets.UTF_8)) }.getOrDefault(emptyList())
    }
}
