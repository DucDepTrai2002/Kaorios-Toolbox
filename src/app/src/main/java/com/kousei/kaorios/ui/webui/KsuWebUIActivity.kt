package com.kousei.kaorios.ui.webui

import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.systemBars
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kousei.kaorios.R
import com.kousei.kaorios.system.KsuManagerControl
import com.kousei.kaorios.system.KsuModuleActionHelper
import com.kousei.kaorios.system.KsuModuleItem
import com.kousei.kaorios.ui.components.KaoriosButton
import com.kousei.kaorios.ui.components.KaoriosCard
import com.kousei.kaorios.ui.components.KaoriosProgressIndicator
import com.kousei.kaorios.ui.components.KaoriosTextField
import com.kousei.kaorios.ui.theme.AppearancePreferences
import com.kousei.kaorios.ui.theme.KaoriosTheme
import com.kousei.kaorios.ui.theme.KaoriosToolboxTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.GZIPInputStream

/**
 * Full-screen Activity for KernelSU module WebUIs modeled after AweYukiSU's `WebUIActivity`.
 */
class KsuWebUIActivity : ComponentActivity() {

    companion object {
        const val EXTRA_MODULE_ID = "module_id"
        const val EXTRA_MODULE_DIR_ID = "module_dir_id"
        const val EXTRA_MODULE_NAME = "module_name"
        const val EXTRA_MODULE_PROPS_JSON = "module_props_json"
        private const val WEBUI_HOME_URL = "https://mui.kernelsu.org/index.html"

        internal fun createIntent(context: Context, module: KsuModuleItem): Intent =
            Intent(context, KsuWebUIActivity::class.java).apply {
                data = Uri.Builder()
                    .scheme("kernelsu")
                    .authority("webui")
                    .appendQueryParameter("id", module.id)
                    .build()
                putExtra(EXTRA_MODULE_ID, module.id)
                putExtra(EXTRA_MODULE_DIR_ID, module.dirId)
                putExtra(EXTRA_MODULE_NAME, module.name)
                putExtra(EXTRA_MODULE_PROPS_JSON, module.rawPropsJson)
            }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        window.isNavigationBarContrastEnforced = false
        @Suppress("DEPRECATION")
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        super.onCreate(savedInstanceState)

        val moduleId = intent.getStringExtra(EXTRA_MODULE_ID)?.trim().orEmpty()
            .ifEmpty { intent.data?.getQueryParameter("id")?.trim().orEmpty() }
        val moduleDirId = intent.getStringExtra(EXTRA_MODULE_DIR_ID)?.trim().orEmpty()
            .ifEmpty { moduleId }
        val moduleName = intent.getStringExtra(EXTRA_MODULE_NAME)?.trim().orEmpty()
            .ifEmpty { moduleId }
        val rawPropsJson = intent.getStringExtra(EXTRA_MODULE_PROPS_JSON).orEmpty()

        if (moduleDirId.isEmpty() || !KsuModuleActionHelper.validateModuleDirId(moduleDirId)) {
            Toast.makeText(this, "ID module WebUI không hợp lệ", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val label = "Kaorios - $moduleName"
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            @Suppress("DEPRECATION")
            setTaskDescription(ActivityManager.TaskDescription(label))
        } else {
            setTaskDescription(ActivityManager.TaskDescription.Builder().setLabel(label).build())
        }

        val prefs = getSharedPreferences("kaorios_settings", MODE_PRIVATE)
        val themeMode = prefs.getString("theme_mode", "system") ?: "system"
        val uiStyle = AppearancePreferences.read(prefs)

        setContent {
            KaoriosToolboxTheme(themeMode = themeMode, uiStyle = uiStyle) {
                KsuWebUIScreen(
                    moduleId = moduleId.ifEmpty { moduleDirId },
                    moduleDirId = moduleDirId,
                    moduleName = moduleName,
                    rawPropsJson = rawPropsJson,
                    onFinish = { finish() }
                )
            }
        }
    }
}

private sealed interface WebUiDialogPrompt {
    data class Alert(val message: String, val result: JsResult) : WebUiDialogPrompt
    data class Confirm(val message: String, val result: JsResult) : WebUiDialogPrompt
    data class Prompt(val message: String, val defaultValue: String, val result: JsPromptResult) : WebUiDialogPrompt
}

private data class WebUiPixelInsets(
    val top: Int = 0,
    val bottom: Int = 0,
    val left: Int = 0,
    val right: Int = 0
)

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun KsuWebUIScreen(
    moduleId: String,
    moduleDirId: String,
    moduleName: String,
    rawPropsJson: String,
    onFinish: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val drawingInsets = WindowInsets.safeDrawing
    val systemBarsInsets = WindowInsets.systemBars
    val imeInsets = WindowInsets.ime

    var stagedDir by remember(moduleDirId) { mutableStateOf<File?>(null) }
    var stageError by remember(moduleDirId) { mutableStateOf<String?>(null) }
    var isInsetsEnabled by remember { mutableStateOf(false) }
    var webCanGoBack by remember { mutableStateOf(false) }
    var dialogPrompt by remember { mutableStateOf<WebUiDialogPrompt?>(null) }
    var filePathCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val webViewAlive = remember { AtomicBoolean(true) }
    val currentInsetsRef = remember { AtomicReference(WebUiPixelInsets()) }
    val colorsCss = rememberMonetColorsCss()
    val currentColorsCss by rememberUpdatedState(colorsCss)

    val fileChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uris: Array<Uri>? = if (result.resultCode == Activity.RESULT_OK) {
            result.data?.let { data ->
                if (data.clipData != null) {
                    Array(data.clipData!!.itemCount) { i -> data.clipData!!.getItemAt(i).uri }
                } else {
                    data.data?.let { arrayOf(it) }
                }
            }
        } else {
            null
        }
        filePathCallback?.onReceiveValue(uris)
        filePathCallback = null
    }

