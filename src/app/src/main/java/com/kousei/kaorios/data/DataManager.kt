package com.kousei.kaorios.data

import android.content.Context
import com.kousei.kaorios.system.SettingsManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import java.net.URLEncoder
import java.security.MessageDigest

sealed interface DataInitResult {
    data class Success(val dataChanged: Boolean, val keyboxChanged: Boolean = false, val warnings: List<String> = emptyList()) : DataInitResult
    data class Failure(val reason: String) : DataInitResult
}

object DataManager {

    private class ProgressCallbackException(cause: Exception) : RuntimeException(cause)

    val fileList = listOf(
        "Keybox.xml",
        "Pif-props.json",
        "app-props.json",
        "device-model.json",
        "pif-devices.json"
    )

    val DATA_GENERATION_FILES = listOf(
        "Pif-props.json",
        "app-props.json",
        "device-model.json",
        "pif-devices.json"
    )

    val LEGACY_REMOVED_FILES = setOf(
        "Blacklist.txt",
        "date-update.txt",
        "edit_file.json",
        "quotes.txt"
    )

    private const val URL_RAW_BASE =
        "https://raw.githubusercontent.com/hzzmonetvn/Kaorios-Toolbox/main/Toolbox-data/"
    private const val URL_KEYBOX_DOWNLOAD = "https://keybox.hzzmonet.io.vn/api/download"
    private const val KEYBOX_UPDATE_MARKER_FILE = ".keybox-api-update"

    internal val syncMutex = Mutex()
    internal const val PENDING_PIF_APPLY = ".pending-pif-apply"
    internal const val PENDING_PATCH_APPLY = ".pending-patch-apply"
    internal const val PENDING_KEYBOX_APPLY = ".pending-keybox-apply"

    fun cleanLegacyFiles(dataDir: File) {
        for (legacy in LEGACY_REMOVED_FILES) {
            val stale = File(dataDir, legacy)
            if (stale.exists()) {
                stale.deleteRecursively()
            }
        }
    }

