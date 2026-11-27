package com.kousei.kaorios.data

import com.kousei.kaorios.nativebridge.NativeToolbox
import java.time.LocalDate
import java.time.format.DateTimeFormatter

object SecurityPatchFormatter {

    private val basicIso = DateTimeFormatter.BASIC_ISO_DATE

    /** Exact mirror of the native `format_security_patch` gate so JVM and device agree. */
    private fun validDate(value: String): Boolean {
        if (value.length != 8 || !value.all { it in '0'..'9' }) return false
        val year = value.substring(0, 4).toIntOrNull() ?: 0
        val month = value.substring(4, 6).toIntOrNull() ?: 0
        val day = value.substring(6, 8).toIntOrNull() ?: 0
        if (year <= 0 || month !in 1..12 || day < 1) return false
        val leap = year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)
        val maxDay = when (month) {
            2 -> if (leap) 29 else 28
            4, 6, 9, 11 -> 30
            else -> 31
        }
        return day <= maxDay
    }

    private fun String.trimNativeWhitespace(): String =
        trim { it.code in 0x09..0x0D || it == ' ' }

    private fun firstNonBlankLine(value: String): String =
        value
            .split('\r', '\n')
            .map { it.trimNativeWhitespace() }
            .firstOrNull { it.isNotEmpty() }
            .orEmpty()

    /** Mirror of the native pipeline without the 8-digit cap, for mode-1 coercion. */
    private fun nativeFormat(source: String, mode: Int): String {
        val sourceStr = if (mode == 0 || mode == 3) source else firstNonBlankLine(source)
        var compact = sourceStr.filter { it in '0'..'9' }.take(8)
        if (mode == 1) {
            if (compact.length == 8 && !validDate(compact)) compact = compact.dropLast(1)
        } else if (compact.length != 8 || !validDate(compact)) {
            compact = ""
        }
        return compact
    }

    /** Ví dụ: 20260324 */
    fun todayYyyyMmDd(): String = LocalDate.now().format(basicIso)

    /**
     * Từ trường PIF (có thể có dấu gạch) → chỉ giữ chữ số, 8 ký tự yyyyMMdd hợp lệ hoặc null.
     */
    fun compactFromPifSecurityPatchField(raw: String?): String? {
        if (raw == null) return null
        return try {
            NativeToolbox.formatSecurityPatch(raw, 0).ifEmpty { null }
        } catch (_: UnsatisfiedLinkError) {
            nativeFormat(raw, 0).ifEmpty { null }
        }
    }

    /**
     * Chỉ chữ số [0-9], tối đa 8 ký tự (nhập tay / dán); bỏ mọi ký tự đặc biệt.
     * Nếu đủ 8 số mà không phải ngày hợp lệ thì bỏ chữ số cuối đúng một lần.
     */
    fun coerceSecurityPatchInput(raw: String): String {
        return try {
            NativeToolbox.formatSecurityPatch(raw, 1)
        } catch (_: UnsatisfiedLinkError) {
            nativeFormat(raw, 1)
        }
    }

    /**
     * Chuẩn hóa để ghi Global: **chỉ** 8 chữ số yyyyMMdd hợp lệ, không ký tự khác; không hợp lệ → rỗng.
     */
    fun toDigitsOnlyYyyyMmDdOrEmpty(raw: String): String {
        return try {
            NativeToolbox.formatSecurityPatch(raw, 2)
        } catch (_: UnsatisfiedLinkError) {
            nativeFormat(raw, 2)
        }
    }

    /**
     * Đọc từ Global: chỉ trả về yyyyMMdd (8 số) nếu hợp lệ; không thì rỗng.
     */
    fun globalStoredToCompactEight(raw: String?): String {
        if (raw == null) return ""
        return try {
            NativeToolbox.formatSecurityPatch(raw, 3)
        } catch (_: UnsatisfiedLinkError) {
            nativeFormat(raw, 3)
        }
    }
}
