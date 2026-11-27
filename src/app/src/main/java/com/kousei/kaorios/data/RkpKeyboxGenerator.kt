package com.kousei.kaorios.data

import android.content.Context
import com.kousei.kaorios.system.SystemManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

sealed interface RkpGenerationEvent {
    data class Status(val message: String) : RkpGenerationEvent
    data class Log(val line: String) : RkpGenerationEvent
    data class Success(val keyboxXml: String, val summary: KeyboxSummaryResult) : RkpGenerationEvent
    data class Failure(val error: String, val fullLog: String) : RkpGenerationEvent
}

object RkpKeyboxGenerator {

    private const val RKP_TMP_DIR = "/data/local/tmp/kaorios_rkp"
    private const val RKP_JAR_NAME = "rkporacle.jar"
    private const val TIMEOUT_SECONDS = 150L

    private val RKPD_APEX_CANDIDATES = listOf(
        "/apex/com.android.rkpd/priv-app/RKPD/RKPD.apk",
        "/apex/com.android.rkpd/priv-app/RKPD/RKPDGoogle.apk",
        "/apex/com.android.rkpd/priv-app/RKPDGoogle/RKPDGoogle.apk",
        "/apex/com.android.rkpd/priv-app/com.google.android.rkpd/com.google.android.rkpd.apk",
        "/apex/com.android.rkpd/priv-app/com.android.rkpd/com.android.rkpd.apk",
        "/system/priv-app/RKPD/RKPD.apk",
        "/system/priv-app/RKPDGoogle/RKPDGoogle.apk"
    )

    suspend fun checkPrerequisites(systemManager: SystemManager): Result<Unit> = withContext(Dispatchers.IO) {
        if (!systemManager.checkRootAccess()) {
            return@withContext Result.failure(IllegalStateException("ROOT_NOT_AVAILABLE"))
        }

        val halCheckCmd = "service check android.hardware.security.keymint.IRemotelyProvisionedComponent/default >/dev/null 2>&1 || ls /dev/smcinvoke >/dev/null 2>&1"
        val halOk = systemManager.runSuSuccess(halCheckCmd)
        if (!halOk) {
            return@withContext Result.failure(IllegalStateException("HAL_UNAVAILABLE"))
        }

        Result.success(Unit)
    }

    suspend fun resolveRkpdApkPath(systemManager: SystemManager): String? = withContext(Dispatchers.IO) {
        val checkKnownCmd = RKPD_APEX_CANDIDATES.joinToString(" || ") {
            "[ -f $it ] && echo $it"
        }
        val directResult = systemManager.runSuSilent(checkKnownCmd)?.lines()?.firstOrNull { it.isNotBlank() }
        if (!directResult.isNullOrBlank()) {
            return@withContext directResult.trim()
        }

        val apexFindCmd = "for d in /apex/com.android.rkpd/priv-app/*/; do [ -f \"\$d/rkpdapp.apk\" ] && echo \"\$d/rkpdapp.apk\" && break; done"
        val loopResult = systemManager.runSuSilent(apexFindCmd)?.lines()?.firstOrNull { it.isNotBlank() }
        if (!loopResult.isNullOrBlank()) {
            return@withContext loopResult.trim()
        }

        val deepFindCmd = "find /apex/com.android.rkpd -name '*.apk' 2>/dev/null | head -1"
        val findResult = systemManager.runSuSilent(deepFindCmd)?.lines()?.firstOrNull { it.isNotBlank() }
        if (!findResult.isNullOrBlank()) {
            return@withContext findResult.trim()
        }

        val pmPathCmd = "pm path com.google.android.rkpd 2>/dev/null || pm path com.android.rkpd 2>/dev/null"
        val pmResult = systemManager.runSuSilent(pmPathCmd)?.lines()?.firstOrNull { it.startsWith("package:") }
        if (!pmResult.isNullOrBlank()) {
            return@withContext pmResult.removePrefix("package:").trim()
        }

        null
    }

