package com.kousei.kaorios.ui.screens

import android.content.Context
import com.kousei.kaorios.R
import com.kousei.kaorios.system.SystemManager
import com.kousei.kaorios.util.BatteryInfo
import com.kousei.kaorios.util.CpuInfo
import com.kousei.kaorios.util.HardwareInfo
import com.kousei.kaorios.util.RamInfo
import com.kousei.kaorios.util.StorageInfo
import com.kousei.kaorios.util.WeatherInfo
import com.kousei.kaorios.util.WeatherService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Cache phiên làm việc cho tab Home: chỉ đọc thời tiết / snapshot phần cứng / snapshot phần mềm **một lần**
 * sau khi vào app; giữ nguyên khi chuyển tab (HorizontalPager có thể dispose page).
 * Khi thoát app (process kết thúc), cache mất — lần sau mở app load lại.
 */
object HomeSessionCache {

    private val lock = Any()
    private val weatherMutex = Mutex()

    data class HardwareSnapshot(
        val ram: RamInfo,
        val storage: StorageInfo,
        val battery: BatteryInfo,
        val cpu: CpuInfo,
        val socManufacturer: String
    )

    @Volatile
    var hardware: HardwareSnapshot? = null
        private set

    @Volatile
    var weather: WeatherInfo? = null
        private set

    /** Đã gọi API thời tiết đúng một lần / phiên (kể cả khi kết quả null). */
    @Volatile
    private var weatherRequested: Boolean = false

    /**
     * Toàn bộ giá trị hiển thị trong [SoftwareInfoPresentation], snapshot một lần / phiên.
     */
    data class SoftwareInfoSnapshot(
        val brand: String,
        val manufacturer: String,
        val product: String,
        val codename: String,
        val deviceModel: String,
        val androidLine: String,
        val securityPatch: String,
        val kernel: String,
        val buildId: String,
        val buildDisplay: String,
        val buildType: String,
        val buildTags: String,
        val buildTime: String,
        val buildHost: String,
        val buildUser: String,
        val incremental: String,
        val versionCodename: String,
        val baseOs: String,
        val radio: String,
        val jvm: String,
        val locale: String,
        val timezone: String,
        val fingerprint: String
    )

    @Volatile
    private var software: SoftwareInfoSnapshot? = null

    fun getSoftwareSnapshot(systemManager: SystemManager, context: Context): SoftwareInfoSnapshot {
        software?.let { return it }
        synchronized(lock) {
            software?.let { return it }
            val captured = captureSoftware(systemManager, context)
            software = captured
            return captured
        }
    }

    private fun captureSoftware(systemManager: SystemManager, context: Context): SoftwareInfoSnapshot {
        val androidVer = systemManager.getDeviceInfo("android_ver")
        val sdkInt = systemManager.getDeviceInfo("sdk_int")
        val androidLine = context.getString(R.string.android_version, androidVer, sdkInt)
        val kernelRaw = systemManager.getDeviceInfo("kernel")
        val kernel = if (kernelRaw.isNullOrBlank()) "—" else kernelRaw
        val buildTime = try {
            java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
                .format(java.util.Date(android.os.Build.TIME))
        } catch (_: Throwable) {
            "—"
        }
        val radio = try {
            android.os.Build.getRadioVersion()?.takeIf { it.isNotBlank() } ?: "—"
        } catch (_: Throwable) {
            "—"
        }
        val jvm = try {
            System.getProperty("java.vm.version") ?: "—"
        } catch (_: Throwable) {
            "—"
        }
        return SoftwareInfoSnapshot(
            brand = systemManager.getDeviceInfo("brand"),
            manufacturer = systemManager.getDeviceInfo("manufacturer"),
            product = systemManager.getDeviceInfo("product"),
            codename = systemManager.getDeviceInfo("device"),
            deviceModel = systemManager.getDeviceInfo("model"),
            androidLine = androidLine,
            securityPatch = systemManager.getDeviceInfo("security_patch"),
            kernel = kernel,
            buildId = android.os.Build.ID,
            buildDisplay = android.os.Build.DISPLAY,
            buildType = android.os.Build.TYPE,
            buildTags = android.os.Build.TAGS,
            buildTime = buildTime,
            buildHost = android.os.Build.HOST,
            buildUser = android.os.Build.USER,
            incremental = android.os.Build.VERSION.INCREMENTAL,
            versionCodename = android.os.Build.VERSION.CODENAME,
            baseOs = android.os.Build.VERSION.BASE_OS,
            radio = radio,
            jvm = jvm,
            locale = java.util.Locale.getDefault().toString(),
            timezone = java.util.TimeZone.getDefault().id,
            fingerprint = systemManager.getDeviceInfo("fingerprint")
        )
    }

    suspend fun ensureHardwareAsync(context: Context) {
        if (hardware != null) return
        withContext(Dispatchers.IO) {
            synchronized(lock) {
                if (hardware != null) return@synchronized
                hardware = HardwareSnapshot(
                    ram = HardwareInfo.getRam(context),
                    storage = HardwareInfo.getStorage(context),
                    battery = HardwareInfo.getBattery(context),
                    cpu = HardwareInfo.getCpu(),
                    socManufacturer = HardwareInfo.getSocManufacturer()
                )
            }
        }
    }

    /**
     * @param force Khi đã có [weatherRequested] nhưng vừa có thêm quyền / tọa độ (Open-Meteo),
     *              gọi lại với `force = true` để không bị kẹt ở lần wttr không tọa độ.
     */
    suspend fun ensureWeatherAsync(
        lat: Double? = null,
        lon: Double? = null,
        areaName: String = "",
        force: Boolean = false
    ) {
        weatherMutex.withLock {
            if (weatherRequested && !force) return
            weatherRequested = true
            weather = withContext(Dispatchers.IO) {
                WeatherService.fetchCurrent(lat, lon, areaName)
            }
        }
    }
}
