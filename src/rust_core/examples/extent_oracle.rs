use kaorios_core::payload::write_extents;
use std::io::{self, BufRead, Cursor, Read};

fn main() {
    for line in io::stdin().lock().lines() {
        let fields: Vec<i64> = line
            .unwrap()
            .split_whitespace()
            .map(|value| value.parse().unwrap())
            .collect();
        let size = fields[0];
        let block = i32::try_from(fields[1]).unwrap();
        let length = fields[2];
        let mut output = Cursor::new(vec![9; size as usize]);
        let mut input = Cursor::new((0..length).map(|i| (i % 251) as u8).collect::<Vec<_>>());
        let stream = if length < 0 {
            None
        } else {
            Some(&mut input as &mut dyn Read)
        };
        let result = write_extents(&mut output, size, &fields[3..], block, stream, || Ok(()));
        print!("{} ", if result.is_ok() { "ok" } else { "error" });
        for byte in output.into_inner() {
            print!("{byte:02x}");
        }
        println!();
    }
}
