package com.kousei.kaorios.system

import android.content.Context
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import java.io.File
import java.io.IOException

data class KsuModuleItem(
    val id: String,
    val name: String,
    val version: String,
    val author: String,
    val description: String,
    val enabled: Boolean,
    val update: Boolean,
    val remove: Boolean,
    val hasAction: Boolean,
    val hasWebUi: Boolean,
    val banner: String = "",
    val donate: String = "",
    val dirId: String = id,
    val rawPropsJson: String = ""
)

internal data class KsuExecResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String
)

internal data class WebRootStageResult(
    val dir: File?,
    val error: String? = null
)

data class KsuSuperuserApp(
    val uid: Int,
    val packageName: String,
    val label: String,
    val rootGranted: Boolean,
    val umountEnabled: Boolean
)

internal object KsuManagerControl {
    private const val PREFS_NAME = "kaorios_secret_prefs"
    private const val KEY_UNLOCKED = "secret_tools_unlocked"

    @Volatile
    private var cachedIpcActive: Boolean = false

    @Volatile
    private var cachedStatusSnapshot: AweYukiStatusSnapshot? = null

    fun isSecretUnlocked(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_UNLOCKED, false)

    fun setSecretUnlocked(context: Context, unlocked: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_UNLOCKED, unlocked)
            .apply()
    }

    fun isKernelManagerUnlocked(context: Context): Boolean =
        isSecretUnlocked(context) || cachedIpcActive

    fun isAweYukiIpcActiveCached(): Boolean = cachedIpcActive

    fun getCachedAweYukiStatus(): AweYukiStatusSnapshot? = cachedStatusSnapshot

    fun activeBackend(): KsuBackend {
        val backend = KsuBackendResolver.resolve()
        cachedIpcActive = backend.isIpcActive
        if (!backend.isIpcActive) {
            cachedStatusSnapshot = null
        }
        return backend
    }

    fun isAweYukiIpcActive(): Boolean {
        val backend = activeBackend()
        if (backend.isIpcActive) {
            cachedStatusSnapshot = backend.getStatusSnapshot(freshProbe = false)
        }
        return backend.isIpcActive
    }

    fun getAweYukiStatus(freshProbe: Boolean = false): AweYukiStatusSnapshot? {
        val backend = activeBackend()
        if (!backend.isIpcActive) return null
        return backend.getStatusSnapshot(freshProbe = freshProbe).also {
            cachedStatusSnapshot = it
        }
    }

    private fun startSuProcess(cmd: String, globalMnt: Boolean = true): Process {
        if (globalMnt) {
            try {
                return ProcessBuilder("su", "-mm", "-c", cmd).start()
            } catch (_: IOException) {
                // Fall back to plain su -c if -mm binary/flag fails to launch
            }
        }
        return ProcessBuilder("su", "-c", cmd).start()
    }

    fun execSuDetailed(cmd: String, globalMnt: Boolean = true): KsuExecResult {
        return try {
            val proc = startSuProcess(cmd, globalMnt)
            val outBuf = StringBuilder()
            val errBuf = StringBuilder()
            val outThread = Thread {
                proc.inputStream.bufferedReader(Charsets.UTF_8).use { outBuf.append(it.readText()) }
            }.apply { start() }
            val errThread = Thread {
                proc.errorStream.bufferedReader(Charsets.UTF_8).use { errBuf.append(it.readText()) }
            }.apply { start() }
            val code = proc.waitFor()
            outThread.join()
            errThread.join()
            KsuExecResult(code, outBuf.toString().trim(), errBuf.toString().trim())
        } catch (t: Throwable) {
            KsuExecResult(-1, "", t.message ?: "error")
        }
    }

    fun spawnSuStreaming(
        cmd: String,
        globalMnt: Boolean = true,
        onStdout: (String) -> Unit,
        onStderr: (String) -> Unit
    ): KsuExecResult {
        return try {
            val proc = startSuProcess(cmd, globalMnt)
            val outBuf = StringBuilder()
            val errBuf = StringBuilder()
            val outThread = Thread {
                proc.inputStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                    lines.forEach { line ->
                        if (outBuf.isNotEmpty()) outBuf.append('\n')
                        outBuf.append(line)
                        onStdout(line)
                    }
                }
            }.apply { start() }
            val errThread = Thread {
                proc.errorStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                    lines.forEach { line ->
                        if (errBuf.isNotEmpty()) errBuf.append('\n')
                        errBuf.append(line)
                        onStderr(line)
                    }
                }
            }.apply { start() }
            val code = proc.waitFor()
            outThread.join()
            errThread.join()
            KsuExecResult(code, outBuf.toString(), errBuf.toString())
        } catch (t: Throwable) {
            val msg = t.message ?: "error"
            onStderr(msg)
            KsuExecResult(-1, "", msg)
        }
    }

    private fun runSuOutput(cmd: String): Pair<Int, String> {
        val res = execSuDetailed(cmd, globalMnt = true)
        val combined = listOf(res.stdout, res.stderr).filter { it.isNotBlank() }.joinToString("\n")
        return res.exitCode to combined
    }

    fun runModuleActionStreaming(
        moduleDirId: String,
        onStdout: (String) -> Unit,
        onStderr: (String) -> Unit
    ): KsuExecResult {
        if (!KsuModuleActionHelper.validateModuleDirId(moduleDirId)) {
            val err = "Invalid module directory id: $moduleDirId"
            onStderr(err)
            return KsuExecResult(1, "", err)
        }

        val actionCmd = KsuModuleActionHelper.buildModuleActionShellCommand(moduleDirId)
        val suResult = spawnSuStreaming(actionCmd, globalMnt = true, onStdout = onStdout, onStderr = onStderr)
        if (suResult.exitCode == 0) {
            return suResult
        }

        val backend = activeBackend()
        val suDenied = suResult.exitCode < 0 ||
            (suResult.stdout.isBlank() && (
                suResult.stderr.contains("Permission denied", ignoreCase = true) ||
                    suResult.stderr.contains("not allowed", ignoreCase = true) ||
                    suResult.stderr.contains("No such file", ignoreCase = true)
                ))
        if (backend.isIpcActive && suDenied) {
            val (ok, msg) = backend.runModuleAction(moduleDirId)
            msg.lines().filter { it.isNotBlank() }.forEach { line ->
                if (ok) onStdout(line) else onStderr(line)
            }
            return KsuExecResult(
                exitCode = if (ok) 0 else 1,
                stdout = if (ok) msg else "",
                stderr = if (ok) "" else msg
            )
        }
        return suResult
    }

    fun isKsudAvailable(): Boolean = activeBackend().isAvailable()

    fun getFeature(featureId: String): Boolean? = activeBackend().getFeature(featureId)

    fun setFeature(featureId: String, enabled: Boolean): Pair<Boolean, String> =
        activeBackend().setFeature(featureId, enabled)

    fun listModules(context: Context): List<KsuModuleItem> = activeBackend().listModules(context)

    fun setModuleEnabled(id: String, enabled: Boolean): Pair<Boolean, String> =
        activeBackend().setModuleEnabled(id, enabled)

    fun uninstallModule(id: String): Pair<Boolean, String> =
        activeBackend().uninstallModule(id)

    fun undoUninstallModule(id: String): Pair<Boolean, String> =
        activeBackend().undoUninstallModule(id)

    fun runModuleAction(id: String): Pair<Boolean, String> =
        activeBackend().runModuleAction(id)

    fun installModuleZip(zipPath: String): Pair<Boolean, String> =
        activeBackend().installModuleZip(zipPath)

    fun listSuperuserApps(context: Context): List<KsuSuperuserApp> =
        activeBackend().listSuperuserApps(context)

    fun copyUriToTempZip(context: Context, uri: android.net.Uri): File? {
        return try {
            val tmp = File(context.cacheDir, "ksu_module_install.zip")
            context.contentResolver.openInputStream(uri)?.use { input ->
                tmp.outputStream().use { output -> input.copyTo(output) }
            } ?: return null
            tmp
        } catch (_: Throwable) {
            null
        }
    }

    fun resolveBannerPath(context: Context, moduleDirId: String, rawBanner: String): String {
        val trimmed = rawBanner.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            return trimmed
        }
        if (!KsuModuleActionHelper.validateModuleDirId(moduleDirId)) return ""
        val rel = trimmed.trimStart('/')
        if (rel.isEmpty() || rel.split('/').any { it == ".." || it == "." || it.isEmpty() }) return ""

        val safeDirId = moduleDirId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val safeName = rel.replace('/', '_').replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val bannerCacheDir = File(context.cacheDir, "ksu_banners").apply { mkdirs() }
        val dest = File(bannerCacheDir, "${safeDirId}_$safeName")
        val srcPath = KsuModuleActionHelper.shellSingleQuote("/data/adb/modules/$moduleDirId/$rel")
        return try {
            val proc = startSuProcess("cat $srcPath", globalMnt = true)
            val errBuf = StringBuilder()
            val errThread = Thread {
                proc.errorStream.bufferedReader(Charsets.UTF_8).use { errBuf.append(it.readText()) }
            }.apply { start() }
            dest.outputStream().use { out -> proc.inputStream.copyTo(out) }
            val code = proc.waitFor()
            errThread.join()
            if (code == 0 && dest.isFile && dest.length() > 0L) {
                dest.absolutePath
            } else {
                dest.delete()
                ""
            }
        } catch (_: Throwable) {
            dest.delete()
            ""
        }
    }

    fun stageModuleWebRoot(context: Context, moduleDirId: String): WebRootStageResult {
        if (!KsuModuleActionHelper.validateModuleDirId(moduleDirId)) {
            return WebRootStageResult(null, "ID module không hợp lệ: $moduleDirId")
        }
        val safeId = moduleDirId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val destDir = File(context.cacheDir, "ksu_webui/$safeId")
        destDir.deleteRecursively()
        if (!destDir.mkdirs() && !destDir.isDirectory) {
            return WebRootStageResult(null, "Không tạo được thư mục cache cho WebUI")
        }

        val webRootPath = "/data/adb/modules/$moduleDirId/webroot"
        val quotedWebRoot = KsuModuleActionHelper.shellSingleQuote(webRootPath)
        val tarCmd = "if [ ! -d $quotedWebRoot ]; then exit 2; fi; " +
            "if command -v tar >/dev/null 2>&1; then tar -cf - -C $quotedWebRoot .; " +
            "elif [ -x /data/adb/ksu/bin/busybox ]; then /data/adb/ksu/bin/busybox tar -cf - -C $quotedWebRoot .; " +
            "else exit 3; fi"

        var needCpFallback = false
        var stageErr = ""
        try {
            val proc = startSuProcess(tarCmd, globalMnt = true)
            val errBuf = StringBuilder()
            val errThread = Thread {
                proc.errorStream.bufferedReader(Charsets.UTF_8).use { errBuf.append(it.readText()) }
            }.apply { start() }
            val baseCanonical = destDir.canonicalPath
            TarArchiveInputStream(proc.inputStream).use { tar ->
                while (true) {
                    val rawEntry = tar.nextEntry ?: break
                    val entry = rawEntry as? TarArchiveEntry ?: continue
                    val entryName = entry.name.trimStart('/')
                    if (entryName.isEmpty() || entryName == ".") continue
                    val target = File(destDir, entryName)
                    val targetCanonical = target.canonicalPath
                    if (!KsuModuleActionHelper.isSafeRelativeWebPath(baseCanonical, targetCanonical)) {
                        continue
                    }
                    if (entry.isDirectory) {
                        target.mkdirs()
                    } else if (entry.isFile) {
                        target.parentFile?.mkdirs()
                        target.outputStream().use { out -> tar.copyTo(out) }
                    }
                }
            }
            val code = proc.waitFor()
            errThread.join()
            when (code) {
                0 -> {}
                2 -> return WebRootStageResult(null, "Module $moduleDirId không có thư mục webroot")
                3 -> needCpFallback = true
                else -> {
                    stageErr = errBuf.toString().trim()
                    needCpFallback = true
                }
            }
        } catch (t: Throwable) {
            stageErr = t.message.orEmpty()
            needCpFallback = true
        }

        val indexFile = File(destDir, "index.html")
        if (indexFile.isFile) {
            return WebRootStageResult(destDir, null)
        }

        if (needCpFallback) {
            destDir.deleteRecursively()
            val uid = android.os.Process.myUid()
            val quotedDest = KsuModuleActionHelper.shellSingleQuote(destDir.absolutePath)
            val cpCmd = "[ -d $quotedWebRoot ] || exit 2; " +
                "mkdir -p $quotedDest && cp -r $quotedWebRoot/. $quotedDest/ && " +
                "chown -R $uid:$uid $quotedDest && chmod -R u+rwX,go+rX $quotedDest && " +
                "(restorecon -R $quotedDest 2>/dev/null || true)"
            val cpRes = execSuDetailed(cpCmd, globalMnt = true)
            if (cpRes.exitCode == 2) {
                return WebRootStageResult(null, "Module $moduleDirId không có thư mục webroot")
            }
            if (cpRes.exitCode == 0 && indexFile.isFile) {
                return WebRootStageResult(destDir, null)
            }
            val fallbackErr = listOf(cpRes.stderr, cpRes.stdout, stageErr)
                .firstOrNull { it.isNotBlank() }
                ?: "Không thể sao chép webroot (mã ${cpRes.exitCode})"
            return WebRootStageResult(null, fallbackErr)
        }

        val detail = stageErr.ifBlank { "Thiếu index.html trong webroot của $moduleDirId" }
        return WebRootStageResult(null, detail)
    }

    fun execSuCommand(cmd: String): Pair<Int, String> {
        val res = execSuDetailed(cmd, globalMnt = true)
        val combined = listOf(res.stdout, res.stderr).filter { it.isNotBlank() }.joinToString("\n")
        return res.exitCode to combined
    }
}
