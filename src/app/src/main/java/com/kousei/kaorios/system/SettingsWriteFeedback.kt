package com.kousei.kaorios.system

import android.content.Context
import android.widget.Toast
import com.kousei.kaorios.R

fun Context.toastGlobalWriteResult(
    result: GlobalWriteResult,
    successMsgRes: Int = R.string.fw_apply_ok,
    failMsgRes: Int = R.string.fw_apply_fail,
    partialMsgRes: Int = R.string.fw_apply_partial
) {
    Toast.makeText(
        this,
        getString(when {
            result.isPartial -> partialMsgRes
            result.success -> successMsgRes
            else -> failMsgRes
        }),
        Toast.LENGTH_SHORT
    ).show()
    if (!result.success && result.suggestFallback) {
        Toast.makeText(this, getString(R.string.settings_suggest_enable_fallback), Toast.LENGTH_LONG).show()
    }
}
