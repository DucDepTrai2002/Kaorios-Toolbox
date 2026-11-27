package com.kousei.kaorios.data

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import com.kousei.framework.KaoriosFramework
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class AppListSource {
    LOCAL_PACKAGE_MANAGER,
    FRAMEWORK_FALLBACK,
    EMPTY
}

data class InstalledAppItem(
    val packageName: String,
    val appLabel: String,
    val isSystemApp: Boolean,
    val appIcon: Drawable? = null
)

data class InstalledAppGroups(
    val userApps: List<InstalledAppItem>,
    val systemApps: List<InstalledAppItem>,
    val source: AppListSource,
    val generatedAtMillis: Long
)

object InstalledAppsRepository {
    private val cacheLock = Any()

    @Volatile
    private var cachedGroups: InstalledAppGroups? = null

    suspend fun getInstalledApps(
        context: Context,
        forceRefresh: Boolean = false
    ): InstalledAppGroups = withContext(Dispatchers.IO) {
        synchronized(cacheLock) {
            if (!forceRefresh) {
                cachedGroups?.let { return@withContext it }
            }
        }

        val local = loadFromPackageManager(context)
        if (local != null && (local.userApps.isNotEmpty() || local.systemApps.isNotEmpty())) {
            synchronized(cacheLock) {
                cachedGroups = local
            }
            return@withContext local
        }

        val frameworkFallback = loadFromFramework(context, forceRefresh)
        synchronized(cacheLock) {
            cachedGroups = frameworkFallback
        }
        frameworkFallback
    }

    private fun loadFromPackageManager(context: Context): InstalledAppGroups? {
        return try {
            val pm = context.packageManager ?: return null
            val apps = pm.getInstalledApplications(PackageManager.MATCH_DISABLED_COMPONENTS)

            val userApps = ArrayList<InstalledAppItem>()
            val systemApps = ArrayList<InstalledAppItem>()

            for (appInfo in apps) {
                val pkg = appInfo.packageName.trim()
                if (pkg.isEmpty()) continue

                val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
                    (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0

                val label = runCatching {
                    appInfo.loadLabel(pm).toString().trim()
                }.getOrNull().takeUnless { it.isNullOrBlank() } ?: pkg

                val item = InstalledAppItem(
                    packageName = pkg,
                    appLabel = label,
                    isSystemApp = isSystem,
                    appIcon = runCatching { appInfo.loadIcon(pm) }.getOrNull()
                )
                if (isSystem) {
                    systemApps.add(item)
                } else {
                    userApps.add(item)
                }
            }

            InstalledAppGroups(
                userApps = sortApps(userApps),
                systemApps = sortApps(systemApps),
                source = AppListSource.LOCAL_PACKAGE_MANAGER,
                generatedAtMillis = System.currentTimeMillis()
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun loadFromFramework(context: Context, forceRefresh: Boolean): InstalledAppGroups {
        return try {
            val snapshot = KaoriosFramework.getInstalledAppsSnapshot(context, forceRefresh)
            val userApps = snapshot.userApps.map {
                InstalledAppItem(
                    packageName = it.packageName,
                    appLabel = it.appLabel.ifBlank { it.packageName },
                    isSystemApp = false,
                    appIcon = null
                )
            }
            val systemApps = snapshot.systemApps.map {
                InstalledAppItem(
                    packageName = it.packageName,
                    appLabel = it.appLabel.ifBlank { it.packageName },
                    isSystemApp = true,
                    appIcon = null
                )
            }

            if (userApps.isEmpty() && systemApps.isEmpty()) {
                InstalledAppGroups(
                    userApps = emptyList(),
                    systemApps = emptyList(),
                    source = AppListSource.EMPTY,
                    generatedAtMillis = 0L
                )
            } else {
                InstalledAppGroups(
                    userApps = sortApps(userApps),
                    systemApps = sortApps(systemApps),
                    source = AppListSource.FRAMEWORK_FALLBACK,
                    generatedAtMillis = snapshot.generatedAtMillis
                )
            }
        } catch (_: Throwable) {
            InstalledAppGroups(
                userApps = emptyList(),
                systemApps = emptyList(),
                source = AppListSource.EMPTY,
                generatedAtMillis = 0L
            )
        }
    }

    private fun sortApps(source: List<InstalledAppItem>): List<InstalledAppItem> {
        return source.sortedWith { left, right ->
            val byLabel = left.appLabel.compareTo(right.appLabel, ignoreCase = true)
            if (byLabel != 0) byLabel
            else left.packageName.compareTo(right.packageName, ignoreCase = true)
        }
    }
}
