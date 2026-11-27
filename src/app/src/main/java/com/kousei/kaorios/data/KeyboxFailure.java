package com.kousei.kaorios.data;

import java.io.IOException;

/** Stable, body-free errors shared by downloads and local validation. */
public final class KeyboxFailure extends IOException {
    public enum Code {
        HTTP_ERROR, INSECURE_REDIRECT, RESPONSE_TOO_LARGE, EMPTY_RESPONSE,
        JSON_INSTEAD_OF_XML, HTML_INSTEAD_OF_XML, UNKNOWN_RESPONSE,
        INCOMPLETE_DOWNLOAD, MALFORMED_XML, PARSER_CONFIGURATION, UNSAFE_XML, INVALID_CERTIFICATE_COUNT, INVALID_ROOT, NO_KEYBOX_ENTRIES,
        NO_USABLE_KEYS, INCOMPLETE_KEY_ENTRY, INVALID_KEYBOX_COUNT,
        NETWORK_ERROR, STATUS_UNAVAILABLE
    }

    public final Code code;
    public final String diagnostic;

    public KeyboxFailure(Code code) {
        this(code, null);
    }

    public KeyboxFailure(Code code, String diagnostic) {
        super(code.name());
        this.code = code;
        this.diagnostic = diagnostic;
    }

    public static Code safeCode(Exception error) {
        return error instanceof KeyboxFailure ? ((KeyboxFailure) error).code : Code.NETWORK_ERROR;
    }
}
