package com.kousei.kaorios.util

import android.app.ActivityManager
import android.app.usage.StorageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import kotlin.math.abs
import android.view.WindowManager
import com.kousei.framework.KaoriosFramework
import java.io.File
import java.util.Locale
import kotlin.math.sqrt

data class RamInfo(val totalBytes: Long, val availableBytes: Long)

data class StorageInfo(val totalBytes: Long, val availableBytes: Long)

data class BatteryInfo(val level: Int, val charging: Boolean, val temperatureTenthC: Int, val voltageMv: Int)

data class CpuInfo(val cores: Int, val maxFreqMhz: Int)

data class DisplayInfo(
    val widthPx: Int,
    val heightPx: Int,
    val refreshHz: Float,
    val densityDpi: Int,
    val diagonalInch: Float,
    val ratio: String,
    val hdrCapabilities: String
)

/**
 * Thu thập thông số phần cứng: ưu tiên [KaoriosFramework] khi ROM tích hợp đúng;
 * nếu lỗi / thiếu API / giá trị không hợp lệ thì dùng **một chuỗi fallback Android** trong app
 * ([ActivityManager.MemoryInfo], [StorageStatsManager], [StatFs]) để đồng nhất và chính xác hơn.
 */
object HardwareInfo {

    /** Ngưỡng RAM tối thiểu hợp lệ (tránh nhận 0 hoặc số rác từ stub). */
    private const val MIN_PLAUSIBLE_RAM_BYTES = 32L * 1024L * 1024L

    /** Nếu tổng từ framework lệch quá xa so với đo trực tiếp trong app → bỏ framework. */
    private const val STORAGE_TOTAL_MISMATCH_FRAC = 0.08

    private fun ramFromMemoryInfo(context: Context): RamInfo {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return RamInfo(totalBytes = info.totalMem, availableBytes = info.availMem)
    }

    private fun isValidRam(total: Long, avail: Long): Boolean {
        if (total < MIN_PLAUSIBLE_RAM_BYTES) return false
        if (avail < 0L || avail > total) return false
        return true
    }

    private fun isValidStorage(total: Long, free: Long): Boolean {
        if (total <= 0L) return false
        if (free < 0L || free > total) return false
        return true
    }

    /**
     * RAM — ưu tiên framework; fallback một snapshot [ActivityManager.getMemoryInfo] (total + avail
     * đồng thời, tránh hai lần đọc lệch thời điểm).
     */
    fun getRam(context: Context): RamInfo {
        val direct = try {
            ramFromMemoryInfo(context)
        } catch (_: Throwable) {
            RamInfo(0L, 0L)
        }
        try {
            val total = KaoriosFramework.getTotalRamBytes(context)
            val free = KaoriosFramework.getAvailableRamBytes(context)
            if (!isValidRam(total, free)) return direct
            if (direct.totalBytes <= 0L) return RamInfo(totalBytes = total, availableBytes = free)
            // Framework trong ROM thường gọi cùng ActivityManager; nếu lệch mạnh so với snapshot app → tin app.
            val tOk = abs(total - direct.totalBytes) <= maxOf(direct.totalBytes / 25L, 16L * 1024L * 1024L)
            val aOk = abs(free - direct.availableBytes) <= maxOf(direct.totalBytes / 10L, 32L * 1024L * 1024L)
            if (!tOk || !aOk) return direct
            return RamInfo(totalBytes = total, availableBytes = free)
        } catch (_: Throwable) {
            return if (direct.totalBytes > 0L) direct else RamInfo(0L, 0L)
        }
    }

