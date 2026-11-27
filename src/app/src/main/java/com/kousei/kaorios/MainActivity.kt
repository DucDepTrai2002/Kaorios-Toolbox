package com.kousei.kaorios

import com.kousei.kaorios.ui.theme.KaoriosTheme
import com.kousei.kaorios.ui.components.*
import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.kousei.kaorios.payload.PayloadDumperContext
import com.kousei.kaorios.system.SettingsManager
import com.kousei.kaorios.system.SystemManager
import com.kousei.kaorios.system.RuntimeInitWarning
import com.kousei.kaorios.ui.screens.MainScreen
import com.kousei.kaorios.ui.theme.KaoriosToolboxTheme
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.system.exitProcess

class MainActivity : ComponentActivity() {
    @SuppressLint("LocalContextConfigurationRead")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PayloadDumperContext.init(applicationContext)
        enableEdgeToEdge()

        val settingsManager = SettingsManager(this)
        val systemManager = SystemManager(this, settingsManager.isFallbackEnabled)

        val hostActivity = this
        setContent {
            val context = LocalContext.current
            // hi → Hindi (India): res/values-hi-rIN. in → Indonesian (Bahasa): res/values-in (mã ISO 639-1 legacy, không phải quốc gia Ấn Độ).
            val locale = when (settingsManager.language) {
                "vi" -> Locale("vi")
                "en" -> Locale("en")
                "hi" -> Locale.forLanguageTag("hi-IN")
                "in" -> Locale.forLanguageTag("id")
                "es" -> Locale("es")
                "zh" -> Locale.forLanguageTag("zh-CN")
                "th" -> Locale("th")
                "ru" -> Locale("ru")
                else -> Locale.getDefault()
            }

            // Cùng logic dark/light với KaoriosToolboxTheme để Context resolve đúng -night resources
            // (vd. drawable-night/home_hero) khi user chọn chủ đề trong app thay vì chỉ theo Activity.
            val darkTheme = when (settingsManager.themeMode) {
                "light" -> false
                "dark" -> true
                else -> isSystemInDarkTheme()
            }
            SideEffect {
                WindowInsetsControllerCompat(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
                window.isNavigationBarContrastEnforced = false
            }
            val configuration = Configuration(context.resources.configuration)
            configuration.setLocale(locale)
            configuration.uiMode =
                (configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                    if (darkTheme) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            val localizedContext = context.createConfigurationContext(configuration)
            val activityResultRegistryOwner = LocalActivityResultRegistryOwner.current

            if (activityResultRegistryOwner != null) {
                CompositionLocalProvider(
                    LocalContext provides localizedContext,
                    LocalActivityResultRegistryOwner provides activityResultRegistryOwner
                ) {
                    KaoriosToolboxTheme(
                        themeMode = settingsManager.themeMode,
                        uiStyle = settingsManager.uiStyle
                    ) {
                        fun openManageWriteSettingsIfNeeded() {
                            if (!systemManager.isFrameworkInstalled() || Settings.System.canWrite(context)) return
                            try {
                                context.startActivity(
                                    Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                                        data = Uri.parse("package:${context.packageName}")
                                    }
                                )
                            } catch (_: Exception) {
                            }
                        }

                        LaunchedEffect(Unit) {
                            openManageWriteSettingsIfNeeded()
                        }

                        LaunchedEffect(Unit) {
                            launch(Dispatchers.IO) {
                                if (systemManager.isFrameworkInstalled()) {
                                    val initResult = systemManager.initializeRuntimeState()
                                    if (initResult.hasWarning) {
                                        withContext(Dispatchers.Main) {
                                            for (warn in initResult.warnings) {
                                                val msg = when (warn) {
                                                    RuntimeInitWarning.BLACKLIST_MIGRATION_FAILED -> context.getString(R.string.runtime_init_warn_blacklist)
                                                    RuntimeInitWarning.MANAGER_PACKAGE_SYNC_FAILED -> context.getString(R.string.runtime_init_warn_pkg_sync)
                                                    RuntimeInitWarning.MANAGER_PACKAGE_PARTIAL_WRITE -> context.getString(R.string.runtime_init_warn_pkg_partial)
                                                }
                                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                }
                                systemManager.removeLegacyNexAlloySettingsIfNeeded()
                                systemManager.removeLegacyHideToolboxSettingIfNeeded()
                            }
                        }

                        MainScreen(
                            hostActivity = hostActivity,
                            systemManager = systemManager,
                            settingsManager = settingsManager,
                            onExitApp = {
                                finishAffinity()
                                exitProcess(0)
                            }
                        )
                    }
                }
            } else {
                CompositionLocalProvider(LocalContext provides localizedContext) {
                    KaoriosToolboxTheme(
                        themeMode = settingsManager.themeMode,
                        uiStyle = settingsManager.uiStyle
                    ) {
                        MainScreen(
                            hostActivity = hostActivity,
                            systemManager = systemManager,
                            settingsManager = settingsManager,
                            onExitApp = {
                                finishAffinity()
                                exitProcess(0)
                            }
                        )
                    }
                }
            }
        }
    }
}
