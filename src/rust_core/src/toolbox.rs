//! Pure algorithmic implementation of Kaorios Toolbox native functions.
//! Zero Android framework dependencies, fully memory-safe and parity-tested.

/// Escapes a shell argument using POSIX single-quote wrapping.
/// Matches C++ `nativeShQuote` semantics.
#[must_use]
pub fn sh_quote(source: &str) -> String {
    let mut output = String::with_capacity(source.len() + 2);
    output.push('\'');
    for c in source.chars() {
        if c == '\'' {
            output.push_str("'\\''");
        } else {
            output.push(c);
        }
    }
    output.push('\'');
    output
}

/// Validates an Android package name according to AOSP conventions.
/// Must be 1..255 characters, contain at least one dot,
/// each segment starting with [a-zA-Z] followed by [a-zA-Z0-9_].
#[must_use]
pub fn is_valid_package_name(value: &str) -> bool {
    let bytes = value.as_bytes();
    let len = bytes.len();
    if len == 0 || len > 255 {
        return false;
    }
    let mut has_dot = false;
    let mut start_of_segment = true;
    for &b in bytes {
        if b == b'.' {
            if start_of_segment {
                return false;
            }
            has_dot = true;
            start_of_segment = true;
        } else if start_of_segment {
            if !b.is_ascii_alphabetic() {
                return false;
            }
            start_of_segment = false;
        } else if !b.is_ascii_alphanumeric() && b != b'_' {
            return false;
        }
    }
    if start_of_segment {
        return false;
    }
    has_dot
}

#[must_use]
pub fn is_leap_year(year: i32) -> bool {
    year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)
}

#[must_use]
pub fn valid_date(value: &str) -> bool {
    if value.len() != 8 || !value.bytes().all(|b| b.is_ascii_digit()) {
        return false;
    }
    let year: i32 = value[0..4].parse().unwrap_or(0);
    let month: i32 = value[4..6].parse().unwrap_or(0);
    let day: i32 = value[6..8].parse().unwrap_or(0);
    if year <= 0 || !(1..=12).contains(&month) || day < 1 {
        return false;
    }
    const DAYS: [i32; 12] = [31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31];
    let max_day = if month == 2 && is_leap_year(year) {
        29
    } else {
        DAYS[(month - 1) as usize]
    };
    day <= max_day
}

fn first_non_blank_line(value: &str) -> &str {
    for line in value.split(['\r', '\n']) {
        let trimmed = line.trim_matches(|c: char| c.is_ascii_whitespace());
        if !trimmed.is_empty() {
            return trimmed;
        }
    }
    ""
}

fn digits(value: &str) -> String {
    let mut out = String::with_capacity(8);
    for b in value.bytes() {
        if b.is_ascii_digit() {
            out.push(b as char);
            if out.len() == 8 {
                break;
            }
        }
    }
    out
}

/// Normalizes and validates security patch strings according to mode:
/// - Mode 0 or 3: full source digits up to 8 characters.
/// - Mode 1 or 2: first non-blank line digits. Mode 1 coerces by dropping 8th digit if invalid.
#[must_use]
pub fn format_security_patch(source: &str, mode: i32) -> String {
    let source_str = if mode == 0 || mode == 3 {
        source
    } else {
        first_non_blank_line(source)
    };
    let mut compact = digits(source_str);
    if mode == 1 {
        if compact.len() == 8 && !valid_date(&compact) {
            compact.pop();
        }
    } else if compact.len() != 8 || !valid_date(&compact) {
        compact.clear();
    }
    compact
}

/// Safe DER length reader mirroring bounds and overflow checks of production C++ `readDerLength`.
pub fn read_der_length(data: &[u8], offset: &mut usize) -> Option<usize> {
    if *offset >= data.len() {
        return None;
    }
    let first = data[*offset];
    *offset += 1;
    if (first & 0x80) == 0 {
        let length = first as usize;
        if length <= data.len() - *offset {
            return Some(length);
        }
        return None;
    }
    let count = (first & 0x7F) as usize;
    if count == 0 || count > size_of::<usize>() || count > data.len() - *offset {
        return None;
    }
    let mut length: usize = 0;
    for _ in 0..count {
        length = (length << 8) | (data[*offset] as usize);
        *offset += 1;
    }
    if length <= data.len() - *offset {
        Some(length)
    } else {
        None
    }
}