    fun fileSha256(file: File): String {
        if (!file.exists() || !file.isFile) return ""
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { stream ->
            val buffer = ByteArray(8192)
            var read: Int
            while (stream.read(buffer).also { read = it } != -1) {
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun isValidJsonFile(file: File): Boolean {
        if (!file.isFile || file.length() <= 0L) return false
        val content = runCatching { file.readText(Charsets.UTF_8).trim() }.getOrNull() ?: return false
        if (content.isEmpty()) return false
        return runCatching {
            val tokener = JSONTokener(content)
            val value = tokener.nextValue()
            value is JSONObject || value is JSONArray
        }.getOrDefault(false)
    }

    internal fun isUsableKeybox(file: File): Boolean =
        file.isFile && runCatching { KeyboxXmlValidator.validate(file) }.isSuccess

    private fun isCompleteValidGeneration(dataDir: File): Boolean {
        val files = if (File(dataDir, "pif-devices.json").exists()) DATA_GENERATION_FILES
            else DATA_GENERATION_FILES - "pif-devices.json"
        for (fileName in files) {
            val f = File(dataDir, fileName)
            if (!f.isFile || f.length() <= 0L) return false
            if (!isValidJsonFile(f)) return false
            runCatching { validateGenerationFileSchema(f, fileName) }.getOrElse { return false }
        }
        return true
    }

    /**
     * GitHub RAW là nguồn mặc định; riêng Keybox dùng API mặc định và custom vẫn
     * có thể thay URL theo từng file.
     */
    fun resolveEffectiveToolboxDataSource(preferenceValue: String): String {
        return if (SettingsManager.isCustomToolboxDataSource(preferenceValue)) {
            preferenceValue
        } else {
            SettingsManager.VALUE_TOOLBOX_DATA_RAW
        }
    }

    /** [source]: raw hoặc custom. */
    fun resolveToolboxDataUrl(
        fileName: String,
        source: String,
        customUrls: Map<String, String> = emptyMap()
    ): String {
        if (fileName == "Keybox.xml") {
            return when (source) {
                SettingsManager.VALUE_TOOLBOX_DATA_CUSTOM ->
                    customUrls[fileName]?.takeIf { it.isNotBlank() } ?: URL_KEYBOX_DOWNLOAD
                else -> SettingsManager.legacyCustomToolboxDataUrl(source)?.let { it + fileName }
                    ?: URL_KEYBOX_DOWNLOAD
            }
        }
        return when (source) {
            SettingsManager.VALUE_TOOLBOX_DATA_CUSTOM ->
                customUrls[fileName]?.takeIf { it.isNotBlank() }
                    ?: (URL_RAW_BASE + fileName)
            else -> SettingsManager.legacyCustomToolboxDataUrl(source)?.let { it + fileName }
                ?: (URL_RAW_BASE + fileName)
        }
    }

    fun resolveToolboxDataUrlWithCacheBust(
        fileName: String,
        source: String,
        cacheBustToken: String,
        customUrls: Map<String, String> = emptyMap()
    ): String {
        return appendCacheBust(resolveToolboxDataUrl(fileName, source, customUrls), cacheBustToken)
    }

    private fun appendCacheBust(url: String, token: String): String {
        val trimmedToken = token.trim()
        if (trimmedToken.isEmpty()) return url
        val encodedToken = URLEncoder.encode(trimmedToken, Charsets.UTF_8.name())
        val separator = if (url.contains("?")) "&" else "?"
        return "$url${separator}v=$encodedToken"
    }

    internal suspend fun initializeData(
        context: Context,
        onProgress: ((String) -> Unit)? = null,
        onComplete: () -> Unit = {},
        transport: ToolboxDataTransport = RealToolboxDataTransport,
        progressDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate
    ): DataInitResult = syncMutex.withLock {
        initializeDataLocked(context, onProgress, onComplete, transport, progressDispatcher)
    }

    private suspend fun initializeDataLocked(
        context: Context,
        onProgress: ((String) -> Unit)?,
        onComplete: () -> Unit = {},
        transport: ToolboxDataTransport = RealToolboxDataTransport,
        progressDispatcher: CoroutineDispatcher
    ): DataInitResult = withContext(Dispatchers.IO) {
            val settingsManager = SettingsManager(context)
            val resolvedSource = resolveEffectiveToolboxDataSource(settingsManager.toolboxDataSource)
            fun urlFor(file: String) = resolveToolboxDataUrl(
                file,
                resolvedSource,
                settingsManager.customToolboxDataUrls
            )

            val dataDir = File(context.filesDir, "Toolbox-data")
            if (!dataDir.exists()) dataDir.mkdirs()

            cleanLegacyFiles(dataDir)

            // Restore from LKG backup if dataDir is missing or invalid before attempting sync.
            if (!isCompleteValidGeneration(dataDir) &&
                isCompleteValidGeneration(File(dataDir.parentFile, dataDir.name + ".prev"))) {
                notifyProgress(onProgress, progressDispatcher, "Restoring data from last known good backup...")
            }
            restoreLkgIfNeeded(dataDir)

            var generationChanged = false
            var keyboxDownloaded = false
            val warnings = mutableListOf<String>()

            try {
                notifyProgress(onProgress, progressDispatcher, "Checking for updates...")
                val changed = syncGenerationFiles(
                    dataDir = dataDir,
                    urlFor = ::urlFor,
                    transport = transport,
                    onProgress = onProgress,
                    progressDispatcher = progressDispatcher
                )
                if (changed) {
                    generationChanged = true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e is ProgressCallbackException) throw e
                if (!isCompleteValidGeneration(dataDir)) {
                    return@withContext DataInitResult.Failure(
                        "Failed to fetch data and no valid local copy exists: ${e.message}"
                    )
                }
                warnings += "Using cached data: ${e.message}"
            }

            val profile = runCatching {
                android.provider.Settings.Global.getString(
                    context.contentResolver,
                    "kaorios_keybox_active_profile"
                )
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: "hw"

            when (val keybox = refreshKeybox(dataDir, urlFor("Keybox.xml"), transport, onProgress, progressDispatcher, profile = profile)) {
                is ToolboxSyncResult.Success -> {
                    keyboxDownloaded = keybox.keyboxChanged
                    warnings += keybox.warnings
                }
                is ToolboxSyncResult.Failure -> return@withContext DataInitResult.Failure(keybox.reason.orEmpty())
            }

            withContext(progressDispatcher) { onComplete() }
            DataInitResult.Success(dataChanged = generationChanged, keyboxChanged = keyboxDownloaded, warnings = warnings)
        }

    /**
     * Perform explicit manual sync for Quick Settings tile or user-triggered refresh.
     * Reports actual network/validation failures instead of silently preserving LKG.
     * @return Success(dataChanged, keyboxChanged, warnings) if sync completed, Failure if network/validation failed
     */
    internal suspend fun manualSync(
        context: Context,
        transport: ToolboxDataTransport = RealToolboxDataTransport,
        onProgress: ((String) -> Unit)? = null
    ): ToolboxSyncResult {
        val settingsManager = SettingsManager(context)
        val profile = runCatching {
            android.provider.Settings.Global.getString(
                context.contentResolver,
                "kaorios_keybox_active_profile"
            )
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: "hw"
        return manualSync(
            toolboxDataSource = settingsManager.toolboxDataSource,
            customToolboxDataUrls = settingsManager.customToolboxDataUrls,
            transport = transport,
            dataDir = File(context.filesDir, "Toolbox-data"),
            profile = profile,
            onProgress = onProgress
        )
    }

    internal suspend fun manualSync(
        settingsManager: SettingsManager,
        transport: ToolboxDataTransport = RealToolboxDataTransport,
        dataDir: File
    ): ToolboxSyncResult = manualSync(
        toolboxDataSource = settingsManager.toolboxDataSource,
        customToolboxDataUrls = settingsManager.customToolboxDataUrls,
        transport = transport,
        dataDir = dataDir
    )

    internal suspend fun manualSync(
        toolboxDataSource: String = SettingsManager.VALUE_TOOLBOX_DATA_RAW,
        customToolboxDataUrls: Map<String, String> = emptyMap(),
        transport: ToolboxDataTransport = RealToolboxDataTransport,
        dataDir: File,
        profile: String = "hw",
        onProgress: ((String) -> Unit)? = null
    ): ToolboxSyncResult = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            val resolvedSource = resolveEffectiveToolboxDataSource(toolboxDataSource)
            fun urlFor(file: String) = resolveToolboxDataUrl(
                file,
                resolvedSource,
                customToolboxDataUrls
            )

            if (!dataDir.exists()) dataDir.mkdirs()
            cleanLegacyFiles(dataDir)

            try {
                val dataChanged = try {
                    syncGenerationFiles(
                        dataDir = dataDir,
                        urlFor = ::urlFor,
                        transport = transport,
                        onProgress = onProgress
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    return@withContext ToolboxSyncResult.Failure("Failed to download or verify generation: ${e.message}")
                }

                when (val keybox = refreshKeybox(dataDir, urlFor("Keybox.xml"), transport, onProgress = onProgress, profile = profile)) {
                    is ToolboxSyncResult.Success -> ToolboxSyncResult.Success(dataChanged, keybox.keyboxChanged, keybox.warnings)
                    is ToolboxSyncResult.Failure -> keybox
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ToolboxSyncResult.Failure("Unexpected error: ${e.message}")
            }
        }
    }

    private suspend fun refreshKeybox(
        dataDir: File,
        url: String,
        transport: ToolboxDataTransport,
        onProgress: ((String) -> Unit)? = null,
        progressDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
        profile: String = "hw"
    ): ToolboxSyncResult {
        if (url != URL_KEYBOX_DOWNLOAD) {
            return refreshKeyboxProfile(dataDir, url, transport, onProgress, progressDispatcher, profile)
        }
        val catalog = try { transport.fetchKeyboxStatus() } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) { null }
        if (catalog == null || catalog.keyboxes.isEmpty()) {
            return refreshKeyboxProfile(dataDir, url, transport, onProgress, progressDispatcher, profile, legacy = true)
        }
        var changed = false
        val warnings = mutableListOf<String>()
        for (slot in listOf("hw", "rkp")) {
            when (val result = refreshKeyboxProfile(dataDir, url, transport, onProgress, progressDispatcher, slot, catalog = catalog)) {
                is ToolboxSyncResult.Failure -> return result
                is ToolboxSyncResult.Success -> {
                    changed = changed || result.keyboxChanged
                    warnings += result.warnings
                }
            }
        }
        val selected = File(dataDir, if (profile.equals("rkp", true)) "Keybox-rkp.xml" else "Keybox-hw.xml")
        if (isUsableKeybox(selected)) selected.copyTo(File(dataDir, "Keybox.xml"), overwrite = true)
        return ToolboxSyncResult.Success(dataChanged = false, keyboxChanged = changed, warnings = warnings)
    }

    private suspend fun refreshKeyboxProfile(
        dataDir: File,
        url: String,
        transport: ToolboxDataTransport,
        onProgress: ((String) -> Unit)? = null,
        progressDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
        profile: String = "hw",
        legacy: Boolean = false,
        catalog: KeyboxStatus? = null
    ): ToolboxSyncResult {
        val independentApi = url == URL_KEYBOX_DOWNLOAD
        val slot = if (profile.equals("rkp", true)) "rkp" else "hw"
        val file = File(dataDir, if (independentApi && !legacy) "Keybox-$slot.xml" else "Keybox.xml")
        val markerFile = File(dataDir, if (independentApi && !legacy) "$KEYBOX_UPDATE_MARKER_FILE.$slot" else KEYBOX_UPDATE_MARKER_FILE)
        var needDownload = !isUsableKeybox(file) || !independentApi
        var remoteMarker: String? = null
        var downloadUrl = url
        val warnings = mutableListOf<String>()
        if (independentApi) {
            try {
                notifyProgress(onProgress, progressDispatcher, "Checking Keybox updates...")
                val status = catalog ?: transport.fetchKeyboxStatus()
                remoteMarker = status.lastUpdated?.trim()?.takeIf { it.isNotEmpty() }
                    ?: status.status.trim().takeIf { it.isNotEmpty() }

                val isRkpTarget = profile.equals("rkp", ignoreCase = true)
                val targetKeybox = status.keyboxes.filter { it.isRkp == isRkpTarget && it.downloadUrl.isNotBlank() }.randomOrNull()
                if (targetKeybox == null && status.keyboxes.isNotEmpty()) {
                    return ToolboxSyncResult.Success(dataChanged = false, keyboxChanged = false,
                        warnings = listOf(KeyboxFailure.Code.STATUS_UNAVAILABLE.name))
                }
                if (targetKeybox != null) {
                    downloadUrl = targetKeybox.downloadUrl
                    remoteMarker = "${remoteMarker ?: ""}_${targetKeybox.id}"
                }

                val localMarker = runCatching { markerFile.readText().trim() }.getOrNull()
                if (remoteMarker != null && remoteMarker != localMarker) needDownload = true
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (error is ProgressCallbackException) throw error
                if (!isUsableKeybox(file)) return ToolboxSyncResult.Failure("KEYBOX_NO_FALLBACK:STATUS_UNAVAILABLE")
                warnings += KeyboxFailure.Code.STATUS_UNAVAILABLE.name
            }
        }
        var changed = false
        if (needDownload) {
            notifyProgress(onProgress, progressDispatcher, "Downloading Keybox.xml...")
            try {
                val token = remoteMarker ?: System.currentTimeMillis().toString()
                transport.downloadFile(appendCacheBust(downloadUrl, token), file, markerFile,
                    if (independentApi) remoteMarker else "")
                KeyboxXmlValidator.validate(file)
                File(dataDir, PENDING_KEYBOX_APPLY).writeText("1")
                changed = true
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                val code = KeyboxFailure.safeCode(error).name
                if (!isUsableKeybox(file)) return ToolboxSyncResult.Failure("KEYBOX_NO_FALLBACK:$code")
                warnings += code
            }
        }
        return ToolboxSyncResult.Success(dataChanged = false, keyboxChanged = changed, warnings = warnings)
    }

    internal suspend fun notifyProgress(
        onProgress: ((String) -> Unit)?,
        progressDispatcher: CoroutineDispatcher,
        message: String
    ) {
        if (onProgress != null) {
            try {
                withContext(progressDispatcher) { onProgress(message) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                throw ProgressCallbackException(e)
            }
        }
    }

    private suspend fun syncGenerationFiles(
        dataDir: File,
        urlFor: (String) -> String,
        transport: ToolboxDataTransport,
        onProgress: ((String) -> Unit)? = null,
        progressDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate
    ): Boolean {
        val parent = dataDir.absoluteFile.parentFile ?: return false
        val staging = File(parent, dataDir.name + ".next")
        val backup = File(parent, dataDir.name + ".prev")

        if (backup.exists() && !isCompleteValidGeneration(dataDir)) {
            if (isCompleteValidGeneration(backup)) {
                notifyProgress(onProgress, progressDispatcher, "Restoring data from last known good backup...")
                if (!restoreLkgIfNeeded(dataDir)) {
                    throw java.io.IOException("Unable to recover previous Toolbox-data generation")
                }
            } else if (!backup.deleteRecursively()) {
                throw java.io.IOException("Unable to remove invalid Toolbox-data backup")
            }
        }

        staging.deleteRecursively()
        if (!staging.mkdirs() && !staging.isDirectory) {
            throw java.io.IOException("Unable to create staging directory")
        }

        val cacheBust = System.currentTimeMillis().toString()
        val generationFiles = DATA_GENERATION_FILES

        return try {
            for (fileName in generationFiles) {
                notifyProgress(onProgress, progressDispatcher, "Downloading $fileName...")
                val target = File(staging, fileName)
                transport.downloadFile(
                    appendCacheBust(urlFor(fileName), cacheBust),
                    target,
                    null,
                    null
                )
                if (!target.isFile || target.length() <= 0L) {
                    throw java.io.IOException("Downloaded data file is empty: $fileName")
                }
                if (fileName.endsWith(".json") && !isValidJsonFile(target)) {
                    throw java.io.IOException("Downloaded data file is not valid JSON: $fileName")
                }
                validateGenerationFileSchema(target, fileName)
                notifyProgress(onProgress, progressDispatcher, "Verified $fileName (${target.length()} bytes)")
            }

            var dataChanged = false
            for (fileName in generationFiles) {
                val currentFile = File(dataDir, fileName)
                val stagedFile = File(staging, fileName)
                if (!currentFile.exists() || fileSha256(currentFile) != fileSha256(stagedFile)) {
                    dataChanged = true
                    break
                }
            }

            if (!dataChanged) {
                staging.deleteRecursively()
                return false
            }

            if (dataDir.isDirectory) {
                dataDir.listFiles()?.forEach { source ->
                    if (source.name in LEGACY_REMOVED_FILES) return@forEach
                    if (source.name in generationFiles) return@forEach
                    val copy = File(staging, source.name)
                    if (source.isDirectory) {
                        source.copyRecursively(copy, overwrite = true)
                    } else if (source.isFile) {
                        source.copyTo(copy, overwrite = true)
                    }
                }
            }

            notifyProgress(onProgress, progressDispatcher, "Publishing Toolbox-data generation...")
            File(staging, PENDING_PIF_APPLY).writeText("1")
            File(staging, PENDING_PATCH_APPLY).writeText("1")
            publishStagedDirectory(dataDir, staging, backup)
            true
        } catch (e: CancellationException) {
            recoverStagingDirs(staging, dataDir, backup)
            throw e
        } catch (e: Exception) {
            recoverStagingDirs(staging, dataDir, backup)
            throw e
        }
    }

    internal fun restoreLkgIfNeeded(dataDir: File): Boolean {
        val parent = dataDir.absoluteFile.parentFile ?: return false
        val backup = File(parent, dataDir.name + ".prev")
        if (!backup.isDirectory || !backup.exists()) return false

        if (!isCompleteValidGeneration(dataDir)) {
            if (isCompleteValidGeneration(backup)) {
                if (dataDir.exists()) {
                    dataDir.deleteRecursively()
                }
                val restored = try {
                    java.nio.file.Files.move(
                        backup.toPath(),
                        dataDir.toPath(),
                        java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING
                    )
                    true
                } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                    backup.renameTo(dataDir)
                } catch (_: java.io.IOException) {
                    backup.renameTo(dataDir)
                }
                if (restored && isCompleteValidGeneration(dataDir)) {
                    return true
                }
            }
        }
        return false
    }

    private fun recoverStagingDirs(staging: File, dataDir: File, backup: File) {
        staging.deleteRecursively()
        if (!dataDir.exists() && backup.exists()) {
            backup.renameTo(dataDir)
        }
    }

    private fun validateGenerationFileSchema(file: File, fileName: String) {
        val text = file.readText()
        when (fileName) {
            "Pif-props.json" -> {
                val obj = runCatching { JSONObject(text) }.getOrElse {
                    throw java.io.IOException("$fileName: not a JSON object")
                }
                val required = listOf("MANUFACTURER", "MODEL", "FINGERPRINT")
                for (key in required) {
                    val raw = if (obj.has(key)) obj.get(key) else null
                    if (raw == null || raw == JSONObject.NULL || raw is JSONObject || raw is org.json.JSONArray)
                        throw java.io.IOException("$fileName: missing required scalar field: $key")
                    if (raw.toString().isBlank())
                        throw java.io.IOException("$fileName: required field must not be blank: $key")
                }
                for (key in obj.keys()) {
                    val raw = obj.get(key)
                    if (raw == null || raw == JSONObject.NULL || raw is JSONObject || raw is org.json.JSONArray)
                        throw java.io.IOException("$fileName: field values must be scalar strings: $key")
                }
            }
            "app-props.json" -> {
                val obj = runCatching { JSONObject(text) }.getOrElse {
                    throw java.io.IOException("$fileName: not a JSON object")
                }
                val keys = obj.keys()
                if (!keys.hasNext()) throw java.io.IOException("$fileName: empty object, expected package entries")
                for (key in obj.keys()) {
                    runCatching { obj.getJSONObject(key) }.getOrElse {
                        throw java.io.IOException("$fileName: package entries must be JSON objects: $key")
                    }
                }
            }
            "device-model.json", "pif-devices.json" -> {
                val obj = runCatching { JSONObject(text) }.getOrElse {
                    throw java.io.IOException("$fileName: not a JSON object")
                }
                if (!obj.has("devices")) throw java.io.IOException("$fileName: missing required field: devices")
                val devices = runCatching { obj.getJSONArray("devices") }.getOrElse {
                    throw java.io.IOException("$fileName: devices must be a JSON array")
                }
                if (devices.length() == 0) throw java.io.IOException("$fileName: devices[] must not be empty")
                for (i in 0 until devices.length()) {
                    runCatching { devices.getJSONObject(i) }.getOrElse {
                        throw java.io.IOException("$fileName: devices[$i] must be a JSON object")
                    }
                }
            }
        }
    }

    private fun publishStagedDirectory(dataDir: File, staging: File, backup: File) {
        if (!staging.isDirectory) throw java.io.IOException("Missing staged Toolbox-data generation")
        val hadDataDir = isCompleteValidGeneration(dataDir)
        if (dataDir.exists() && !hadDataDir && !dataDir.deleteRecursively()) {
            throw java.io.IOException("Unable to remove invalid Toolbox-data generation")
        }
        if (hadDataDir) {
            if (backup.exists()) {
                if (!isCompleteValidGeneration(dataDir) || !backup.deleteRecursively()) {
                    throw java.io.IOException("Unable to safely replace previous Toolbox-data backup")
                }
            }
            try {
                java.nio.file.Files.move(
                    dataDir.toPath(),
                    backup.toPath(),
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING
                )
            } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                if (!dataDir.renameTo(backup)) {
                    throw java.io.IOException("Unable to preserve previous Toolbox-data generation")
                }
            } catch (e: java.io.IOException) {
                throw java.io.IOException("Unable to preserve previous Toolbox-data generation: ${e.message}")
            }
        }
        try {
            java.nio.file.Files.move(
                staging.toPath(),
                dataDir.toPath(),
                java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                java.nio.file.StandardCopyOption.REPLACE_EXISTING
            )
        } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
            if (!staging.renameTo(dataDir)) {
                if (hadDataDir && backup.exists() && !backup.renameTo(dataDir)) {
                    throw java.io.IOException("Unable to publish Toolbox-data generation and rollback failed; LKG preserved in ${backup.name}")
                }
                throw java.io.IOException("Unable to publish Toolbox-data generation")
            }
        } catch (e: java.io.IOException) {
            if (dataDir.exists()) dataDir.deleteRecursively()
            if (hadDataDir && backup.exists()) {
                val rolledBack = backup.renameTo(dataDir)
                if (!rolledBack) {
                    throw java.io.IOException("Unable to publish Toolbox-data generation and rollback failed; LKG preserved in ${backup.name}")
                }
            }
            throw java.io.IOException("Unable to publish Toolbox-data generation: ${e.message}")
        }
    }
}
