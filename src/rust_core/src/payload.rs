//! Streaming scatter writes compatible with Android's `PayloadExtentWriter`.
use std::io::{self, Read, Seek, SeekFrom, Write};

use crate::validate_extents;

/// Validates every extent before mutation. Cancellation is checked per chunk.
/// On I/O or cancellation errors output may be partial; the caller must not
/// publish the partition until the complete extraction succeeds.
pub fn write_extents<W: Write + Seek>(
    output: &mut W,
    output_size: i64,
    extents: &[i64],
    block_size: i32,
    mut input: Option<&mut dyn Read>,
    mut checkpoint: impl FnMut() -> io::Result<()>,
) -> io::Result<()> {
    let total = validate_extents(extents, block_size, output_size)
        .map_err(|error| io::Error::new(io::ErrorKind::InvalidInput, format!("{error:?}")))?;
    let mut buffer = [0_u8; 64 * 1024];
    let mut consumed = 0_i64;
    let mut padding = input.is_none();
    for extent in extents.as_chunks::<2>().0 {
        output.seek(SeekFrom::Start((extent[0] * i64::from(block_size)) as u64))?;
        let mut remaining = extent[1] * i64::from(block_size);
        while remaining > 0 {
            checkpoint()?;
            let count = remaining.min(buffer.len() as i64) as usize;
            let read = if padding {
                buffer[..count].fill(0);
                count
            } else {
                let stream = input.as_deref_mut().expect("non-padding requires input");
                match stream.read(&mut buffer[..count]) {
                    Ok(0) => {
                        if total - consumed >= i64::from(block_size) {
                            return Err(io::Error::new(
                                io::ErrorKind::UnexpectedEof,
                                "Short operation data",
                            ));
                        }
                        padding = true;
                        continue;
                    }
                    Ok(read) => read,
                    Err(error) if error.kind() == io::ErrorKind::Interrupted => continue,
                    Err(error) => return Err(error),
                }
            };
            output.write_all(&buffer[..read])?;
            remaining -= read as i64;
            consumed += read as i64;
        }
    }
    if let Some(stream) = input {
        loop {
            checkpoint()?;
            match stream.read(&mut buffer[..1]) {
                Ok(0) => break,
                Ok(_) => {
                    return Err(io::Error::new(
                        io::ErrorKind::InvalidData,
                        "Operation exceeds extents",
                    ));
                }
                Err(error) if error.kind() == io::ErrorKind::Interrupted => continue,
                Err(error) => return Err(error),
            }
        }
    }
    Ok(())
}

/// Restricts a decoder to one blob without taking ownership of the payload.
/// Unlike `Read::take`, truncated underlying data is an error, not normal EOF.
pub struct BoundedReader<'a, R: Read + ?Sized> {
    inner: &'a mut R,
    remaining: u64,
}

impl<'a, R: Read + ?Sized> BoundedReader<'a, R> {
    pub fn new(inner: &'a mut R, length: i64) -> io::Result<Self> {
        let remaining = u64::try_from(length)
            .map_err(|_| io::Error::new(io::ErrorKind::InvalidInput, "Invalid operation length"))?;
        Ok(Self { inner, remaining })
    }
}

impl<R: Read + ?Sized> Read for BoundedReader<'_, R> {
    fn read(&mut self, buffer: &mut [u8]) -> io::Result<usize> {
        if buffer.is_empty() || self.remaining == 0 {
            return Ok(0);
        }
        let count = self.remaining.min(buffer.len() as u64) as usize;
        let read = self.inner.read(&mut buffer[..count])?;
        if read == 0 {
            return Err(io::Error::new(
                io::ErrorKind::UnexpectedEof,
                "Truncated operation blob",
            ));
        }
        self.remaining -= read as u64;
        Ok(read)
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Cursor;

    #[test]
    fn scatter_and_final_padding() {
        let mut output = Cursor::new(vec![9; 24]);
        let mut input = Cursor::new(vec![1, 2, 3, 4, 5, 6]);
        write_extents(&mut output, 24, &[3, 1, 0, 1], 4, Some(&mut input), || {
            Ok(())
        })
        .unwrap();
        assert_eq!(&output.get_ref()[..4], &[5, 6, 0, 0]);
        assert_eq!(&output.get_ref()[12..16], &[1, 2, 3, 4]);
        assert_eq!(&output.get_ref()[4..12], &[9; 8]);
    }

    #[test]
    fn cannot_pad_entire_missing_block() {
        for length in 0..=4 {
            let mut output = Cursor::new(vec![9; 8]);
            let mut input = Cursor::new(vec![1; length]);
            let error =
                write_extents(&mut output, 8, &[0, 2], 4, Some(&mut input), || Ok(())).unwrap_err();
            assert_eq!(error.kind(), io::ErrorKind::UnexpectedEof);
        }
    }

    #[test]
    fn excess_data_rejected() {
        let mut output = Cursor::new(vec![9; 4]);
        let mut input = Cursor::new(vec![1; 5]);
        let error =
            write_extents(&mut output, 4, &[0, 1], 4, Some(&mut input), || Ok(())).unwrap_err();
        assert_eq!(error.kind(), io::ErrorKind::InvalidData);
    }

    #[test]
    fn zero_fills_only_extents() {
        let mut output = Cursor::new(vec![9; 12]);
        write_extents(&mut output, 12, &[1, 1], 4, None, || Ok(())).unwrap();
        assert_eq!(output.into_inner(), [9, 9, 9, 9, 0, 0, 0, 0, 9, 9, 9, 9]);
    }

    #[test]
    fn validates_all_extents_before_writing() {
        for extents in [vec![0, 1, 8, 1], vec![0, 1, i64::MAX, 1], vec![0, 1, 2]] {
            let mut output = Cursor::new(vec![9; 12]);
            assert!(write_extents(&mut output, 12, &extents, 4, None, || Ok(())).is_err());
            assert_eq!(output.into_inner(), vec![9; 12]);
        }
    }

    #[test]
    fn cancellation_is_bounded_by_chunk_size() {
        let mut output = Cursor::new(vec![9; 131072]);
        let mut calls = 0;
        let error = write_extents(&mut output, 131072, &[0, 32], 4096, None, || {
            calls += 1;
            if calls == 2 {
                Err(io::Error::other("Cancelled"))
            } else {
                Ok(())
            }
        })
        .unwrap_err();
        assert_eq!(error.to_string(), "Cancelled");
        assert!(output.get_ref()[..65536].iter().all(|&v| v == 0));
        assert!(output.get_ref()[65536..].iter().all(|&v| v == 9));
    }

    #[test]
    fn bounded_reader_preserves_next_blob() {
        let mut input = Cursor::new(vec![1, 2, 3, 4]);
        let mut data = Vec::new();
        BoundedReader::new(&mut input, 2)
            .unwrap()
            .read_to_end(&mut data)
            .unwrap();
        assert_eq!(data, [1, 2]);
        assert_eq!(input.position(), 2);
        assert!(BoundedReader::new(&mut input, -1).is_err());
    }

    #[test]
    fn truncated_bounded_blob_is_not_padding() {
        let mut input = Cursor::new(vec![1, 2, 3]);
        let mut bounded = BoundedReader::new(&mut input, 4).unwrap();
        let mut output = Cursor::new(vec![9; 4]);
        let error =
            write_extents(&mut output, 4, &[0, 1], 4, Some(&mut bounded), || Ok(())).unwrap_err();
        assert_eq!(error.to_string(), "Truncated operation blob");
    }
}
