package com.kousei.kaorios.payload.utils

import android.widget.Toast
import com.kousei.kaorios.R
import com.kousei.kaorios.payload.PayloadDumperContext
import com.kousei.kaorios.payload.PayloadDumperForegroundService
import com.kousei.kaorios.payload.model.Payload
import com.kousei.kaorios.payload.session.HttpPayloadSource
import com.kousei.kaorios.payload.session.LocalPayloadSource
import com.kousei.kaorios.payload.session.PayloadSession
import com.kousei.kaorios.payload.utils.MiscUtil.isReadable
import com.kousei.kaorios.payload.utils.MiscUtil.isValidUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class ParseUtil {
    lateinit var payload: Payload

    suspend fun parse(pathOrUrl: String, onSuccess: (Payload) -> Unit) {
        parseSession(pathOrUrl) { session ->
            session.payload?.let { onSuccess(it) }
        }
    }

    suspend fun parseSession(pathOrUrl: String, onSessionSuccess: (PayloadSession) -> Unit) {
        val context = PayloadDumperContext.requireContext()
        if (pathOrUrl.isNotBlank() && pathOrUrl.isValidUrl()) {
            handleParsingSession(context, pathOrUrl, onSessionSuccess) {
                val httpSource = HttpPayloadSource(pathOrUrl)
                try {
                    httpSource.connect()
                    val payloadOffset = PayloadUtil.getPayloadOffsetFromSource(httpSource)
                    val p = PayloadUtil.initPayloadFromSource(httpSource, payloadOffset)
                    PayloadSession(httpSource, p)
                } catch (t: Throwable) {
                    httpSource.close()
                    throw t
                }
            }
        } else if (pathOrUrl.isReadable()) {
            handleParsingSession(context, pathOrUrl, onSessionSuccess) {
                val file = File(pathOrUrl)
                val localSource = LocalPayloadSource(file)
                try {
                    val payloadOffset = PayloadUtil.getPayloadOffsetFromSource(localSource)
                    val p = PayloadUtil.initPayloadFromSource(localSource, payloadOffset)
                    PayloadSession(localSource, p)
                } catch (t: Throwable) {
                    localSource.close()
                    throw t
                }
            }
        } else {
            showToast(context, context.getString(R.string.payload_url_error))
        }
    }

    private suspend fun handleParsingSession(
        context: android.content.Context,
        pathOrUrl: String,
        onSuccess: (PayloadSession) -> Unit,
        parseLogic: suspend () -> PayloadSession
    ) {
        showToast(context, context.getString(R.string.payload_parse_message))
        PayloadDumperForegroundService.acquire(context)
        try {
            PayloadDumperForegroundService.updateProgressNotification(
                context,
                indeterminate = true,
                title = context.getString(R.string.payload_dumper),
                text = context.getString(R.string.payload_notification_parsing, pathOrUrl.takeLast(40))
            )

            val session = withContext(Dispatchers.IO) {
                parseLogic()
            }
            session.payload?.let { payload = it }
            showToast(context, context.getString(R.string.payload_parse_success))
            onSuccess(session)
        } catch (_: CancellationException) {
            showToast(context, context.getString(R.string.cancel))
        } catch (e: Exception) {
            showToast(context, context.getString(R.string.payload_url_error) + ": ${e.message}")
        } finally {
            PayloadDumperForegroundService.release(context)
        }
    }

    private fun showToast(context: android.content.Context, message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }
}