    LaunchedEffect(moduleDirId) {
        val result = withContext(Dispatchers.IO) {
            KsuManagerControl.stageModuleWebRoot(context, moduleDirId)
        }
        if (result.dir != null) {
            stagedDir = result.dir
            stageError = null
        } else {
            stageError = result.error ?: "Không mở được WebUI cho $moduleDirId"
        }
    }

    LaunchedEffect(density, layoutDirection, systemBarsInsets, isInsetsEnabled) {
        if (!isInsetsEnabled) return@LaunchedEffect
        snapshotFlow {
            val top = (systemBarsInsets.getTop(density) / density.density).toInt()
            val bottom = (systemBarsInsets.getBottom(density) / density.density).toInt()
            val left = (systemBarsInsets.getLeft(density, layoutDirection) / density.density).toInt()
            val right = (systemBarsInsets.getRight(density, layoutDirection) / density.density).toInt()
            WebUiPixelInsets(top, bottom, left, right)
        }.collect { newInsets ->
            if (currentInsetsRef.getAndSet(newInsets) != newInsets) {
                val js = KsuModuleActionHelper.generateInsetsJs(
                    newInsets.top,
                    newInsets.bottom,
                    newInsets.left,
                    newInsets.right
                )
                webViewRef?.evaluateJavascript(js, null)
            }
        }
    }

