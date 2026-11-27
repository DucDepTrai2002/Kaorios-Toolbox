package com.kousei.kaorios.payload

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.kousei.kaorios.payload.utils.PreferencesUtil

/**
 * Nút "Hủy" trên thông báo foreground Payload Dumper: tương đương icon Clear (prefs + RAF + hủy job + ViewModel).
 */
class PayloadDumperCancelReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val app = context.applicationContext
        PayloadDumperContext.init(app)
        PreferencesUtil(app).apply {
            perfRemove("pathOrUrl")
            perfRemove("url")
        }
        PayloadDumperNotificationBridge.emitClearSessionFromNotification()
    }
}
