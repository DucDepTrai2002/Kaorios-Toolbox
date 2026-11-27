package com.kousei.kaorios.util

import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

object RootChecker {

    private const val MAX_OUTPUT_CHARS = 1_048_576

    private fun runRoot(command: String): Pair<Int, String>? {
        return try {
            val process = ProcessBuilder("su", "-c", command)
                .redirectErrorStream(true)
                .start()
            val output = StringBuilder()
            var completed = false
            val drainer = thread(start = true, isDaemon = true, name = "KaoriosRootDrain") {
                try {
                    var truncated = false
                    process.inputStream.bufferedReader().use { reader ->
                        val buffer = CharArray(4_096)
                        var previousCr = false
                        while (true) {
                            val count = reader.read(buffer)
                            if (count < 0) break
                            for (index in 0 until count) {
                                val char = buffer[index]
                                if (previousCr && char == '\n') {
                                    previousCr = false
                                    continue
                                }
                                previousCr = char == '\r'
                                if (output.length < MAX_OUTPUT_CHARS) {
                                    output.append(if (previousCr) '\n' else char)
                                } else {
                                    truncated = true
                                }
                            }
                        }
                    }
                    completed = !truncated
                } catch (_: Exception) {
                }
            }
            if (!process.waitFor(15, TimeUnit.SECONDS)) {
                process.destroy()
                if (!process.waitFor(1, TimeUnit.SECONDS)) process.destroyForcibly()
                drainer.join(1_000)
                return null
            }
            drainer.join(1_000)
            if (drainer.isAlive || !completed) return null
            process.exitValue() to output.toString().trim()
        } catch (_: Exception) {
            null
        }
    }

    fun hasRootAccess(): Boolean {
        val result = runRoot("id") ?: return false
        return result.first == 0 && result.second.contains("uid=0")
    }

    fun executeRootCommand(command: String): String? {
        val result = runRoot(command) ?: return null
        return if (result.first == 0) result.second else null
    }
}