/// Parses Keymaster/KeyStore RootOfTrust attestation extension.
/// Searches for ASN.1 root tag `[0xBF, 0x85, 0x40]` (Tag 704).
/// Returns `Some((unlocked, verified_boot_hash_hex))` if valid.
#[must_use]
pub fn parse_attestation_data(bytes: &[u8]) -> Option<(bool, String)> {
    const ROOT_TAG: [u8; 3] = [0xBF, 0x85, 0x40];
    let pos = bytes.windows(ROOT_TAG.len()).position(|w| w == ROOT_TAG)?;
    let mut offset = pos + ROOT_TAG.len();
    let _outer_len = read_der_length(bytes, &mut offset)?;
    if offset >= bytes.len() || bytes[offset] != 0x30 {
        return None;
    }
    offset += 1;
    let seq_len = read_der_length(bytes, &mut offset)?;
    let end = offset.checked_add(seq_len)?;
    if end > bytes.len() || offset >= end || bytes[offset] != 0x04 {
        return None;
    }
    offset += 1;
    let field_len = read_der_length(&bytes[..end], &mut offset)?;
    offset = offset.checked_add(field_len)?;
    if offset >= end || bytes[offset] != 0x01 {
        return None;
    }
    offset += 1;
    let bool_len = read_der_length(&bytes[..end], &mut offset)?;
    if bool_len != 1 || offset >= end {
        return None;
    }
    let unlocked = bytes[offset] != 0xFF;
    offset += 1;

    // Optional verifiedBootState (ENUMERATED = 0x0A)
    if offset < end && bytes[offset] == 0x0A {
        offset += 1;
        let enum_len = read_der_length(&bytes[..end], &mut offset)?;
        offset = offset.checked_add(enum_len)?;
    }

    // Optional verifiedBootHash (OCTET STRING = 0x04)
    let mut hash = String::new();
    if offset < end && bytes[offset] == 0x04 {
        offset += 1;
        if let Some(hash_bytes) = read_der_length(&bytes[..end], &mut offset)
            .and_then(|hash_len| bytes.get(offset..offset + hash_len))
        {
            const HEX: &[u8; 16] = b"0123456789abcdef";
            let mut hex_str = String::with_capacity(hash_bytes.len() * 2);
            for &b in hash_bytes {
                hex_str.push(HEX[(b >> 4) as usize] as char);
                hex_str.push(HEX[(b & 0x0F) as usize] as char);
            }
            hash = hex_str;
        }
    }

    Some((unlocked, hash))
}

/// Parses a boolean setting with "0"/"false" -> false, "1"/"true" -> true, else default.
#[must_use]
pub fn parse_setting_boolean(value: &str, default_value: bool) -> bool {
    let trimmed = value.trim_matches(|c: char| c.is_ascii_whitespace());
    if trimmed == "0" || trimmed.eq_ignore_ascii_case("false") {
        false
    } else if trimmed == "1" || trimmed.eq_ignore_ascii_case("true") {
        true
    } else {
        default_value
    }
}

/// Returns true if the setting string requires a fallback default (not in {"0", "1", "true", "false"}).
#[must_use]
pub fn needs_setting_boolean_default(value: &str) -> bool {
    let trimmed = value.trim_matches(|c: char| c.is_ascii_whitespace());
    !(trimmed == "0"
        || trimmed == "1"
        || trimmed.eq_ignore_ascii_case("true")
        || trimmed.eq_ignore_ascii_case("false"))
}

/// Returns 0 for "auto", 1 for "leaf", and 2 for any other value.
#[must_use]
pub fn apply_all_mode(value: &str) -> i32 {
    let trimmed = value.trim_matches(|c: char| c.is_ascii_whitespace());
    if trimmed.eq_ignore_ascii_case("auto") {
        0
    } else if trimmed.eq_ignore_ascii_case("leaf") {
        1
    } else {
        2
    }
}

