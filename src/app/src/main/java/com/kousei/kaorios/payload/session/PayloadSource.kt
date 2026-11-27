package com.kousei.kaorios.payload.session

import com.kousei.kaorios.payload.CancellationToken
import com.kousei.kaorios.payload.utils.HttpRangeResponse
import com.kousei.kaorios.payload.utils.HttpUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.Closeable
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import kotlin.coroutines.coroutineContext

interface PayloadSource : Closeable {
    val fileName: String
    val length: Long
    val position: Long
    val cancellationToken: CancellationToken

    suspend fun seek(bytePosition: Long)
    suspend fun read(buffer: ByteArray, offset: Int = 0, length: Int = buffer.size): Int
    suspend fun readFully(buffer: ByteArray) {
        var total = 0
        while (total < buffer.size) {
            val r = read(buffer, total, buffer.size - total)
            if (r == -1) {
                throw EOFException("Unexpected EOF while reading ${buffer.size} bytes at $position")
            }
            total += r
        }
    }
}

class LocalPayloadSource(
    val file: File,
    override val cancellationToken: CancellationToken = CancellationToken()
) : PayloadSource {
    private val raf = RandomAccessFile(file, "r")
    override val fileName: String = file.name
    override val length: Long get() = raf.length()
    override val position: Long get() = raf.filePointer

    override suspend fun seek(bytePosition: Long) = withContext(Dispatchers.IO) {
        coroutineContext.ensureActive()
        cancellationToken.throwIfCancelled()
        if (bytePosition < 0 || bytePosition > raf.length()) {
            throw IllegalArgumentException("Invalid seek position: $bytePosition")
        }
        raf.seek(bytePosition)
    }

    override suspend fun read(buffer: ByteArray, offset: Int, length: Int): Int = withContext(Dispatchers.IO) {
        coroutineContext.ensureActive()
        cancellationToken.throwIfCancelled()
        raf.read(buffer, offset, length)
    }

    override fun close() {
        try {
            raf.close()
        } catch (_: Exception) {
        }
    }
}

class HttpPayloadSource(
    val url: String,
    private val client: OkHttpClient = HttpUtil.client,
    override val cancellationToken: CancellationToken = CancellationToken()
) : PayloadSource {
    override var fileName: String = "payload.bin"
        private set
    override var length: Long = 0L
        private set
    override var position: Long = 0L
        private set

    @OptIn(kotlinx.coroutines.InternalCoroutinesApi::class)
    private suspend fun <T> execute(request: Request, block: (Response) -> T): T {
        val call = client.newCall(request)
        val listener = cancellationToken.onCancel { call.cancel() }
        val completion = coroutineContext.job.invokeOnCompletion(onCancelling = true, invokeImmediately = true) { cause ->
            if (cause != null) call.cancel()
        }
        try {
            cancellationToken.throwIfCancelled()
            return call.execute().use(block)
        } catch (e: IOException) {
            cancellationToken.throwIfCancelled()
            coroutineContext.ensureActive()
            throw e
        } finally {
            listener.close()
            completion.dispose()
        }
    }

    suspend fun connect() = withContext(Dispatchers.IO) {
        coroutineContext.ensureActive()
        cancellationToken.throwIfCancelled()
        position = 0
        val request = Request.Builder()
            .url(url)
            .header("Range", "bytes=0-0")
            .build()
        execute(request) { response ->
            if (response.code != 206) throw IOException("Server ignored HTTP range request: ${response.code}")
            fileName = HttpUtil.getFileNameFromHeaders(response.headers, url)
            val rangeHeader = response.header("Content-Range")
            length = HttpRangeResponse.validate(response.code, rangeHeader, 0, 0, -1)
            if (length <= 0) {
                throw IOException("Server did not return valid Content-Length")
            }
        }
    }

    override suspend fun seek(bytePosition: Long) = withContext(Dispatchers.IO) {
        coroutineContext.ensureActive()
        cancellationToken.throwIfCancelled()
        if (bytePosition in 0..length) {
            position = bytePosition
        } else {
            throw IllegalArgumentException("Invalid seek position: $bytePosition")
        }
    }

    override suspend fun read(buffer: ByteArray, offset: Int, length: Int): Int = withContext(Dispatchers.IO) {
        coroutineContext.ensureActive()
        cancellationToken.throwIfCancelled()
        if (position >= this@HttpPayloadSource.length) return@withContext -1
        val end = Math.min(position + length - 1, this@HttpPayloadSource.length - 1)
        val expectedBytes = (end - position + 1).toInt()
        val request = Request.Builder()
            .url(url)
            .header("Range", "bytes=$position-$end")
            .build()
        execute(request) { response ->
            val rangeHeader = response.header("Content-Range")
            HttpRangeResponse.validate(response.code, rangeHeader, position, end, this@HttpPayloadSource.length)
            val stream = response.body?.byteStream() ?: throw IOException("Empty response body")
            val bytes = ByteArray(expectedBytes)
            HttpRangeResponse.readFully(stream, bytes) {
                cancellationToken.throwIfCancelled()
            }
            System.arraycopy(bytes, 0, buffer, offset, bytes.size)
            position += bytes.size
            bytes.size
        }
    }

    override fun close() {
    }
}