    DisposableEffect(lifecycleOwner, webViewRef) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> webViewRef?.onResume()
                Lifecycle.Event.ON_PAUSE -> webViewRef?.onPause()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewAlive.set(false)
            filePathCallback?.onReceiveValue(null)
            filePathCallback = null
            when (val p = dialogPrompt) {
                is WebUiDialogPrompt.Alert -> p.result.cancel()
                is WebUiDialogPrompt.Confirm -> p.result.cancel()
                is WebUiDialogPrompt.Prompt -> p.result.cancel()
                null -> {}
            }
            dialogPrompt = null
            webViewRef?.let { view ->
                (view.parent as? ViewGroup)?.removeView(view)
                view.destroy()
            }
            webViewRef = null
        }
    }

    BackHandler(enabled = webCanGoBack) {
        webViewRef?.goBack()
    }

    val innerPadding = if (isInsetsEnabled) imeInsets.asPaddingValues() else drawingInsets.asPaddingValues()

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = KaoriosTheme.colorScheme.background
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val dir = stagedDir
            val err = stageError
            when {
                err != null -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        KaoriosCard {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = "$moduleName WebUI",
                                    style = KaoriosTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = KaoriosTheme.colorScheme.error
                                )
                                Text(
                                    text = err,
                                    style = KaoriosTheme.typography.bodyMedium,
                                    color = KaoriosTheme.colorScheme.onSurfaceVariant
                                )
                                KaoriosButton(
                                    onClick = onFinish,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(stringResource(R.string.close))
                                }
                            }
                        }
                    }
                }

                dir == null -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        KaoriosProgressIndicator()
                    }
                }

                else -> {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            val isDebuggable =
                                (ctx.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
                            WebView.setWebContentsDebuggingEnabled(isDebuggable)

                            WebView(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                setBackgroundColor(AndroidColor.TRANSPARENT)
                                settings.apply {
                                    javaScriptEnabled = true
                                    domStorageEnabled = true
                                    allowFileAccess = false
                                }

                                val bridge = KsuWebViewBridge(
                                    context = ctx,
                                    webViewProvider = { webViewRef },
                                    isAlive = { webViewAlive.get() },
                                    moduleId = moduleId,
                                    moduleDirId = moduleDirId,
                                    rawModulePropsJson = rawPropsJson,
                                    onInsetsEnabledChanged = { enabled ->
                                        isInsetsEnabled = enabled
                                    },
                                    onRequestExit = onFinish
                                )
                                addJavascriptInterface(bridge, "ksu")

                                webChromeClient = object : WebChromeClient() {
                                    override fun onJsAlert(
                                        view: WebView?,
                                        url: String?,
                                        message: String?,
                                        result: JsResult?
                                    ): Boolean {
                                        if (message == null || result == null) return false
                                        dialogPrompt = WebUiDialogPrompt.Alert(message, result)
                                        return true
                                    }

                                    override fun onJsConfirm(
                                        view: WebView?,
                                        url: String?,
                                        message: String?,
                                        result: JsResult?
                                    ): Boolean {
                                        if (message == null || result == null) return false
                                        dialogPrompt = WebUiDialogPrompt.Confirm(message, result)
                                        return true
                                    }

                                    override fun onJsPrompt(
                                        view: WebView?,
                                        url: String?,
                                        message: String?,
                                        defaultValue: String?,
                                        result: JsPromptResult?
                                    ): Boolean {
                                        if (message == null || result == null) return false
                                        dialogPrompt = WebUiDialogPrompt.Prompt(
                                            message = message,
                                            defaultValue = defaultValue.orEmpty(),
                                            result = result
                                        )
                                        return true
                                    }

                                    override fun onShowFileChooser(
                                        webView: WebView?,
                                        callback: ValueCallback<Array<Uri>>?,
                                        params: FileChooserParams?
                                    ): Boolean {
                                        filePathCallback?.onReceiveValue(null)
                                        filePathCallback = callback
                                        val intent = params?.createIntent()
                                            ?: Intent(Intent.ACTION_GET_CONTENT).apply { type = "*/*" }
                                        if (params?.mode == FileChooserParams.MODE_OPEN_MULTIPLE) {
                                            intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                                        }
                                        return try {
                                            fileChooserLauncher.launch(intent)
                                            true
                                        } catch (_: Throwable) {
                                            filePathCallback?.onReceiveValue(null)
                                            filePathCallback = null
                                            false
                                        }
                                    }
                                }

                                webViewClient = object : WebViewClient() {
                                    override fun shouldInterceptRequest(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): WebResourceResponse? {
                                        val url = request?.url ?: return null
                                        if (url.scheme.equals("ksu", ignoreCase = true) &&
                                            url.host.equals("icon", ignoreCase = true)
                                        ) {
                                            val pkg = url.path?.trimStart('/').orEmpty()
                                            if (pkg.isNotEmpty()) {
                                                val bytes = loadAppIconPng(ctx, pkg)
                                                if (bytes != null) {
                                                    return WebResourceResponse(
                                                        "image/png",
                                                        null,
                                                        200,
                                                        "OK",
                                                        mapOf("Access-Control-Allow-Origin" to "*"),
                                                        ByteArrayInputStream(bytes)
                                                    )
                                                }
                                            }
                                            return WebResourceResponse(null, null, null)
                                        }

                                        if (url.host.equals("mui.kernelsu.org", ignoreCase = true)) {
                                            return handleLocalWebUiRequest(
                                                webRootDir = dir,
                                                rawPath = url.path,
                                                insetsSupplier = { currentInsetsRef.get() },
                                                onInsetsRequested = { isInsetsEnabled = true },
                                                colorsCss = currentColorsCss
                                            )
                                        }
                                        return super.shouldInterceptRequest(view, request)
                                    }

                                    override fun doUpdateVisitedHistory(
                                        view: WebView?,
                                        url: String?,
                                        isReload: Boolean
                                    ) {
                                        webCanGoBack = view?.canGoBack() == true
                                        if (isInsetsEnabled) {
                                            val cur = currentInsetsRef.get()
                                            val js = KsuModuleActionHelper.generateInsetsJs(
                                                cur.top,
                                                cur.bottom,
                                                cur.left,
                                                cur.right
                                            )
                                            view?.evaluateJavascript(js, null)
                                        }
                                        super.doUpdateVisitedHistory(view, url, isReload)
                                    }
                                }

                                webViewRef = this
                                val homeUrl = "https://mui.kernelsu.org/index.html"
                                if (width > 0 && height > 0) {
                                    loadUrl(homeUrl)
                                } else {
                                    addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
                                        override fun onLayoutChange(
                                            v: View,
                                            left: Int,
                                            top: Int,
                                            right: Int,
                                            bottom: Int,
                                            oldLeft: Int,
                                            oldTop: Int,
                                            oldRight: Int,
                                            oldBottom: Int
                                        ) {
                                            if (v.width > 0 && v.height > 0) {
                                                v.removeOnLayoutChangeListener(this)
                                                (v as WebView).loadUrl(homeUrl)
                                            }
                                        }
                                    })
                                }
                            }
                        }
                    )
                }
            }
        }
    }

    when (val activePrompt = dialogPrompt) {
        is WebUiDialogPrompt.Alert -> {
            AlertDialog(
                onDismissRequest = {
                    activePrompt.result.confirm()
                    dialogPrompt = null
                },
                title = { Text(moduleName) },
                text = { Text(activePrompt.message) },
                confirmButton = {
                    Button(onClick = {
                        activePrompt.result.confirm()
                        dialogPrompt = null
                    }) {
                        Text(stringResource(android.R.string.ok))
                    }
                }
            )
        }

        is WebUiDialogPrompt.Confirm -> {
            AlertDialog(
                onDismissRequest = {
                    activePrompt.result.cancel()
                    dialogPrompt = null
                },
                title = { Text(moduleName) },
                text = { Text(activePrompt.message) },
                confirmButton = {
                    Button(onClick = {
                        activePrompt.result.confirm()
                        dialogPrompt = null
                    }) {
                        Text(stringResource(android.R.string.ok))
                    }
                },
                dismissButton = {
                    OutlinedButton(onClick = {
                        activePrompt.result.cancel()
                        dialogPrompt = null
                    }) {
                        Text(stringResource(android.R.string.cancel))
                    }
                }
            )
        }

        is WebUiDialogPrompt.Prompt -> {
            var inputValue by remember(activePrompt) { mutableStateOf(activePrompt.defaultValue) }
            AlertDialog(
                onDismissRequest = {
                    activePrompt.result.cancel()
                    dialogPrompt = null
                },
                title = { Text(moduleName) },
                text = {
                    Column {
                        Text(activePrompt.message)
                        Spacer(Modifier.height(8.dp))
                        KaoriosTextField(
                            value = inputValue,
                            onValueChange = { inputValue = it },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        activePrompt.result.confirm(inputValue)
                        dialogPrompt = null
                    }) {
                        Text(stringResource(android.R.string.ok))
                    }
                },
                dismissButton = {
                    OutlinedButton(onClick = {
                        activePrompt.result.cancel()
                        dialogPrompt = null
                    }) {
                        Text(stringResource(android.R.string.cancel))
                    }
                }
            )
        }

        null -> {}
    }
}

