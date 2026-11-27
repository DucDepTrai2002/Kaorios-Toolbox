package com.kousei.kaorios.data

import android.content.Context
import com.kousei.kaorios.R

fun Context.keyboxErrorMessage(code: KeyboxFailure.Code): String = getString(when (code) {
    KeyboxFailure.Code.JSON_INSTEAD_OF_XML -> R.string.keybox_error_json
    KeyboxFailure.Code.HTML_INSTEAD_OF_XML -> R.string.keybox_error_html
    KeyboxFailure.Code.EMPTY_RESPONSE -> R.string.keybox_error_empty
    KeyboxFailure.Code.UNKNOWN_RESPONSE -> R.string.keybox_error_unknown
    KeyboxFailure.Code.PARSER_CONFIGURATION -> R.string.keybox_error_parser
    KeyboxFailure.Code.UNSAFE_XML -> R.string.keybox_error_unsafe_xml
    KeyboxFailure.Code.INVALID_CERTIFICATE_COUNT -> R.string.keybox_error_certificate_count
    KeyboxFailure.Code.MALFORMED_XML -> R.string.keybox_error_malformed
    KeyboxFailure.Code.INVALID_ROOT -> R.string.keybox_error_root
    KeyboxFailure.Code.NO_KEYBOX_ENTRIES -> R.string.keybox_error_no_entries
    KeyboxFailure.Code.NO_USABLE_KEYS -> R.string.keybox_error_no_keys
    KeyboxFailure.Code.INCOMPLETE_KEY_ENTRY -> R.string.keybox_error_incomplete_key
    KeyboxFailure.Code.INVALID_KEYBOX_COUNT -> R.string.keybox_error_count
    KeyboxFailure.Code.RESPONSE_TOO_LARGE -> R.string.keybox_error_size
    KeyboxFailure.Code.INCOMPLETE_DOWNLOAD -> R.string.keybox_error_download_incomplete
    KeyboxFailure.Code.INSECURE_REDIRECT -> R.string.keybox_error_https
    KeyboxFailure.Code.HTTP_ERROR -> R.string.keybox_error_http
    KeyboxFailure.Code.STATUS_UNAVAILABLE -> R.string.keybox_error_status
    KeyboxFailure.Code.NETWORK_ERROR -> R.string.keybox_error_network
})

fun Context.toolboxSyncMessage(result: ToolboxSyncResult): String = when (result) {
    is ToolboxSyncResult.Success -> {
        if (result.warnings.isEmpty()) getString(R.string.tile_sync_subtitle_success)
        else {
            val code = KeyboxFailure.Code.entries.firstOrNull { it.name in result.warnings }
            val message = if (code == null) R.string.toolbox_sync_cached_warning else when (result.presentation) {
                ToolboxSyncPresentation.PARTIAL -> R.string.toolbox_sync_partial
                else -> R.string.toolbox_sync_keybox_retained
            }
            getString(message) + (code?.let { "\n" + keyboxErrorMessage(it) } ?: "")
        }
    }
    is ToolboxSyncResult.Failure -> {
        val prefix = "KEYBOX_NO_FALLBACK:"
        if (result.reason?.startsWith(prefix) == true) {
            val code = KeyboxFailure.Code.entries.firstOrNull { it.name == result.reason.removePrefix(prefix) }
            getString(R.string.keybox_download_no_fallback) + (code?.let { "\n" + keyboxErrorMessage(it) } ?: "")
        } else getString(R.string.tile_sync_subtitle_failed)
    }
}
