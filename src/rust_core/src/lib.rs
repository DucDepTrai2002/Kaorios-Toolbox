//! Pure contracts ported from the Kotlin/Java application. No UI or Android I/O.
use std::slice;
use std::str;

pub mod ipc;
#[cfg(feature = "jni")]
pub mod jni;
pub mod payload;
pub mod toolbox;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
#[repr(i64)]
pub enum Error {
    RangeNotHonored = -1,
    UnexpectedRange = -2,
    InvalidRange = -3,
    InvalidExtents = -4,
    InvalidExtent = -5,
    ExtentOutOfBounds = -6,
    Overflow = -7,
    InvalidBuffer = -8,
}

fn decimal(value: &str) -> Result<i64, Error> {
    if value.is_empty() || !value.bytes().all(|c| c.is_ascii_digit()) {
        return Err(Error::RangeNotHonored);
    }
    value.parse().map_err(|_| Error::InvalidRange)
}

/// Mirrors HttpRangeResponse.validate, including Java signed-long limits.
pub fn validate_range(
    status: i32,
    header: &str,
    start: i64,
    end: i64,
    expected_total: i64,
) -> Result<i64, Error> {
    if status != 206 {
        return Err(Error::RangeNotHonored);
    }
    let text = header
        .strip_prefix("bytes ")
        .ok_or(Error::RangeNotHonored)?;
    let (bounds, total) = text.split_once('/').ok_or(Error::RangeNotHonored)?;
    let (first, last) = bounds.split_once('-').ok_or(Error::RangeNotHonored)?;
    // Java's regex rejects malformed text before any numeric conversion.
    if [first, last, total]
        .iter()
        .any(|s| s.is_empty() || !s.bytes().all(|c| c.is_ascii_digit()))
    {
        return Err(Error::RangeNotHonored);
    }
    let (first, last, total) = (decimal(first)?, decimal(last)?, decimal(total)?);
    if start < 0
        || end < start
        || first != start
        || last != end
        || total <= end
        || (expected_total >= 0 && expected_total != total)
    {
        return Err(Error::UnexpectedRange);
    }
    Ok(total)
}

/// Validate before any output write; flat extents are start/count pairs.
pub fn validate_extents(extents: &[i64], block_size: i32, output_size: i64) -> Result<i64, Error> {
    if block_size <= 0 || extents.is_empty() {
        return Err(Error::InvalidExtents);
    }
    if !extents.len().is_multiple_of(2) {
        return Err(Error::InvalidExtent);
    }
    let mut total = 0_i64;
    for extent in extents.as_chunks::<2>().0 {
        if extent[0] < 0 || extent[1] <= 0 {
            return Err(Error::InvalidExtent);
        }
        let start = extent[0]
            .checked_mul(i64::from(block_size))
            .ok_or(Error::Overflow)?;
        let length = extent[1]
            .checked_mul(i64::from(block_size))
            .ok_or(Error::Overflow)?;
        if start.checked_add(length).ok_or(Error::Overflow)? > output_size {
            return Err(Error::ExtentOutOfBounds);
        }
        total = total.checked_add(length).ok_or(Error::Overflow)?;
    }
    Ok(total)
}

/// Java String.trim removes ASCII control/space, not Unicode whitespace.
#[must_use]
pub fn enabled_value(value: &str) -> bool {
    let trimmed = value.trim_matches(|c: char| c <= ' ');
    trimmed == "1" || trimmed.eq_ignore_ascii_case("true")
}

#[unsafe(no_mangle)]
pub extern "C" fn kaorios_core_abi_version() -> u32 {
    1
}

/// # Safety
/// For nonzero length, data must point to length readable bytes for this call.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn kaorios_validate_range(
    status: i32,
    data: *const u8,
    length: usize,
    start: i64,
    end: i64,
    total: i64,
) -> i64 {
    if data.is_null() || length > isize::MAX as usize {
        return Error::InvalidBuffer as i64;
    }
    let bytes = unsafe { slice::from_raw_parts(data, length) };
    let Ok(header) = str::from_utf8(bytes) else {
        return Error::InvalidBuffer as i64;
    };
    validate_range(status, header, start, end, total).unwrap_or_else(|e| e as i64)
}