private fun handleLocalWebUiRequest(
    webRootDir: File,
    rawPath: String?,
    insetsSupplier: () -> WebUiPixelInsets,
    onInsetsRequested: () -> Unit,
    colorsCss: String
): WebResourceResponse {
    val cleanRel = rawPath?.trimStart('/').orEmpty().let {
        when {
            it.isEmpty() -> "index.html"
            it.endsWith("/") -> "${it}index.html"
            else -> it
        }
    }

    if (cleanRel == "internal/insets.css") {
        onInsetsRequested()
        val insets = insetsSupplier()
        val css = KsuModuleActionHelper.generateInsetsCss(
            insets.top,
            insets.bottom,
            insets.left,
            insets.right
        )
        return WebResourceResponse(
            "text/css",
            "utf-8",
            200,
            "OK",
            mapOf("Access-Control-Allow-Origin" to "*"),
            ByteArrayInputStream(css.toByteArray(StandardCharsets.UTF_8))
        )
    }

    if (cleanRel == "internal/colors.css") {
        return WebResourceResponse(
            "text/css",
            "utf-8",
            200,
            "OK",
            mapOf("Access-Control-Allow-Origin" to "*"),
            ByteArrayInputStream(colorsCss.toByteArray(StandardCharsets.UTF_8))
        )
    }

    return try {
        val baseCanonical = webRootDir.canonicalPath
        var target = File(webRootDir, cleanRel)
        if (target.isDirectory) {
            target = File(target, "index.html")
        }
        val targetCanonical = target.canonicalPath
        if (!KsuModuleActionHelper.isSafeRelativeWebPath(baseCanonical, targetCanonical) || !target.isFile) {
            return WebResourceResponse(null, null, null)
        }
        val mime = KsuModuleActionHelper.guessWebUiMimeType(cleanRel)
        val encoding = if (KsuModuleActionHelper.isTextMimeType(mime)) "utf-8" else null
        val stream = if (cleanRel.endsWith(".svgz", ignoreCase = true)) {
            GZIPInputStream(target.inputStream())
        } else {
            target.inputStream()
        }
        WebResourceResponse(
            mime,
            encoding,
            200,
            "OK",
            mapOf("Access-Control-Allow-Origin" to "*"),
            stream
        )
    } catch (_: Throwable) {
        WebResourceResponse(null, null, null)
    }
}

