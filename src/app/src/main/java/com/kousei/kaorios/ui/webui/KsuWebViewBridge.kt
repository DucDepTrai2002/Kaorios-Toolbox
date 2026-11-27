package com.kousei.kaorios.ui.webui

import android.app.Activity
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.Toast
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.kousei.kaorios.system.KsuManagerControl
import com.kousei.kaorios.system.KsuModuleActionHelper
import org.json.JSONArray
import org.json.JSONObject

/**
 * WebView JS bridge matching AweYukiSU / KernelSU WebUI API (`window.ksu`).
 * Checks [isAlive] before posting callbacks back into [WebView] so late worker
 * threads cannot touch a destroyed WebView instance.
 */
internal class KsuWebViewBridge(
    private val context: Context,
    private val webViewProvider: () -> WebView?,
    private val isAlive: () -> Boolean,
    private val moduleId: String,
    private val moduleDirId: String,
    private val rawModulePropsJson: String,
    private val onInsetsEnabledChanged: (Boolean) -> Unit,
    private val onRequestExit: () -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    private fun postToWebView(action: (WebView) -> Unit) {
        mainHandler.post {
            if (!isAlive()) return@post
            val view = webViewProvider() ?: return@post
            action(view)
        }
    }

    @JavascriptInterface
    fun exec(cmd: String): String {
        return KsuManagerControl.execSuDetailed(cmd, globalMnt = true).stdout
    }

    @JavascriptInterface
    fun exec(cmd: String, callbackFunc: String) {
        exec(cmd, null, callbackFunc)
    }

    @JavascriptInterface
    fun exec(cmd: String, options: String?, callbackFunc: String) {
        val fullCmd = KsuModuleActionHelper.buildShellCommandWithOptions(
            command = cmd,
            argsJson = null,
            optionsJson = options
        )
        Thread({
            val result = KsuManagerControl.execSuDetailed(fullCmd, globalMnt = true)
            val jsCode = "(function() { try { $callbackFunc(${result.exitCode}, ${
                JSONObject.quote(result.stdout)
            }, ${JSONObject.quote(result.stderr)}); } catch(e) { console.error(e); } })();"
            postToWebView { it.evaluateJavascript(jsCode, null) }
        }, "ksu-webui-exec").apply { isDaemon = true }.start()
    }

    @JavascriptInterface
    fun spawn(command: String, args: String?, callbackFunc: String) {
        spawn(command, args, null, callbackFunc)
    }

    @JavascriptInterface
    fun spawn(command: String, args: String?, options: String?, callbackFunc: String) {
        val fullCmd = KsuModuleActionHelper.buildShellCommandWithOptions(
            command = command,
            argsJson = args,
            optionsJson = options
        )
        fun emitData(streamName: String, line: String) {
            val jsCode = "(function() { try { $callbackFunc.$streamName.emit('data', ${
                JSONObject.quote("$line\n")
            }); } catch(e) { console.error('emitData', e); } })();"
            postToWebView { it.evaluateJavascript(jsCode, null) }
        }

        Thread({
            val result = KsuManagerControl.spawnSuStreaming(
                cmd = fullCmd,
                globalMnt = true,
                onStdout = { line -> emitData("stdout", line) },
                onStderr = { line -> emitData("stderr", line) }
            )
            val exitJs = "(function() { try { $callbackFunc.emit('exit', ${result.exitCode}); } catch(e) { console.error(e); } })();"
            postToWebView { it.evaluateJavascript(exitJs, null) }
            if (result.exitCode != 0) {
                val errMsg = result.stderr.ifBlank { "Exit code ${result.exitCode}" }
                val errJs = "(function() { try { var err = new Error(); err.exitCode = ${result.exitCode}; err.message = ${
                    JSONObject.quote(errMsg)
                }; $callbackFunc.emit('error', err); } catch(e) { console.error(e); } })();"
                postToWebView { it.evaluateJavascript(errJs, null) }
            }
        }, "ksu-webui-spawn").apply { isDaemon = true }.start()
    }

    @JavascriptInterface
    fun toast(msg: String) {
        postToWebView { view ->
            Toast.makeText(view.context, msg, Toast.LENGTH_SHORT).show()
        }
    }

    @JavascriptInterface
    fun fullScreen(enable: Boolean) {
        postToWebView { view ->
            val activity = view.context as? Activity ?: context as? Activity
            if (activity != null) {
                val controller = WindowInsetsControllerCompat(activity.window, activity.window.decorView)
                if (enable) {
                    controller.hide(WindowInsetsCompat.Type.systemBars())
                    controller.systemBarsBehavior =
                        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                } else {
                    controller.show(WindowInsetsCompat.Type.systemBars())
                }
            }
            onInsetsEnabledChanged(enable)
        }
    }

    @JavascriptInterface
    fun enableInsets(enable: Boolean = true) {
        onInsetsEnabledChanged(enable)
    }

    @JavascriptInterface
    fun enableEdgeToEdge(enable: Boolean = true) {
        onInsetsEnabledChanged(enable)
    }

    @JavascriptInterface
    fun moduleInfo(): String {
        val obj = try {
            if (rawModulePropsJson.isNotBlank()) JSONObject(rawModulePropsJson) else JSONObject()
        } catch (_: Throwable) {
            JSONObject()
        }
        obj.put("moduleDir", "/data/adb/modules/$moduleDirId")
        obj.put("dir_id", moduleDirId)
        obj.put("id", moduleId)
        return obj.toString()
    }

    @JavascriptInterface
    fun listPackages(type: String): String {
        val pm = context.packageManager
        val packages = try {
            pm.getInstalledPackages(0)
        } catch (_: Throwable) {
            emptyList()
        }
        val filtered = packages.filter { pkgInfo ->
            val isSys = ((pkgInfo.applicationInfo?.flags ?: 0) and ApplicationInfo.FLAG_SYSTEM) != 0
            when (type.lowercase()) {
                "system" -> isSys
                "user" -> !isSys
                else -> true
            }
        }.map { it.packageName }.sorted()

        return JSONArray().apply {
            filtered.forEach { put(it) }
        }.toString()
    }

    @JavascriptInterface
    fun getPackagesInfo(packageNamesJson: String): String {
        val requested = try {
            JSONArray(packageNamesJson)
        } catch (_: Throwable) {
            return "[]"
        }
        val pm = context.packageManager
        val out = JSONArray()
        for (i in 0 until requested.length()) {
            val pkgName = requested.optString(i, "").trim()
            if (pkgName.isEmpty()) continue
            val obj = JSONObject().put("packageName", pkgName)
            try {
                val info = pm.getPackageInfo(pkgName, 0)
                val appInfo = info.applicationInfo
                obj.put("versionName", info.versionName.orEmpty())
                obj.put("versionCode", info.longVersionCode)
                obj.put("appLabel", appInfo?.loadLabel(pm)?.toString() ?: pkgName)
                obj.put("isSystem", ((appInfo?.flags ?: 0) and ApplicationInfo.FLAG_SYSTEM) != 0)
                obj.put("uid", appInfo?.uid ?: 0)
            } catch (_: PackageManager.NameNotFoundException) {
                obj.put("error", "Package not found or inaccessible")
            } catch (t: Throwable) {
                obj.put("error", t.message ?: "Package query failed")
            }
            out.put(obj)
        }
        return out.toString()
    }

    @JavascriptInterface
    fun exit() {
        mainHandler.post { onRequestExit() }
    }
}
