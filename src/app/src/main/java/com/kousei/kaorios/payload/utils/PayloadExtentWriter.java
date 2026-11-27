package com.kousei.kaorios.payload.utils;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.util.Arrays;

/** Shared scatter writer for local and HTTP OTA operations. */
public final class PayloadExtentWriter {
    private PayloadExtentWriter() {}

    public static void prepare(RandomAccessFile output, long size) throws IOException {
        if (size < 0) throw new IOException("Invalid partition size");
        output.setLength(0);
        output.setLength(size);
    }

    /** Each extent is {startBlock, numBlocks}; null input implements ZERO. */
    public static void write(RandomAccessFile output, long[][] extents, int blockSize,
                             InputStream input, Runnable checkpoint) throws IOException {
        if (blockSize <= 0 || extents.length == 0) throw new IOException("Invalid extents");
        long total = 0;
        try {
            for (long[] extent : extents) {
                if (extent.length != 2 || extent[0] < 0 || extent[1] <= 0) {
                    throw new IOException("Invalid destination extent");
                }
                long start = Math.multiplyExact(extent[0], blockSize);
                long length = Math.multiplyExact(extent[1], blockSize);
                if (Math.addExact(start, length) > output.length()) {
                    throw new IOException("Extent exceeds partition size");
                }
                total = Math.addExact(total, length);
            }
        } catch (ArithmeticException e) {
            throw new IOException("Extent size overflow", e);
        }
        byte[] buffer = new byte[64 * 1024];
        long consumed = 0;
        boolean padding = input == null;
        for (long[] extent : extents) {
            output.seek(extent[0] * blockSize);
            long remaining = extent[1] * blockSize;
            while (remaining > 0) {
                checkpoint.run();
                int count = (int) Math.min(remaining, buffer.length);
                int read;
                if (padding) {
                    Arrays.fill(buffer, 0, count, (byte) 0);
                    read = count;
                } else {
                    read = input.read(buffer, 0, count);
                    if (read == -1) {
                        // OTA REPLACE data may omit padding in its final block only.
                        if (total - consumed >= blockSize) throw new EOFException("Short operation data");
                        padding = true;
                        continue;
                    }
                    if (read == 0) throw new IOException("Operation stream made no progress");
                }
                output.write(buffer, 0, read);
                remaining -= read;
                consumed += read;
            }
        }
        if (input != null && input.read() != -1) throw new IOException("Operation exceeds extents");
    }

    /** Restrict a decoder to one blob without closing the shared payload file. */
    public static InputStream bounded(RandomAccessFile file, long length) throws IOException {
        if (length < 0) throw new IOException("Invalid operation length");
        return new InputStream() {
            private long remaining = length;
            @Override public int read() throws IOException {
                if (remaining == 0) return -1;
                int value = file.read();
                if (value == -1) throw new EOFException("Truncated operation blob");
                remaining--;
                return value;
            }
            @Override public int read(byte[] buffer, int offset, int count) throws IOException {
                if (count == 0) return 0;
                if (remaining == 0) return -1;
                int read = file.read(buffer, offset, (int) Math.min(count, remaining));
                if (read == -1) throw new EOFException("Truncated operation blob");
                remaining -= read;
                return read;
            }
        };
    }
}
