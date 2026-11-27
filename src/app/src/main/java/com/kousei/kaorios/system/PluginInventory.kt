package com.kousei.kaorios.system

internal enum class PluginModuleState { ABSENT, ENABLED, DISABLED, REMOVING }
internal enum class PluginProbeStatus { READY, UNAVAILABLE, FAILED }

internal data class PluginModule(
    val id: String,
    val state: PluginModuleState,
    val version: String?,
    val pendingState: PluginModuleState,
    val pendingVersion: String?,
    val name: String? = null,
    val author: String? = null,
    val description: String? = null
)

/** Installation metadata only; this does not acknowledge hooks or expose a backend API. */
internal data class PluginInventory(
    val status: PluginProbeStatus,
    val modules: List<PluginModule> = emptyList()
) {
    companion object {
        private val MODULE_ID_REGEX = Regex("^[A-Za-z0-9][A-Za-z0-9._-]*$")

        fun isValidModuleId(id: String): Boolean {
            if (id.isEmpty()) return false
            if (id == "." || id == "..") return false
            return MODULE_ID_REGEX.matches(id)
        }

        fun parse(output: String?): PluginInventory {
            if (output == null) return PluginInventory(PluginProbeStatus.UNAVAILABLE)
            val lines = output.trim().lines()
            if (lines.firstOrNull() != "KAORIOS_PLUGINS_V1" || lines.lastOrNull() != "END") {
                return PluginInventory(PluginProbeStatus.FAILED)
            }
            val contentLines = lines.subList(1, lines.lastIndex)
            val seenIds = mutableSetOf<String>()
            val modules = mutableListOf<PluginModule>()

            for (line in contentLines) {
                val fields = line.split('|')
                if (fields.size != 8) return PluginInventory(PluginProbeStatus.FAILED)
                val id = fields[0]
                if (!isValidModuleId(id) || !seenIds.add(id)) {
                    return PluginInventory(PluginProbeStatus.FAILED)
                }
                val state = PluginModuleState.entries.find { it.name == fields[1] }
                    ?: return PluginInventory(PluginProbeStatus.FAILED)
                val pending = PluginModuleState.entries.find { it.name == fields[3] }
                    ?: return PluginInventory(PluginProbeStatus.FAILED)
                val version = fields[2].trim().take(80).takeIf { it.isNotEmpty() }
                val pendingVersion = fields[4].trim().take(80).takeIf { it.isNotEmpty() }
                val name = fields.getOrNull(5)?.trim()?.take(100)?.takeIf { it.isNotEmpty() }
                val author = fields.getOrNull(6)?.trim()?.take(100)?.takeIf { it.isNotEmpty() }
                val description = fields.getOrNull(7)?.trim()?.take(500)?.takeIf { it.isNotEmpty() }

                modules.add(
                    PluginModule(
                        id = id,
                        state = state,
                        version = version,
                        pendingState = pending,
                        pendingVersion = pendingVersion,
                        name = name,
                        author = author,
                        description = description
                    )
                )
            }
            return PluginInventory(PluginProbeStatus.READY, modules)
        }

        val probeCommand = """
            [ "${'$'}(id -u)" = 0 ] || exit 1
            [ -r /data/adb ] && [ -x /data/adb ] || exit 1
            if [ -e /data/adb/modules ] && { [ ! -d /data/adb/modules ] || [ -L /data/adb/modules ] || [ ! -r /data/adb/modules ] || [ ! -x /data/adb/modules ]; }; then
                exit 1
            fi
            if [ -e /data/adb/modules_update ] && { [ ! -d /data/adb/modules_update ] || [ -L /data/adb/modules_update ] || [ ! -r /data/adb/modules_update ] || [ ! -x /data/adb/modules_update ]; }; then
                exit 1
            fi
            printf 'KAORIOS_PLUGINS_V1\n'
            seen=""
            for base in /data/adb/modules /data/adb/modules_update; do
                [ -d "${'$'}base" ] && [ ! -L "${'$'}base" ] || continue
                for mod_path in "${'$'}base"/*; do
                    [ -d "${'$'}mod_path" ] && [ ! -L "${'$'}mod_path" ] || continue
                    mod_id="${'$'}{mod_path##*/}"
                    case "${'$'}mod_id" in
                        ''|'.'|'..') continue ;;
                        [!A-Za-z0-9]*) continue ;;
                        *[!A-Za-z0-9._-]*) continue ;;
                    esac
                    case " ${'$'}seen " in
                        *" ${'$'}mod_id "*) continue ;;
                    esac
                    seen="${'$'}seen ${'$'}mod_id"

                    current=ABSENT
                    pending=ABSENT
                    version=
                    pending_version=
                    mod_name=
                    mod_author=
                    mod_desc=

                    for scan_base in /data/adb/modules /data/adb/modules_update; do
                        dir="${'$'}scan_base/${'$'}mod_id"
                        s=ABSENT
                        v=
                        if [ -d "${'$'}dir" ] && [ ! -L "${'$'}dir" ]; then
                            prop="${'$'}dir/module.prop"
                            if [ -e "${'$'}prop" ]; then
                                if [ ! -f "${'$'}prop" ] || [ -L "${'$'}prop" ] || [ ! -r "${'$'}prop" ]; then
                                    exit 1
                                fi
                                s=ENABLED
                                [ -f "${'$'}dir/disable" ] && [ ! -L "${'$'}dir/disable" ] && s=DISABLED
                                [ -f "${'$'}dir/remove" ] && [ ! -L "${'$'}dir/remove" ] && s=REMOVING
                                v=${'$'}(sed -n 's/^version=//p' "${'$'}prop" | head -n 1 | tr '\r\n|' '   ' | cut -c 1-80)
                                if [ -z "${'$'}mod_name" ]; then
                                    mod_name=${'$'}(sed -n 's/^name=//p' "${'$'}prop" | head -n 1 | tr '\r\n|' '   ' | cut -c 1-100)
                                fi
                                if [ -z "${'$'}mod_author" ]; then
                                    mod_author=${'$'}(sed -n 's/^author=//p' "${'$'}prop" | head -n 1 | tr '\r\n|' '   ' | cut -c 1-100)
                                fi
                                if [ -z "${'$'}mod_desc" ]; then
                                    mod_desc=${'$'}(sed -n 's/^description=//p' "${'$'}prop" | head -n 1 | tr '\r\n|' '   ' | cut -c 1-500)
                                fi
                            fi
                        fi
                        if [ "${'$'}scan_base" = /data/adb/modules ]; then
                            current=${'$'}s
                            version=${'$'}v
                        else
                            pending=${'$'}s
                            pending_version=${'$'}v
                        fi
                    done

                    if [ "${'$'}current" != "ABSENT" ] || [ "${'$'}pending" != "ABSENT" ]; then
                        printf '%s|%s|%s|%s|%s|%s|%s|%s\n' "${'$'}mod_id" "${'$'}current" "${'$'}version" "${'$'}pending" "${'$'}pending_version" "${'$'}mod_name" "${'$'}mod_author" "${'$'}mod_desc"
                    fi
                done
            done
            printf 'END\n'
        """.trimIndent()
    }
}