    /**
     * Chuỗi fallback lưu trữ trong app: [StorageStatsManager] (UUID mặc định) → [StatFs] `/data`.
     */
    private fun storageFromAndroidApis(context: Context): StorageInfo {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val ssm = context.getSystemService(Context.STORAGE_STATS_SERVICE) as? StorageStatsManager
                if (ssm != null) {
                    val uuid = StorageManager.UUID_DEFAULT
                    val total = ssm.getTotalBytes(uuid)
                    val free = ssm.getFreeBytes(uuid)
                    if (isValidStorage(total, free)) {
                        return StorageInfo(totalBytes = total, availableBytes = free)
                    }
                }
            } catch (_: Throwable) { /* StatFs */ }
        }
        return try {
            val stat = StatFs(Environment.getDataDirectory().path)
            val total = stat.blockCountLong * stat.blockSizeLong
            val free = stat.availableBlocksLong * stat.blockSizeLong
            if (total > 0L && free >= 0L && free <= total) {
                StorageInfo(totalBytes = total, availableBytes = free)
            } else {
                StorageInfo(0L, 0L)
            }
        } catch (_: Throwable) {
            StorageInfo(0L, 0L)
        }
    }

    /**
     * Storage — ưu tiên framework khi cặp total/free hợp lệ và không lệch bất thường so với đo trong app.
     */
    fun getStorage(context: Context): StorageInfo {
        val direct = storageFromAndroidApis(context)
        try {
            val total = KaoriosFramework.getTotalStorageBytes(context)
            val free = KaoriosFramework.getFreeStorageBytes(context)
            if (!isValidStorage(total, free)) return direct
            if (direct.totalBytes <= 0L) return StorageInfo(totalBytes = total, availableBytes = free)
            val mismatch = abs(total - direct.totalBytes).toDouble() / direct.totalBytes.toDouble()
            if (mismatch > STORAGE_TOTAL_MISMATCH_FRAC) return direct
            return StorageInfo(totalBytes = total, availableBytes = free)
        } catch (_: Throwable) {
            return direct
        }
    }

    fun getBattery(context: Context): BatteryInfo {
        return try {
            val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            val level = try { bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) } catch (_: Throwable) { -1 }
            val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            val sticky: Intent? = context.registerReceiver(null as BroadcastReceiver?, filter)
            val status = sticky?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            val temp = sticky?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
            val volt = sticky?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
            BatteryInfo(
                level = if (level < 0) 0 else level,
                charging = charging,
                temperatureTenthC = temp,
                voltageMv = volt
            )
        } catch (_: Throwable) {
            BatteryInfo(0, false, 0, 0)
        }
    }

    fun getSocModel(): String {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && Build.SOC_MODEL.isNotBlank()) {
                Build.SOC_MODEL
            } else if (Build.HARDWARE.isNotBlank()) {
                Build.HARDWARE
            } else {
                "—"
            }
        } catch (_: Throwable) {
            "—"
        }
    }

    fun getSocManufacturer(): String {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && Build.SOC_MANUFACTURER.isNotBlank()) {
                Build.SOC_MANUFACTURER
            } else "—"
        } catch (_: Throwable) {
            "—"
        }
    }

    fun getCpu(): CpuInfo {
        val cores = try { Runtime.getRuntime().availableProcessors() } catch (_: Throwable) { 0 }
        val maxKhz = try {
            var best = 0
            val total = if (cores > 0) cores else 8
            for (i in 0 until total) {
                val f = File("/sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_max_freq")
                if (f.exists() && f.canRead()) {
                    val v = f.readText().trim().toIntOrNull() ?: continue
                    if (v > best) best = v
                }
            }
            best
        } catch (_: Throwable) { 0 }
        val maxMhz = if (maxKhz > 0) maxKhz / 1000 else 0
        return CpuInfo(cores = cores, maxFreqMhz = maxMhz)
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "—"
        val gb = 1024.0 * 1024.0 * 1024.0
        val mb = 1024.0 * 1024.0
        return when {
            bytes >= gb -> String.format(Locale.US, "%.1f GB", bytes / gb)
            bytes >= mb -> String.format(Locale.US, "%.0f MB", bytes / mb)
            else -> "${bytes / 1024L} KB"
        }
    }

    fun formatFrequencyMhz(mhz: Int): String {
        if (mhz <= 0) return "—"
        return if (mhz >= 1000) String.format(Locale.US, "%.2f GHz", mhz / 1000.0)
        else "$mhz MHz"
    }

    fun getDisplay(context: Context): DisplayInfo {
        return try {
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val bounds = wm.currentWindowMetrics.bounds
            val w = bounds.width()
            val h = bounds.height()
            val dm = context.resources.displayMetrics
            val display = @Suppress("DEPRECATION") wm.defaultDisplay
            val refresh = display?.refreshRate ?: 60f
            val xInch = if (dm.xdpi > 0) w / dm.xdpi else 0f
            val yInch = if (dm.ydpi > 0) h / dm.ydpi else 0f
            val diagonal = sqrt((xInch * xInch + yInch * yInch).toDouble()).toFloat()
            val ratio = computeRatio(w, h)
            val hdr = try {
                val types = display?.hdrCapabilities?.supportedHdrTypes
                if (types == null || types.isEmpty()) "SDR"
                else types.joinToString(", ") { hdrTypeName(it) }
            } catch (_: Throwable) { "—" }
            DisplayInfo(
                widthPx = w,
                heightPx = h,
                refreshHz = refresh,
                densityDpi = dm.densityDpi,
                diagonalInch = diagonal,
                ratio = ratio,
                hdrCapabilities = hdr
            )
        } catch (_: Throwable) {
            DisplayInfo(0, 0, 0f, 0, 0f, "—", "—")
        }
    }

    private fun computeRatio(w: Int, h: Int): String {
        if (w <= 0 || h <= 0) return "—"
        val longer = maxOf(w, h)
        val shorter = minOf(w, h)
        // Làm tròn về tỉ số "cao / rộng ngắn hơn" kiểu 20:9, 19.5:9...
        val v = longer.toFloat() / shorter.toFloat() * 9f
        return String.format(Locale.US, "%.1f:9", v)
    }

    private fun hdrTypeName(type: Int): String = when (type) {
        1 -> "Dolby Vision"
        2 -> "HDR10"
        3 -> "HLG"
        4 -> "HDR10+"
        else -> "HDR$type"
    }

    fun getSensorCount(context: Context): Int {
        return try {
            val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
            sm.getSensorList(Sensor.TYPE_ALL).size
        } catch (_: Throwable) { 0 }
    }

    fun getOpenGlEsVersion(context: Context): String {
        return try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            am.deviceConfigurationInfo?.glEsVersion ?: "—"
        } catch (_: Throwable) { "—" }
    }

    fun getSupportedAbis(): String = try { Build.SUPPORTED_ABIS.joinToString(", ") } catch (_: Throwable) { "—" }

    fun getBoard(): String = try { Build.BOARD } catch (_: Throwable) { "—" }
    fun getHardwareName(): String = try { Build.HARDWARE } catch (_: Throwable) { "—" }
}
