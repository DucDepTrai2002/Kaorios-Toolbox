package com.kousei.kaorios.payload

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** Thông báo Payload Dumper → UI/ViewModel: hủy giống nút Clear. */
object PayloadDumperNotificationBridge {
    private val _clearSessionRequests = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val clearSessionRequests = _clearSessionRequests.asSharedFlow()

    fun emitClearSessionFromNotification() {
        _clearSessionRequests.tryEmit(Unit)
    }
}
