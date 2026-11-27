package com.kousei.kaorios.data;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.function.UnaryOperator;

/** Structural validation. Cryptographic key/certificate matching remains in the framework. */
public final class KeyboxXmlValidator {
    public static final long MAX_BYTES = 16L * 1024 * 1024;
    private KeyboxXmlValidator() {}

    public static void validate(File file) throws IOException {
        checkSize(file.length());
        KeyboxResponseClassifier.requireXml(file);
        try (InputStream input = java.nio.file.Files.newInputStream(file.toPath())) {
            validateXml(input);
        }
    }

    public static void validate(String xml) throws IOException {
        byte[] bytes = xml.getBytes(StandardCharsets.UTF_8);
        checkSize(bytes.length);
        KeyboxResponseClassifier.requireXml(bytes);
        validateXml(new ByteArrayInputStream(bytes));
    }

    public static String cleanAndValidate(String xml, UnaryOperator<String> sanitizer) throws IOException {
        // Validate raw structure as well: formatting must not erase a corrupt declared key or DOCTYPE.
        validate(xml);
        String cleaned = sanitizer != null ? sanitizer.apply(xml) : xml;
        cleaned = ensureDeviceIdentifier(cleaned);
        validate(cleaned);
        return cleaned;
    }

    public static String ensureDeviceIdentifier(String xml) {
        if (xml == null || xml.isEmpty()) return xml;
        if (!xml.contains("<serial>") && !xml.contains("DeviceID")) {
            return xml.replaceFirst("(?i)<Keybox(?![^>]*\\bDeviceID\\b)([^>]*)>", "<Keybox DeviceID=\"kaorios\"$1>");
        }
        return xml;
    }

    private static void checkSize(long size) throws KeyboxFailure {
        if (size == 0) throw new KeyboxFailure(KeyboxFailure.Code.EMPTY_RESPONSE);
        if (size > MAX_BYTES) throw new KeyboxFailure(KeyboxFailure.Code.RESPONSE_TOO_LARGE);
    }

    private static void validateXml(InputStream input) throws IOException {
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        while ((count = input.read(buffer)) != -1) {
            checkSize((long) bytes.size() + count);
            bytes.write(buffer, 0, count);
        }
        try {
            com.kousei.keybox.KeyboxXmlParser.parse(bytes.toString(StandardCharsets.UTF_8.name()));
        } catch (com.kousei.keybox.KeyboxXmlParser.Failure error) {
            throw new KeyboxFailure(KeyboxFailure.Code.valueOf(error.code.name()));
        }
    }
}
