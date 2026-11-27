package com.kousei.kaorios.payload.session

import com.kousei.kaorios.payload.CancellationToken
import com.kousei.kaorios.payload.model.Payload
import java.io.Closeable

class PayloadSession(
    val source: PayloadSource,
    var payload: Payload? = null,
) : Closeable {
    val cancellationToken: CancellationToken get() = source.cancellationToken
    override fun close() {
        source.close()
    }
}
