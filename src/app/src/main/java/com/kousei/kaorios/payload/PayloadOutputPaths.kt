package com.kousei.kaorios.payload

import android.content.Context
import android.os.Environment
import com.kousei.kaorios.R
import com.kousei.kaorios.payload.model.Payload
import com.kousei.kaorios.payload.utils.PreferencesUtil
import java.io.File

object PayloadOutputPaths {

    private val SAFE_COMPONENT = Regex("[A-Za-z0-9._-]{1,128}")

    fun safeComponent(value: String, fallback: String): String {
        val candidate = File(value).name.trim()
        return if (candidate != "." && candidate != ".." && SAFE_COMPONENT.matches(candidate)) {
            candidate
        } else {
            fallback
        }
    }

    /** Thư mục output (trùng với [DumpUtil]). */
    fun outputDirectory(context: Context, payload: Payload): File {
        val appName = context.getString(R.string.app_name)
        val baseName = safeComponent(payload.fileName.removeSuffix(".zip"), "payload")
        val dumpRoot = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val custom = PreferencesUtil(context).perfGet("customFolder")?.let { "$it/$baseName" }
        val dirPath = custom ?: "${dumpRoot.path}/$appName/$baseName"
        return File(dirPath)
    }

    fun imageFile(context: Context, payload: Payload, partitionName: String): File {
        val safePartition = safeComponent(partitionName, "partition")
        return File(outputDirectory(context, payload), "$safePartition.img")
    }
}
