package com.kousei.kaorios.system

/** Availability of the configuration API; runtime hook acknowledgements remain separate. */
data class ToolboxBackend(
    val frameworkVersion: String? = null,
    val helperVersion: String? = null,
    val helperActive: Boolean = false,
    val aweYukiIpcActive: Boolean = false,
    val aweYukiHelperVersion: String? = null,
    val aweYukiAvailability: String? = null
) {
    val hasFramework: Boolean get() = !frameworkVersion.isNullOrBlank()
    val hasHelper: Boolean get() = !helperVersion.isNullOrBlank()
    val hasAnyBackend: Boolean get() = hasFramework || helperActive || aweYukiIpcActive

    fun supportsRoute(route: String): Boolean = when (route) {
        "tools_main", "payload", "hides", "diagnostics", "module", "module_control" -> true
        "integrity", "features", "spoofing" -> hasAnyBackend
        else -> false
    }

    companion object {
        fun detect(readFrameworkVersion: () -> String?): ToolboxBackend {
            val version = try {
                readFrameworkVersion()?.trim()?.takeIf { it.isNotEmpty() }
            } catch (_: LinkageError) {
                null
            } catch (_: Exception) {
                null
            }
            return ToolboxBackend(version)
        }

        fun detect(
            readFrameworkVersion: () -> String?,
            readHelperState: () -> Pair<String?, Boolean>
        ): ToolboxBackend {
            val base = detect(readFrameworkVersion)
            val (helperVer, helperOn) = try {
                readHelperState()
            } catch (_: Exception) {
                null to false
            }
            return base.copy(
                helperVersion = helperVer?.trim()?.takeIf { it.isNotEmpty() },
                helperActive = helperOn
            )
        }

        fun detect(
            readFrameworkVersion: () -> String?,
            readHelperState: () -> Pair<String?, Boolean>,
            readAweYukiState: () -> Triple<Boolean, String?, String?>
        ): ToolboxBackend {
            val base = detect(readFrameworkVersion, readHelperState)
            val (ipcActive, ipcVersion, ipcAvailability) = try {
                readAweYukiState()
            } catch (_: Exception) {
                Triple(false, null, null)
            }
            return base.copy(
                aweYukiIpcActive = ipcActive,
                aweYukiHelperVersion = ipcVersion?.trim()?.takeIf { it.isNotEmpty() },
                aweYukiAvailability = ipcAvailability?.trim()?.takeIf { it.isNotEmpty() }
            )
        }
    }
}