/// Checks if trimmed text starts with JSON object open brace '{'.
#[must_use]
pub fn is_json_object(value: &str) -> bool {
    let trimmed = value.trim_matches(|c: char| c.is_ascii_whitespace());
    trimmed.starts_with('{')
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_sh_quote() {
        assert_eq!(sh_quote(""), "''");
        assert_eq!(sh_quote("hello"), "'hello'");
        assert_eq!(sh_quote("don't"), "'don'\\''t'");
        assert_eq!(sh_quote("a'b'c"), "'a'\\''b'\\''c'");
        assert_eq!(sh_quote("hello world"), "'hello world'");
    }

    #[test]
    fn test_is_valid_package_name() {
        assert!(is_valid_package_name("com.kousei.kaorios"));
        assert!(is_valid_package_name("android.security.kaorios"));
        assert!(is_valid_package_name("a.b"));
        assert!(is_valid_package_name("com.example_1.test_app"));

        assert!(!is_valid_package_name(""));
        assert!(!is_valid_package_name("singleword"));
        assert!(!is_valid_package_name(".leading.dot"));
        assert!(!is_valid_package_name("trailing.dot."));
        assert!(!is_valid_package_name("consecutive..dots"));
        assert!(!is_valid_package_name("1start.with.digit"));
        assert!(!is_valid_package_name("com.1digit.segment"));
        assert!(!is_valid_package_name("com.with-hyphen.app"));
        assert!(!is_valid_package_name(&"a.".repeat(130))); // > 255 chars
    }

    #[test]
    fn test_date_and_leap_year() {
        assert!(is_leap_year(2024));
        assert!(is_leap_year(2000));
        assert!(!is_leap_year(1900));
        assert!(!is_leap_year(2023));

        assert!(valid_date("20240229"));
        assert!(!valid_date("20230229"));
        assert!(valid_date("20261030"));
        assert!(!valid_date("20261032"));
        assert!(!valid_date("20260010"));
        assert!(!valid_date("invalid_"));
    }

    #[test]
    fn test_format_security_patch() {
        assert_eq!(format_security_patch("2026-10-30", 0), "20261030");
        assert_eq!(format_security_patch("20261030", 3), "20261030");
        assert_eq!(format_security_patch("20261032", 0), ""); // invalid date cleared

        // Mode 1: drops 8th char if invalid date
        assert_eq!(format_security_patch("20261032", 1), "2026103");
        assert_eq!(format_security_patch("20261030", 1), "20261030");

        // Multiline support in mode 1 and 2
        let multiline = "\n  \r\n 2026-10-05 \n 2024-01-01";
        assert_eq!(format_security_patch(multiline, 2), "20261005");
    }

    #[test]
    fn test_der_length_bounds() {
        let short_val = [2, 0, 0];
        let mut offset = 0;
        assert_eq!(read_der_length(&short_val, &mut offset), Some(2));
        assert_eq!(offset, 1);

        let truncated = [0x82, 0x01];
        offset = 0;
        assert_eq!(read_der_length(&truncated, &mut offset), None);

        let indefinite = [0x80];
        offset = 0;
        assert_eq!(read_der_length(&indefinite, &mut offset), None);

        let mut overflowing = vec![0xFF; size_of::<usize>() + 1];
        overflowing[0] = 0x80 | (size_of::<usize>() as u8);
        offset = 0;
        assert_eq!(read_der_length(&overflowing, &mut offset), None);

        let long_val = [0x81, 2, 0, 0];
        offset = 0;
        assert_eq!(read_der_length(&long_val, &mut offset), Some(2));
        assert_eq!(offset, 2);
    }

    #[test]
    fn test_parse_attestation_data() {
        // Construct valid ASN.1 RootOfTrust payload
        // Tag 704 = [0xBF, 0x85, 0x40]
        // Outer length = 0x12
        // Sequence (0x30), length = 0x10
        // OCTET STRING (0x04) verifiedBootKey, length = 0x04, data = [1, 2, 3, 4]
        // BOOLEAN (0x01) deviceLocked, length = 0x01, data = 0x00 (unlocked = true)
        // ENUMERATED (0x0A) verifiedBootState, length = 0x01, data = 0x00
        // OCTET STRING (0x04) verifiedBootHash, length = 0x02, data = [0xab, 0xcd]
        let mut der = vec![
            0xBF, 0x85, 0x40, // tag 704
            0x12, // outer length
            0x30, // SEQUENCE
            0x10, // sequence length
            0x04, 0x04, 1, 2, 3, 4, // verifiedBootKey
            0x01, 0x01, 0x00, // deviceLocked = false (unlocked = true)
            0x0A, 0x01, 0x00, // verifiedBootState
            0x04, 0x02, 0xAB, 0xCD, // verifiedBootHash
        ];

        let result = parse_attestation_data(&der);
        assert!(result.is_some());
        let (unlocked, hash) = result.unwrap();
        assert!(unlocked);
        assert_eq!(hash, "abcd");

        // Locked test (0xFF)
        der[14] = 0xFF;
        let (unlocked, _) = parse_attestation_data(&der).unwrap();
        assert!(!unlocked);

        // Missing tag returns None
        assert!(parse_attestation_data(&[0x00, 0x01, 0x02]).is_none());
    }

    #[test]
    fn test_boolean_and_modes() {
        assert!(parse_setting_boolean("1", false));
        assert!(parse_setting_boolean("true", false));
        assert!(parse_setting_boolean(" TRUE ", false));
        assert!(!parse_setting_boolean("0", true));
        assert!(!parse_setting_boolean("false", true));
        assert!(!parse_setting_boolean(" FaLsE ", true));
        assert!(parse_setting_boolean("other", true));
        assert!(!parse_setting_boolean("other", false));

        assert!(!needs_setting_boolean_default("1"));
        assert!(!needs_setting_boolean_default("0"));
        assert!(!needs_setting_boolean_default("true"));
        assert!(!needs_setting_boolean_default("false"));
        assert!(needs_setting_boolean_default("2"));
        assert!(needs_setting_boolean_default(""));

        assert_eq!(apply_all_mode("auto"), 0);
        assert_eq!(apply_all_mode("AUTO"), 0);
        assert_eq!(apply_all_mode("leaf"), 1);
        assert_eq!(apply_all_mode("LEAF"), 1);
        assert_eq!(apply_all_mode("something_else"), 2);

        assert!(is_json_object("  {\"key\": \"value\"}"));
        assert!(!is_json_object("[\"item\"]"));
        assert!(!is_json_object("text"));
        assert!(!is_json_object(""));
    }
}
