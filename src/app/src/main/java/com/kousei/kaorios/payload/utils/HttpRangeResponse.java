package com.kousei.kaorios.payload.utils;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Validate the response before interpreting bytes at a requested payload offset. */
public final class HttpRangeResponse {
    private static final Pattern RANGE = Pattern.compile("bytes (\\d+)-(\\d+)/(\\d+)");
    private HttpRangeResponse() {}

    public static long validate(int status, String range, long start, long end,
                                long expectedTotal) throws IOException {
        Matcher match = RANGE.matcher(range == null ? "" : range);
        if (status != 206 || !match.matches()) throw new IOException("Server did not honor HTTP Range");
        try {
            long actualStart = Long.parseLong(match.group(1));
            long actualEnd = Long.parseLong(match.group(2));
            long total = Long.parseLong(match.group(3));
            if (start < 0 || end < start || actualStart != start || actualEnd != end
                    || total <= end || (expectedTotal >= 0 && expectedTotal != total)) {
                throw new IOException("Unexpected Content-Range");
            }
            return total;
        } catch (NumberFormatException e) {
            throw new IOException("Invalid Content-Range", e);
        }
    }

    public static void readFully(InputStream input, byte[] target, Runnable checkpoint) throws IOException {
        int offset = 0;
        while (offset < target.length) {
            checkpoint.run();
            int count = input.read(target, offset, Math.min(64 * 1024, target.length - offset));
            if (count < 0) throw new EOFException("Short HTTP Range response");
            if (count == 0) throw new IOException("HTTP stream made no progress");
            offset += count;
        }
        if (input.read() != -1) throw new IOException("HTTP Range response exceeds requested length");
    }
}