    private suspend fun stageJarAsset(context: Context, systemManager: SystemManager): Boolean = withContext(Dispatchers.IO) {
        try {
            val localCacheFile = File(context.cacheDir, RKP_JAR_NAME)
            val assetPath = "rkp/$RKP_JAR_NAME"
            context.assets.open(assetPath).use { input ->
                FileOutputStream(localCacheFile).use { output ->
                    input.copyTo(output)
                }
            }

            val remoteJar = "$RKP_TMP_DIR/$RKP_JAR_NAME"
            val stageCmd = """
                mkdir -p $RKP_TMP_DIR || exit 1
                chmod 755 $RKP_TMP_DIR || exit 1
                cat ${systemManager.shellSingleQuote(localCacheFile.absolutePath)} > $remoteJar || exit 1
                chmod 644 $remoteJar || exit 1
            """.trimIndent()

            val success = systemManager.runSuSuccess(stageCmd)
            localCacheFile.delete()
            success
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun cleanup(systemManager: SystemManager) = withContext(Dispatchers.IO) {
        try {
            systemManager.runSuSuccess("rm -rf $RKP_TMP_DIR")
        } catch (_: Throwable) {
        }
    }

    fun generateKeybox(
        context: Context,
        systemManager: SystemManager
    ): Flow<RkpGenerationEvent> = flow {
        emit(RkpGenerationEvent.Status("CHECKING_ROOT"))
        val prereq = checkPrerequisites(systemManager)
        if (prereq.isFailure) {
            val err = prereq.exceptionOrNull()?.message ?: "PREREQUISITES_FAILED"
            emit(RkpGenerationEvent.Failure(err, "Prerequisites check failed: $err"))
            return@flow
        }

        emit(RkpGenerationEvent.Status("LOCATING_RKPD"))
        val rkpdPath = resolveRkpdApkPath(systemManager)
        if (rkpdPath.isNullOrBlank()) {
            emit(RkpGenerationEvent.Failure("RKPD_NOT_FOUND", "rkpdapp.apk not found in /apex or system"))
            return@flow
        }
        emit(RkpGenerationEvent.Log("Found RKPD: $rkpdPath"))

        emit(RkpGenerationEvent.Status("STAGING_ASSETS"))
        val staged = stageJarAsset(context, systemManager)
        if (!staged) {
            emit(RkpGenerationEvent.Failure("STAGE_FAILED", "Failed to stage $RKP_JAR_NAME to $RKP_TMP_DIR"))
            return@flow
        }

        val outDir = "$RKP_TMP_DIR/out"
        val jarPath = "$RKP_TMP_DIR/$RKP_JAR_NAME"
        val runScript = """
            mkdir -p $outDir || exit 1
            rm -f $outDir/timeout.marker $outDir/keybox.xml
            CLASSPATH=${systemManager.shellSingleQuote("$jarPath:$rkpdPath")} app_process /system/bin rkp.RkpOracle $outDir &
            rkp_pid=${'$'}!
            elapsed=0
            while kill -0 "${'$'}rkp_pid" 2>/dev/null; do
                if grep -q "</AndroidAttestation>" "$outDir/keybox.xml" 2>/dev/null; then
                    kill -9 "${'$'}rkp_pid" 2>/dev/null
                    wait "${'$'}rkp_pid" 2>/dev/null
                    exit 0
                fi
                if [ "${'$'}elapsed" -ge $TIMEOUT_SECONDS ]; then
                    : > $outDir/timeout.marker
                    kill -9 "${'$'}rkp_pid" 2>/dev/null
                    wait "${'$'}rkp_pid" 2>/dev/null
                    echo KAORIOS_RKP_TIMEOUT
                    exit 124
                fi
                sleep 1
                elapsed=${'$'}((elapsed + 1))
            done
            wait "${'$'}rkp_pid"
            rkp_status=${'$'}?
            if grep -q "</AndroidAttestation>" "$outDir/keybox.xml" 2>/dev/null; then
                exit 0
            fi
            exit "${'$'}rkp_status"
        """.trimIndent()

        emit(RkpGenerationEvent.Status("GENERATING"))
        val logBuffer = StringBuilder()
        var process: Process? = null

        try {
            val pb = ProcessBuilder("su", "-c", runScript)
            pb.redirectErrorStream(true)
            val proc = pb.start()
            process = proc

            val reader = BufferedReader(InputStreamReader(proc.inputStream, Charsets.UTF_8))
            var line: String?
            while (reader.readLine().also { line = it } != null) {
                val currentLine = line ?: break
                logBuffer.append(currentLine).append("\n")
                if (currentLine != "KAORIOS_RKP_TIMEOUT") {
                    emit(RkpGenerationEvent.Log(currentLine))
                }
            }

            val completed = proc.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            if (!completed) {
                proc.destroyForcibly()
                emit(RkpGenerationEvent.Failure("TIMEOUT", "Generation timed out after $TIMEOUT_SECONDS seconds.\n$logBuffer"))
                return@flow
            }

            val exitCode = proc.exitValue()
            if (exitCode != 0) {
                val fullLog = logBuffer.toString()
                if (fullLog.contains("KAORIOS_RKP_TIMEOUT")) {
                    emit(RkpGenerationEvent.Failure("TIMEOUT", "Generation timed out after $TIMEOUT_SECONDS seconds.\n$fullLog"))
                    return@flow
                }
                val friendlyError = when {
                    fullLog.contains("-40") || fullLog.contains("CSR_V2") -> "HAL_REJECTED_CSR_V2"
                    fullLog.contains("UnknownHostException") || fullLog.contains("ConnectException") || fullLog.contains("timed out") -> "NETWORK_ERROR"
                    fullLog.contains("IRemotelyProvisionedComponent") -> "HAL_SERVICE_UNAVAILABLE"
                    else -> "EXECUTION_FAILED"
                }
                emit(RkpGenerationEvent.Failure(friendlyError, fullLog))
                return@flow
            }

            emit(RkpGenerationEvent.Status("HARVESTING"))
            val keyboxXmlPath = "$outDir/keybox.xml"
            val readXmlCmd = "cat $keyboxXmlPath 2>/dev/null"
            val rawXml = systemManager.runSuSilent(readXmlCmd)

            if (rawXml.isNullOrBlank() || !rawXml.contains("<AndroidAttestation>")) {
                emit(RkpGenerationEvent.Failure("OUTPUT_MISSING", "Generated keybox.xml not found or empty.\n$logBuffer"))
                return@flow
            }

            val cleaned = try {
                FrameworkSettingsHelper.cleanAndValidateKeybox(rawXml)
            } catch (e: KeyboxFailure) {
                emit(RkpGenerationEvent.Failure("VALIDATION_FAILED", "Keybox validation failed: ${e.code}\n$logBuffer"))
                return@flow
            }

            val summary = FrameworkSettingsHelper.summarizeKeyboxXml(cleaned)
            emit(RkpGenerationEvent.Success(cleaned, summary))

        } catch (e: CancellationException) {
            process?.destroyForcibly()
            throw e
        } catch (e: Throwable) {
            emit(RkpGenerationEvent.Failure("UNEXPECTED_ERROR", "${e.message}\n$logBuffer"))
        } finally {
            cleanup(systemManager)
        }
    }.flowOn(Dispatchers.IO)
}
