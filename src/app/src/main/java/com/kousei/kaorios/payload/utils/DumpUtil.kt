package com.kousei.kaorios.payload.utils

import android.widget.Toast
import com.kousei.kaorios.R
import com.kousei.kaorios.payload.PayloadDumperContext
import com.kousei.kaorios.payload.PayloadDumperForegroundService
import com.kousei.kaorios.payload.PayloadOutputPaths
import com.kousei.kaorios.payload.model.Payload
import com.kousei.kaorios.payload.session.PayloadSource
import kotlinx.coroutines.CancellationException

class DumpUtil {

    suspend fun dump(
        partitionName: String,
        payload: Payload,
        onProgressUpdate: (Long) -> Unit,
        onFailure: (Boolean) -> Unit,
        source: PayloadSource,
    ) {
        val context = PayloadDumperContext.requireContext()

        if (!PayloadUtil.isValidPartitionName(partitionName)) {
            Toast.makeText(context, "Invalid partition name: $partitionName", Toast.LENGTH_SHORT).show()
            onFailure(false)
            return
        }

        val targetPartition = payload.deltaArchiveManifest.partitionsList
            ?.firstOrNull { it.partitionName == partitionName }
        if (targetPartition == null) {
            Toast.makeText(context, "Partition $partitionName not found in payload", Toast.LENGTH_SHORT).show()
            onFailure(false)
            return
        }

        Toast.makeText(
            context,
            context.getString(R.string.payload_start_dump_message),
            Toast.LENGTH_SHORT
        ).show()

        val outputDir = PayloadOutputPaths.outputDirectory(context, payload)
        val dumpPath = outputDir.path

        val partitionSize = targetPartition.newPartitionInfo?.size ?: 1L

        PayloadDumperForegroundService.acquire(context)
        try {
            PayloadDumperForegroundService.updateProgressNotification(
                context,
                indeterminate = false,
                title = context.getString(R.string.payload_dumper),
                text = context.getString(R.string.payload_notification_dumping, partitionName),
                progress = 0,
                max = 100
            )

            kotlin.runCatching {
                PayloadUtil.extractPartition(
                    targetPartition,
                    source,
                    outputDir.path,
                    payload,
                    onProgressUpdate = { pos ->
                        onProgressUpdate(pos)
                        val p = ((pos.coerceAtMost(partitionSize)) * 100 / partitionSize.coerceAtLeast(1)).toInt().coerceIn(0, 100)
                        PayloadDumperForegroundService.updateProgressNotification(
                            context,
                            indeterminate = false,
                            title = context.getString(R.string.payload_dumper),
                            text = context.getString(R.string.payload_notification_dumping, partitionName),
                            progress = p,
                            max = 100
                        )
                    }
                )
            }.onSuccess {
                Toast.makeText(
                    context,
                    context.getString(
                        R.string.payload_dump_success_message,
                        dumpPath
                    ),
                    Toast.LENGTH_SHORT
                ).show()
                PayloadDumperForegroundService.updateProgressNotification(
                    context,
                    indeterminate = false,
                    title = context.getString(R.string.payload_dumper),
                    text = context.getString(R.string.payload_dump_success_message, dumpPath),
                    progress = 100,
                    max = 100
                )
            }.onFailure { error ->
                if (error is CancellationException) throw error
                Toast.makeText(
                    context,
                    error.message,
                    Toast.LENGTH_SHORT
                ).show()
                onFailure(false)
            }
        } finally {
            PayloadDumperForegroundService.release(context)
        }
    }
}
