package com.kousei.kaorios.payload

import kotlinx.coroutines.CancellationException
import java.io.Closeable
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

class CancellationToken {
    private val cancelRequested = AtomicBoolean(false)
    private val cancelListeners = CopyOnWriteArrayList<() -> Unit>()

    val isCancelled: Boolean
        get() = cancelRequested.get()

    fun cancel() {
        if (cancelRequested.compareAndSet(false, true)) {
            cancelListeners.forEach { it() }
        }
    }

    fun onCancel(listener: () -> Unit): Closeable {
        cancelListeners.add(listener)
        if (isCancelled) listener()
        return Closeable { cancelListeners.remove(listener) }
    }

    @Throws(CancellationException::class)
    fun throwIfCancelled() {
        if (cancelRequested.get()) {
            throw CancellationException("Payload dumper work cancelled")
        }
    }
}
