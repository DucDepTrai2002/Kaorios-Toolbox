package com.kousei.kaorios.payload

import android.annotation.SuppressLint
import android.content.Context

@SuppressLint("StaticFieldLeak")
object PayloadDumperContext {
    private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun requireContext(): Context = appContext
        ?: error("PayloadDumperContext.init() must be called before use")

}
