package com.kousei.kaorios.data

import java.io.File

internal interface ToolboxDataTransport {
    fun downloadString(url: String): String
    suspend fun downloadFile(url: String, destFile: File, marker: File?, version: String?)
    suspend fun fetchKeyboxStatus(): KeyboxStatus
}
