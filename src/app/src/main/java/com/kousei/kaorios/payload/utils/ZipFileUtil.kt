package com.kousei.kaorios.payload.utils

import com.kousei.kaorios.payload.model.FileInfo
import java.nio.ByteBuffer
import java.nio.ByteOrder

object ZipFileUtil {

    private const val CENSIG = 0x02014b50L
    private const val LOCSIG = 0x04034b50L
    private const val ENDSIG = 0x06054b50L
    private const val ENDHDR = 22
    private const val ZIP64_ENDSIG = 0x06064b50L
    private const val ZIP64_LOCSIG = 0x07064b50L
    private const val ZIP64_LOCHDR = 20
    private const val ZIP64_MAGICVAL = 0xFFFFFFFFL

    fun locateCentralDirectory(byteArray: ByteArray, fileLength: Long): FileInfo {
        if (byteArray.size < ENDHDR || fileLength < ENDHDR) return FileInfo(-1, -1)
        val byteBuffer = ByteBuffer.wrap(byteArray).order(ByteOrder.LITTLE_ENDIAN)
        val offset = byteBuffer.capacity() - ENDHDR
        var cenSize: Long = -1
        var cenOffset: Long = -1

        for (i in 0..byteBuffer.capacity() - ENDHDR) {
            byteBuffer.position(offset - i)
            if (byteBuffer.getInt().toLong() == ENDSIG) {
                val endSigOffset = byteBuffer.position()
                byteBuffer.position(byteBuffer.position() + 12)

                if (byteBuffer.getInt().toUInt().toLong() == ZIP64_MAGICVAL) {
                    byteBuffer.position(endSigOffset - ZIP64_LOCHDR - 4)

                    if (byteBuffer.getInt().toLong() == ZIP64_LOCSIG) {
                        byteBuffer.position(byteBuffer.position() + 4)
                        val zip64EndSigOffset = byteBuffer.getLong()
                        val zip64Pos = byteBuffer.capacity() - (fileLength - zip64EndSigOffset).toInt()
                        if (zip64Pos < 0 || zip64Pos > byteBuffer.capacity() - 56) {
                            continue
                        }
                        byteBuffer.position(zip64Pos)

                        if (byteBuffer.getInt().toLong() == ZIP64_ENDSIG) {
                            byteBuffer.position(byteBuffer.position() + 36)
                            cenSize = byteBuffer.getLong().toULong().toLong()
                            cenOffset = byteBuffer.getLong().toULong().toLong()
                        }
                    }
                } else {
                    byteBuffer.position(endSigOffset + 8)
                    cenSize = byteBuffer.getInt().toUInt().toLong()
                    cenOffset = byteBuffer.getInt().toUInt().toLong()
                    break
                }
            }
        }

        return FileInfo(cenOffset, cenSize)
    }

    fun locateLocalFileHeader(byteArray: ByteArray, fileName: String): Long {
        val byteBuffer = ByteBuffer.wrap(byteArray).order(ByteOrder.LITTLE_ENDIAN)
        var localHeaderOffset: Long = -1

        while (byteBuffer.remaining() >= 46) {
            if (byteBuffer.getInt().toLong() == CENSIG) {
                byteBuffer.position(byteBuffer.position() + 24)
                val fileNameLength = byteBuffer.getShort().toUInt().toInt()
                val extraFieldLength = byteBuffer.getShort().toUInt().toInt()
                val fileCommentLength = byteBuffer.getShort().toUInt().toInt()
                byteBuffer.position(byteBuffer.position() + 8)
                val localHeaderOffsetTemp = byteBuffer.getInt().toUInt().toLong()
                if (fileNameLength < 0 || extraFieldLength < 0 || fileCommentLength < 0
                    || fileNameLength + extraFieldLength + fileCommentLength > byteBuffer.remaining()) {
                    break
                }
                val fileNameBytes = ByteArray(fileNameLength)
                byteBuffer.get(fileNameBytes)
                if (fileName == String(fileNameBytes, Charsets.UTF_8)) {
                    localHeaderOffset = localHeaderOffsetTemp
                    break
                }
                byteBuffer.position(byteBuffer.position() + extraFieldLength + fileCommentLength)
            } else {
                break
            }
        }

        return localHeaderOffset
    }

    fun locateLocalFileOffset(byteArray: ByteArray): Long {
        if (byteArray.size < 30) return -1
        val byteBuffer = ByteBuffer.wrap(byteArray).order(ByteOrder.LITTLE_ENDIAN)
        if (byteBuffer.getInt().toLong() != LOCSIG) return -1
        byteBuffer.position(26)
        val fileNameLength = byteBuffer.getShort().toUInt().toInt()
        val extraFieldLength = byteBuffer.getShort().toUInt().toInt()
        return 30L + fileNameLength + extraFieldLength
    }
}
