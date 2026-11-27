package com.kousei.kaorios.payload.utils

import chromeos_update_engine.UpdateMetadata
import com.kousei.kaorios.payload.model.PartitionInfo
import com.kousei.kaorios.payload.model.Payload
import com.kousei.kaorios.payload.model.PayloadHeader
import com.kousei.kaorios.payload.utils.MiscUtil.toBufferedInputStream
import com.kousei.kaorios.payload.utils.MiscUtil.toHexString
import com.kousei.kaorios.payload.utils.MiscUtil.toInt
import com.kousei.kaorios.payload.utils.MiscUtil.toLong
import com.kousei.kaorios.payload.utils.ZipFileUtil.locateCentralDirectory
import com.kousei.kaorios.payload.utils.ZipFileUtil.locateLocalFileHeader
import com.kousei.kaorios.payload.utils.ZipFileUtil.locateLocalFileOffset
import com.kousei.kaorios.payload.CancellationToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import java.io.BufferedInputStream
import java.io.InputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

object PayloadUtil {

    private const val MAGIC_VALUE = "CrAU"
    private const val FORMAT_VERSION = 2L
    private const val MAX_MANIFEST_BYTES = 64L * 1024L * 1024L
    private const val MAX_METADATA_SIGNATURE_BYTES = 4L * 1024L * 1024L
    private const val MAX_CENTRAL_DIRECTORY_BYTES = 64L * 1024L * 1024L
    private const val ZIP_TAIL_MAX_BYTES = 65_557L
    private val SAFE_PARTITION_NAME = Regex("[A-Za-z0-9._-]{1,128}")

    fun isValidPartitionName(value: String?): Boolean {
        return value != null && safePartitionName(value).isNotEmpty()
    }

    private fun safePartitionName(value: String): String {
        return if (value != "." && value != ".." && SAFE_PARTITION_NAME.matches(value)) {
            value
        } else {
            ""
        }
    }

    private fun checkedSize(value: Long, max: Long, remaining: Long, label: String): Int {
        if (value < 0 || value > max || value > Int.MAX_VALUE || value > remaining) {
            throw IOException("Invalid $label size: $value")
        }
        return value.toInt()
    }

    suspend fun initPayloadFromSource(
        source: com.kousei.kaorios.payload.session.PayloadSource,
        payloadOffset: Long
    ): Payload {
        source.seek(payloadOffset)
        val magicBytes = ByteArray(4)
        source.readFully(magicBytes)
        if (String(magicBytes, StandardCharsets.UTF_8) != MAGIC_VALUE) {
            throw IOException("Invalid magic value")
        }

        val formatBytes = ByteArray(8)
        source.readFully(formatBytes)
        val fileFormatVersion = formatBytes.toLong()
        if (fileFormatVersion != FORMAT_VERSION) {
            throw IOException("Unsupported file format version: $fileFormatVersion")
        }

        val manifestSizeBytes = ByteArray(8)
        source.readFully(manifestSizeBytes)
        val manifestSize = manifestSizeBytes.toLong()

        val signatureSizeBytes = ByteArray(4)
        source.readFully(signatureSizeBytes)
        val metadataSignatureSize = signatureSizeBytes.toInt()

        val remainingAfterHeader = source.length - source.position
        val manifestLength = checkedSize(
            manifestSize, MAX_MANIFEST_BYTES, remainingAfterHeader, "manifest"
        )
        val signatureLength = checkedSize(
            metadataSignatureSize.toLong(),
            MAX_METADATA_SIGNATURE_BYTES,
            remainingAfterHeader - manifestLength,
            "metadata signature"
        )

        val manifest = ByteArray(manifestLength)
        source.readFully(manifest)

        val metadataSignatureMessage = ByteArray(signatureLength)
        source.readFully(metadataSignatureMessage)

        val deltaArchiveManifest = UpdateMetadata.DeltaArchiveManifest.parseFrom(manifest)
        val dataOffset: Long = source.position
        val payloadHeader = PayloadHeader(fileFormatVersion, manifestSize, metadataSignatureSize)
        return Payload(
            source.fileName,
            payloadHeader,
            deltaArchiveManifest,
            dataOffset,
            deltaArchiveManifest.blockSize,
            source.length,
            source is com.kousei.kaorios.payload.session.LocalPayloadSource
        )
    }

    fun getPartitionInfoList(payload: Payload): List<PartitionInfo> {
        return payload.deltaArchiveManifest.partitionsList.map {
            val operations = it.operationsList
            val compressedSize = if (operations.isEmpty()) {
                0L
            } else {
                val first = operations.first()
                val last = operations.last()
                Math.max(0L, Math.addExact(last.dataOffset, last.dataLength) - first.dataOffset)
            }
            PartitionInfo(
                it.partitionName,
                it.newPartitionInfo.size,
                compressedSize,
                it.newPartitionInfo.hash.toHexString()
            )
        }
    }

    private suspend fun writeOperation(
        op: UpdateMetadata.InstallOperation,
        partOutput: RandomAccessFile,
        blockSize: Int,
        blob: InputStream?,
        cancellationToken: CancellationToken,
    ) {
        val context = coroutineContext
        val extents = op.dstExtentsList.map {
            longArrayOf(it.startBlock, it.numBlocks)
        }.toTypedArray()
        val decoded = when (op.type) {
            UpdateMetadata.InstallOperation.Type.ZERO -> null
            UpdateMetadata.InstallOperation.Type.REPLACE -> requireNotNull(blob)
            UpdateMetadata.InstallOperation.Type.REPLACE_XZ -> XZCompressorInputStream(requireNotNull(blob))
            UpdateMetadata.InstallOperation.Type.REPLACE_BZ -> BZip2CompressorInputStream(BufferedInputStream(requireNotNull(blob)))
            else -> throw IOException("Unsupported operation type ${op.type}")
        }
        decoded.use {
            PayloadExtentWriter.write(partOutput, extents, blockSize, it) {
                context.ensureActive()
                cancellationToken.throwIfCancelled()
            }
        }
    }

