package com.kousei.kaorios.data;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Inspect at most 4 KiB; never expose response content in errors. */
public final class KeyboxResponseClassifier {
    private static final int PREFIX_BYTES = 4096;
    public enum Kind { XML, JSON, HTML, EMPTY, UNKNOWN }

    private KeyboxResponseClassifier() {}

    public static Kind classify(byte[] bytes) {
        int length = Math.min(bytes.length, PREFIX_BYTES);
        String prefix = new String(bytes, 0, length, StandardCharsets.UTF_8);
        if (prefix.startsWith("\uFEFF")) prefix = prefix.substring(1);
        int start = 0;
        while (start < prefix.length() && Character.isWhitespace(prefix.charAt(start))) start++;
        prefix = prefix.substring(start);
        if (prefix.isEmpty()) return bytes.length <= PREFIX_BYTES ? Kind.EMPTY : Kind.UNKNOWN;
        String lower = prefix.toLowerCase(Locale.ROOT);
        if (lower.startsWith("<!doctype html") || lower.startsWith("<html")) return Kind.HTML;
        if (prefix.startsWith("{") || prefix.startsWith("[")) return Kind.JSON;
        if (prefix.startsWith("<")) return Kind.XML;
        return Kind.UNKNOWN;
    }

    public static void requireXml(File file) throws IOException {
        try (InputStream input = java.nio.file.Files.newInputStream(file.toPath())) {
            byte[] prefix = new byte[PREFIX_BYTES + 1];
            int size = 0;
            int count;
            while (size < prefix.length && (count = input.read(prefix, size, prefix.length - size)) != -1) size += count;
            requireXml(java.util.Arrays.copyOf(prefix, size));
        }
    }

    public static void requireXml(byte[] bytes) throws KeyboxFailure {
        switch (classify(bytes)) {
            case XML: return;
            case JSON: throw new KeyboxFailure(KeyboxFailure.Code.JSON_INSTEAD_OF_XML);
            case HTML: throw new KeyboxFailure(KeyboxFailure.Code.HTML_INSTEAD_OF_XML);
            case EMPTY: throw new KeyboxFailure(KeyboxFailure.Code.EMPTY_RESPONSE);
            default: throw new KeyboxFailure(KeyboxFailure.Code.UNKNOWN_RESPONSE);
        }
    }
}