private fun loadAppIconPng(context: Context, packageName: String): ByteArray? {
    return try {
        val drawable = context.packageManager.getApplicationIcon(packageName)
        val bitmap = drawable.toBitmap(width = 256, height = 256, config = Bitmap.Config.ARGB_8888)
        ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        }
    } catch (_: Throwable) {
        null
    }
}

@Composable
private fun rememberMonetColorsCss(): String {
    val colorScheme = MaterialTheme.colorScheme
    val tonalSurface = colorScheme.surfaceColorAtElevation(1.dp)
    return remember(colorScheme, tonalSurface) {
        fun Color.toCssHex(): String {
            fun Float.ch(): String = (this * 255).toInt().coerceIn(0, 255).toString(16).padStart(2, '0')
            return if (alpha == 1f) {
                "#${red.ch()}${green.ch()}${blue.ch()}"
            } else {
                "#${red.ch()}${green.ch()}${blue.ch()}${alpha.ch()}"
            }
        }
        val vars = linkedMapOf(
            "primary" to colorScheme.primary.toCssHex(),
            "onPrimary" to colorScheme.onPrimary.toCssHex(),
            "primaryContainer" to colorScheme.primaryContainer.toCssHex(),
            "onPrimaryContainer" to colorScheme.onPrimaryContainer.toCssHex(),
            "inversePrimary" to colorScheme.inversePrimary.toCssHex(),
            "secondary" to colorScheme.secondary.toCssHex(),
            "onSecondary" to colorScheme.onSecondary.toCssHex(),
            "secondaryContainer" to colorScheme.secondaryContainer.toCssHex(),
            "onSecondaryContainer" to colorScheme.onSecondaryContainer.toCssHex(),
            "tertiary" to colorScheme.tertiary.toCssHex(),
            "onTertiary" to colorScheme.onTertiary.toCssHex(),
            "tertiaryContainer" to colorScheme.tertiaryContainer.toCssHex(),
            "onTertiaryContainer" to colorScheme.onTertiaryContainer.toCssHex(),
            "background" to colorScheme.background.toCssHex(),
            "onBackground" to colorScheme.onBackground.toCssHex(),
            "surface" to colorScheme.surface.toCssHex(),
            "tonalSurface" to tonalSurface.toCssHex(),
            "onSurface" to colorScheme.onSurface.toCssHex(),
            "surfaceVariant" to colorScheme.surfaceVariant.toCssHex(),
            "onSurfaceVariant" to colorScheme.onSurfaceVariant.toCssHex(),
            "surfaceTint" to colorScheme.surfaceTint.toCssHex(),
            "inverseSurface" to colorScheme.inverseSurface.toCssHex(),
            "inverseOnSurface" to colorScheme.inverseOnSurface.toCssHex(),
            "error" to colorScheme.error.toCssHex(),
            "onError" to colorScheme.onError.toCssHex(),
            "errorContainer" to colorScheme.errorContainer.toCssHex(),
            "onErrorContainer" to colorScheme.onErrorContainer.toCssHex(),
            "outline" to colorScheme.outline.toCssHex(),
            "outlineVariant" to colorScheme.outlineVariant.toCssHex(),
            "scrim" to colorScheme.scrim.toCssHex(),
            "surfaceBright" to colorScheme.surfaceBright.toCssHex(),
            "surfaceDim" to colorScheme.surfaceDim.toCssHex(),
            "surfaceContainer" to colorScheme.surfaceContainer.toCssHex(),
            "surfaceContainerHigh" to colorScheme.surfaceContainerHigh.toCssHex(),
            "surfaceContainerHighest" to colorScheme.surfaceContainerHighest.toCssHex(),
            "surfaceContainerLow" to colorScheme.surfaceContainerLow.toCssHex(),
            "surfaceContainerLowest" to colorScheme.surfaceContainerLowest.toCssHex(),
            "filledTonalButtonContentColor" to colorScheme.onPrimaryContainer.toCssHex(),
            "filledTonalButtonContainerColor" to colorScheme.secondaryContainer.toCssHex(),
            "filledTonalButtonDisabledContentColor" to colorScheme.onSurfaceVariant.toCssHex(),
            "filledTonalButtonDisabledContainerColor" to colorScheme.surfaceVariant.toCssHex(),
            "filledCardContentColor" to colorScheme.onPrimaryContainer.toCssHex(),
            "filledCardContainerColor" to colorScheme.primaryContainer.toCssHex(),
            "filledCardDisabledContentColor" to colorScheme.onSurfaceVariant.toCssHex(),
            "filledCardDisabledContainerColor" to colorScheme.surfaceVariant.toCssHex()
        )
        buildString {
            append(":root {\n")
            vars.forEach { (k, v) -> append("  --$k: $v;\n") }
            append("}\n")
        }
    }
}