    private suspend fun extractFromSource(
        op: UpdateMetadata.InstallOperation,
        partOutput: RandomAccessFile,
        source: com.kousei.kaorios.payload.session.PayloadSource,
        blockSize: Int,
        offset: Long,
    ) {
        if (op.type == UpdateMetadata.InstallOperation.Type.ZERO) {
            writeOperation(op, partOutput, blockSize, null, source.cancellationToken)
        } else {
            if (op.dataLength < 0 || op.dataLength > MAX_MANIFEST_BYTES) {
                throw IOException("Operation blob too large: ${op.dataLength}")
            }
            source.seek(Math.addExact(offset, op.dataOffset))
            val data = ByteArray(op.dataLength.toInt())
            source.readFully(data)
            writeOperation(op, partOutput, blockSize, data.toBufferedInputStream(), source.cancellationToken)
        }
    }

    suspend fun extractPartition(
        metadataPartition: UpdateMetadata.PartitionUpdate,
        source: com.kousei.kaorios.payload.session.PayloadSource,
        outputDir: String,
        payload: Payload,
        onProgressUpdate: (Long) -> Unit
    ) {
        withContext(Dispatchers.IO) {
            val cancellationToken = source.cancellationToken
            val safePartition = safePartitionName(metadataPartition.partitionName)
            if (safePartition.isEmpty() || safePartition != metadataPartition.partitionName) {
                throw IOException("Invalid partition name")
            }

            val downloadDir = Paths.get(outputDir).normalize()
            if (!Files.exists(downloadDir)) {
                Files.createDirectories(downloadDir)
            }
            val finalPath = downloadDir.resolve("$safePartition.img").normalize()
            val tempPath = downloadDir.resolve("$safePartition.img.part").normalize()
            if (finalPath.parent != downloadDir || tempPath.parent != downloadDir) {
                throw IOException("Unsafe partition output path")
            }
            Files.deleteIfExists(tempPath)

            try {
                RandomAccessFile(tempPath.toFile(), "rw").use { partOutput ->
                    PayloadExtentWriter.prepare(partOutput, metadataPartition.newPartitionInfo.size)
                    metadataPartition.operationsList.forEach { operation ->
                        coroutineContext.ensureActive()
                        cancellationToken.throwIfCancelled()
                        extractFromSource(
                            operation, partOutput, source, payload.blockSize, payload.dataOffset
                        )
                        onProgressUpdate(partOutput.channel.position())
                    }
                    partOutput.fd.sync()
                }

                val expectedHash = metadataPartition.newPartitionInfo.hash.toByteArray()
                if (expectedHash.isNotEmpty()) {
                    val digest = MessageDigest.getInstance("SHA-256")
                    Files.newInputStream(tempPath).use { stream ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            cancellationToken.throwIfCancelled()
                            val count = stream.read(buffer)
                            if (count < 0) break
                            if (count > 0) digest.update(buffer, 0, count)
                        }
                    }
                    if (!digest.digest().contentEquals(expectedHash)) {
                        throw IOException("Partition SHA-256 mismatch")
                    }
                }

                try {
                    Files.move(
                        tempPath, finalPath,
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING
                    )
                } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                    Files.move(tempPath, finalPath, StandardCopyOption.REPLACE_EXISTING)
                }
            } catch (t: Throwable) {
                Files.deleteIfExists(tempPath)
                throw t
            }
        }
    }

    suspend fun getPayloadOffsetFromSource(source: com.kousei.kaorios.payload.session.PayloadSource): Long {
        coroutineContext.ensureActive()
        source.cancellationToken.throwIfCancelled()
        if (source.fileName.endsWith(".bin", ignoreCase = true)) return 0L

        fun validateDirectory(offset: Long, size: Long, length: Long) {
            if (offset < 0 || size < 0 || size > MAX_CENTRAL_DIRECTORY_BYTES
                || offset > length || size > length - offset || size > Int.MAX_VALUE) {
                throw IOException("Invalid ZIP central directory")
            }
        }

        val length = source.length
        if (length < 22L) throw IOException("ZIP file is too small")
        val tailSize = minOf(length, ZIP_TAIL_MAX_BYTES).toInt()
        val endBytes = ByteArray(tailSize)
        source.seek(length - tailSize)
        source.readFully(endBytes)
        val central = locateCentralDirectory(endBytes, length)
        validateDirectory(central.offset, central.size, length)
        source.seek(central.offset)
        val centralBytes = ByteArray(central.size.toInt())
        source.readFully(centralBytes)
        val localHeaderOffset = locateLocalFileHeader(centralBytes, "payload.bin")
        if (localHeaderOffset < 0 || localHeaderOffset > length - 30) {
            throw IOException("payload.bin not found in ZIP central directory")
        }
        val localHeaderBytes = ByteArray(30)
        source.seek(localHeaderOffset)
        source.readFully(localHeaderBytes)
        val localDataOffset = locateLocalFileOffset(localHeaderBytes)
        if (localDataOffset < 0 || localHeaderOffset > length - localDataOffset) {
            throw IOException("Invalid payload.bin local file header")
        }
        return Math.addExact(localHeaderOffset, localDataOffset)
    }


}