/// # Safety
/// data must be aligned and point to length readable i64 values for this call.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn kaorios_validate_extents(
    data: *const i64,
    length: usize,
    block_size: i32,
    output_size: i64,
) -> i64 {
    if length == 0 {
        return Error::InvalidExtents as i64;
    }
    if data.is_null()
        || length > isize::MAX as usize / size_of::<i64>()
        || !(data as usize).is_multiple_of(align_of::<i64>())
    {
        return Error::InvalidBuffer as i64;
    }
    validate_extents(
        unsafe { slice::from_raw_parts(data, length) },
        block_size,
        output_size,
    )
    .unwrap_or_else(|e| e as i64)
}

/// # Safety
/// For nonzero length, data must point to length readable UTF-8 bytes.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn kaorios_enabled_value(data: *const u8, length: usize) -> i32 {
    if data.is_null() || length > isize::MAX as usize {
        return 0;
    }
    let bytes = unsafe { slice::from_raw_parts(data, length) };
    i32::from(str::from_utf8(bytes).is_ok_and(enabled_value))
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn matching_ranges() {
        assert_eq!(validate_range(206, "bytes 8-11/100", 8, 11, 100), Ok(100));
        assert_eq!(validate_range(206, "bytes 0-0/100", 0, 0, -1), Ok(100));
    }
    #[test]
    fn reject_bad_ranges() {
        for (status, header) in [
            (200, "bytes 8-11/100"),
            (206, "bytes 0-3/100"),
            (206, "bytes 8-11/101"),
            (206, ""),
            (206, "bytes 8-11/*"),
            (206, "bytes +8-11/100"),
            (206, "bytes 8-11/100\n"),
        ] {
            assert!(validate_range(status, header, 8, 11, 100).is_err());
        }
    }
    #[test]
    fn reject_signed_long_overflow() {
        assert_eq!(
            validate_range(206, "bytes 0-0/9223372036854775808", 0, 0, -1),
            Err(Error::InvalidRange)
        );
    }
    #[test]
    fn scattered_extents() {
        assert_eq!(validate_extents(&[1, 1, 3, 1], 2, 8), Ok(4));
        assert_eq!(validate_extents(&[0, 1, 3, 1], 2, 8), Ok(4));
    }
    #[test]
    fn invalid_extents() {
        assert_eq!(validate_extents(&[], 2, 8), Err(Error::InvalidExtents));
        assert_eq!(validate_extents(&[0], 2, 8), Err(Error::InvalidExtent));
        assert_eq!(validate_extents(&[-1, 1], 2, 8), Err(Error::InvalidExtent));
        assert_eq!(validate_extents(&[0, 0], 2, 8), Err(Error::InvalidExtent));
        assert_eq!(
            validate_extents(&[2, 1], 2, 4),
            Err(Error::ExtentOutOfBounds)
        );
        assert_eq!(
            validate_extents(&[i64::MAX, 1], 2, i64::MAX),
            Err(Error::Overflow)
        );
    }
    #[test]
    fn preserves_java_boolean_semantics() {
        for text in ["1", " true ", "TRUE", "\0\tTrUe\r"] {
            assert!(enabled_value(text));
        }
        for text in ["", "false", "01", "\u{a0}true\u{a0}", "yes"] {
            assert!(!enabled_value(text));
        }
    }
    #[test]
    fn invalid_ffi_buffers() {
        unsafe {
            assert_eq!(
                kaorios_validate_range(206, std::ptr::null(), 1, 0, 0, 1),
                Error::InvalidBuffer as i64
            );
            assert_eq!(
                kaorios_validate_extents(std::ptr::null(), 1, 2, 4),
                Error::InvalidBuffer as i64
            );
            assert_eq!(kaorios_enabled_value(std::ptr::null(), 10), 0);
        }
    }
}
