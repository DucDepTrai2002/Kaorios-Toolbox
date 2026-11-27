//! Authenticated NDJSON-over-UNIX-socket client for AweYukiSU `ksud` IPC.
//! Pure `std` implementation (zero external crate dependencies).

use std::fmt::Write as _;
use std::io::{BufRead, BufReader, Read, Write};
use std::os::unix::net::UnixStream;
use std::sync::atomic::{AtomicU64, Ordering};
use std::time::Duration;

/// Default `ksud` IPC UNIX stream socket path.
pub const DEFAULT_SOCKET_PATH: &str = "/dev/socket/aweyuki_ipc";

/// Current `HELPER_API_CONTRACT.md` version.
pub const API_VERSION_V1: u32 = 1;

/// Maximum NDJSON frame size (1 MiB, matching `ksud` IPC server limit).
pub const MAX_FRAME_BYTES: usize = 1024 * 1024;

/// Default socket read/write timeout.
pub const DEFAULT_TIMEOUT: Duration = Duration::from_millis(5_000);

static REQUEST_COUNTER: AtomicU64 = AtomicU64::new(1);

/// Generates a unique monotonic request identifier.
#[must_use]
pub fn next_request_id() -> String {
    let seq = REQUEST_COUNTER.fetch_add(1, Ordering::Relaxed);
    format!("kaorios-{seq}")
}

/// Stable IPC error codes matching `ksud` JSON-RPC + client transport errors.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum IpcErrorCode {
    Unauthorized,
    UnsupportedVersion,
    StaleGeneration,
    NotFound,
    PermissionDenied,
    InvalidParams,
    InternalError,
    Unavailable,
    Timeout,
    ProtocolError,
    Other(String, i32),
}

impl IpcErrorCode {
    #[must_use]
    pub fn as_str(&self) -> &str {
        match self {
            Self::Unauthorized => "UNAUTHORIZED",
            Self::UnsupportedVersion => "UNSUPPORTED_VERSION",
            Self::StaleGeneration => "STALE_GENERATION",
            Self::NotFound => "NOT_FOUND",
            Self::PermissionDenied => "PERMISSION_DENIED",
            Self::InvalidParams => "INVALID_PARAMS",
            Self::InternalError => "INTERNAL_ERROR",
            Self::Unavailable => "UNAVAILABLE",
            Self::Timeout => "TIMEOUT",
            Self::ProtocolError => "PROTOCOL_ERROR",
            Self::Other(code, _) => code.as_str(),
        }
    }

    #[must_use]
    pub fn numeric_code(&self) -> i32 {
        match self {
            Self::Unauthorized => -32001,
            Self::UnsupportedVersion => -32002,
            Self::StaleGeneration => -32003,
            Self::NotFound => -32004,
            Self::PermissionDenied => -32005,
            Self::Unavailable => -32010,
            Self::Timeout => -32011,
            Self::ProtocolError => -32012,
            Self::InvalidParams => -32602,
            Self::InternalError => -32603,
            Self::Other(_, num) => *num,
        }
    }

    #[must_use]
    pub fn from_wire(code: &str, numeric_code: Option<i32>) -> Self {
        match code {
            "UNAUTHORIZED" => Self::Unauthorized,
            "UNSUPPORTED_VERSION" => Self::UnsupportedVersion,
            "STALE_GENERATION" => Self::StaleGeneration,
            "NOT_FOUND" => Self::NotFound,
            "PERMISSION_DENIED" => Self::PermissionDenied,
            "INVALID_PARAMS" => Self::InvalidParams,
            "INTERNAL_ERROR" => Self::InternalError,
            "UNAVAILABLE" => Self::Unavailable,
            "TIMEOUT" => Self::Timeout,
            "PROTOCOL_ERROR" => Self::ProtocolError,
            _ => Self::Other(code.to_owned(), numeric_code.unwrap_or(-32000)),
        }
    }
}

/// Structured RPC error returned by `ksud` or synthesized on transport failure.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct RpcError {
    pub code: IpcErrorCode,
    pub numeric_code: i32,
    pub message: String,
}

impl RpcError {
    #[must_use]
    pub fn new(code: IpcErrorCode, message: impl Into<String>) -> Self {
        let numeric_code = code.numeric_code();
        Self {
            code,
            numeric_code,
            message: message.into(),
        }
    }

    #[must_use]
    pub fn to_json_string(&self) -> String {
        format!(
            "{{\"code\":{},\"numericCode\":{},\"message\":{}}}",
            json_string(self.code.as_str()),
            self.numeric_code,
            json_string(&self.message)
        )
    }
}

/// Structured JSON-RPC response envelope.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct RpcResponse {
    pub id: String,
    pub ok: bool,
    pub result: Option<JsonValue>,
    pub error: Option<RpcError>,
}

impl RpcResponse {
    #[must_use]
    pub fn err(id: impl Into<String>, code: IpcErrorCode, message: impl Into<String>) -> Self {
        Self {
            id: id.into(),
            ok: false,
            result: None,
            error: Some(RpcError::new(code, message)),
        }
    }

    /// Serializes this response into the canonical NDJSON envelope format.
    #[must_use]
    pub fn to_envelope_json(&self) -> String {
        let result_json = self
            .result
            .as_ref()
            .map_or_else(|| "null".to_owned(), JsonValue::to_json_string);
        let error_json = self
            .error
            .as_ref()
            .map_or_else(|| "null".to_owned(), RpcError::to_json_string);
        format!(
            "{{\"id\":{},\"ok\":{},\"result\":{},\"error\":{}}}",
            json_string(&self.id),
            self.ok,
            result_json,
            error_json
        )
    }
}

/// Minimal `std`-only JSON AST for validating and inspecting IPC payloads.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum JsonValue {
    Null,
    Bool(bool),
    Number(String),
    String(String),
    Array(Vec<JsonValue>),
    Object(Vec<(String, JsonValue)>),
}

impl JsonValue {
    /// Parses a JSON document with a bounded nesting depth.
    pub fn parse(input: &str) -> Result<Self, String> {
        let mut parser = JsonParser {
            bytes: input.as_bytes(),
            pos: 0,
        };
        let value = parser.parse_value(0)?;
        parser.skip_ws();
        if parser.pos != parser.bytes.len() {
            return Err("trailing characters after JSON value".to_owned());
        }
        Ok(value)
    }

    #[must_use]
    pub fn as_object(&self) -> Option<&[(String, JsonValue)]> {
        match self {
            Self::Object(entries) => Some(entries),
            _ => None,
        }
    }

    #[must_use]
    pub fn get(&self, key: &str) -> Option<&JsonValue> {
        self.as_object()?
            .iter()
            .find(|(k, _)| k == key)
            .map(|(_, v)| v)
    }

    #[must_use]
    pub fn as_str(&self) -> Option<&str> {
        match self {
            Self::String(s) => Some(s.as_str()),
            _ => None,
        }
    }

    #[must_use]
    pub fn as_bool(&self) -> Option<bool> {
        match self {
            Self::Bool(b) => Some(*b),
            _ => None,
        }
    }

    #[must_use]
    pub fn as_i64(&self) -> Option<i64> {
        match self {
            Self::Number(raw) => raw.parse::<i64>().ok(),
            _ => None,
        }
    }

    #[must_use]
    pub fn to_json_string(&self) -> String {
        let mut out = String::new();
        self.write_json(&mut out);
        out
    }

    fn write_json(&self, out: &mut String) {
        match self {
            Self::Null => out.push_str("null"),
            Self::Bool(b) => out.push_str(if *b { "true" } else { "false" }),
            Self::Number(n) => out.push_str(n),
            Self::String(s) => push_json_string(out, s),
            Self::Array(items) => {
                out.push('[');
                for (i, item) in items.iter().enumerate() {
                    if i > 0 {
                        out.push(',');
                    }
                    item.write_json(out);
                }
                out.push(']');
            }
            Self::Object(entries) => {
                out.push('{');
                for (i, (k, v)) in entries.iter().enumerate() {
                    if i > 0 {
                        out.push(',');
                    }
                    push_json_string(out, k);
                    out.push(':');
                    v.write_json(out);
                }
                out.push('}');
            }
        }
    }
}

fn push_json_string(out: &mut String, s: &str) {
    out.push('"');
    for ch in s.chars() {
        match ch {
            '"' => out.push_str("\\\""),
            '\\' => out.push_str("\\\\"),
            '\x08' => out.push_str("\\b"),
            '\x0c' => out.push_str("\\f"),
            '\n' => out.push_str("\\n"),
            '\r' => out.push_str("\\r"),
            '\t' => out.push_str("\\t"),
            c if (c as u32) < 0x20 => {
                let _ = write!(out, "\\u{:04x}", c as u32);
            }
            c => out.push(c),
        }
    }
    out.push('"');
}

#[must_use]
pub fn json_string(s: &str) -> String {
    let mut out = String::with_capacity(s.len() + 2);
    push_json_string(&mut out, s);
    out
}

struct JsonParser<'a> {
    bytes: &'a [u8],
    pos: usize,
}

impl<'a> JsonParser<'a> {
    const MAX_DEPTH: usize = 64;

    fn skip_ws(&mut self) {
        while self.pos < self.bytes.len() && self.bytes[self.pos].is_ascii_whitespace() {
            self.pos += 1;
        }
    }

    fn peek(&self) -> Option<u8> {
        self.bytes.get(self.pos).copied()
    }

    fn next(&mut self) -> Option<u8> {
        let b = self.peek()?;
        self.pos += 1;
        Some(b)
    }

    fn parse_value(&mut self, depth: usize) -> Result<JsonValue, String> {
        if depth > Self::MAX_DEPTH {
            return Err("JSON nesting depth exceeded".to_owned());
        }
        self.skip_ws();
        match self.peek() {
            Some(b'n') => self.parse_literal(b"null", JsonValue::Null),
            Some(b't') => self.parse_literal(b"true", JsonValue::Bool(true)),
            Some(b'f') => self.parse_literal(b"false", JsonValue::Bool(false)),
            Some(b'"') => self.parse_string().map(JsonValue::String),
            Some(b'[') => self.parse_array(depth + 1),
            Some(b'{') => self.parse_object(depth + 1),
            Some(b'-' | b'0'..=b'9') => self.parse_number(),
            _ => Err(format!("unexpected byte at offset {}", self.pos)),
        }
    }

    fn parse_literal(&mut self, expected: &[u8], val: JsonValue) -> Result<JsonValue, String> {
        if self.bytes[self.pos..].starts_with(expected) {
            self.pos += expected.len();
            Ok(val)
        } else {
            Err(format!("invalid literal at offset {}", self.pos))
        }
    }

    fn parse_string(&mut self) -> Result<String, String> {
        if self.next() != Some(b'"') {
            return Err("expected '\"'".to_owned());
        }
        let mut out = String::new();
        loop {
            let Some(b) = self.next() else {
                return Err("unterminated JSON string".to_owned());
            };
            match b {
                b'"' => return Ok(out),
                b'\\' => {
                    let Some(esc) = self.next() else {
                        return Err("unterminated escape".to_owned());
                    };
                    match esc {
                        b'"' => out.push('"'),
                        b'\\' => out.push('\\'),
                        b'/' => out.push('/'),
                        b'b' => out.push('\x08'),
                        b'f' => out.push('\x0c'),
                        b'n' => out.push('\n'),
                        b'r' => out.push('\r'),
                        b't' => out.push('\t'),
                        b'u' => {
                            let code = self.parse_hex4()?;
                            if (0xD800..=0xDBFF).contains(&code) {
                                if !self.bytes[self.pos..].starts_with(b"\\u") {
                                    return Err("missing low surrogate".to_owned());
                                }
                                self.pos += 2;
                                let low = self.parse_hex4()?;
                                if !(0xDC00..=0xDFFF).contains(&low) {
                                    return Err("invalid low surrogate".to_owned());
                                }
                                let cp = 0x10000
                                    + ((u32::from(code) - 0xD800) << 10)
                                    + (u32::from(low) - 0xDC00);
                                let ch = char::from_u32(cp)
                                    .ok_or_else(|| "invalid unicode scalar".to_owned())?;
                                out.push(ch);
                            } else {
                                let ch = char::from_u32(u32::from(code))
                                    .ok_or_else(|| "invalid unicode scalar".to_owned())?;
                                out.push(ch);
                            }
                        }
                        _ => return Err(format!("invalid escape '\\{}'", esc as char)),
                    }
                }
                0x00..=0x1F => return Err("unescaped control char in JSON string".to_owned()),
                _ => {
                    // Rewind 1 byte and decode UTF-8 char.
                    self.pos -= 1;
                    let rest = std::str::from_utf8(&self.bytes[self.pos..])
                        .map_err(|_| "invalid UTF-8 in JSON string".to_owned())?;
                    let ch = rest
                        .chars()
                        .next()
                        .ok_or_else(|| "unexpected EOF in string".to_owned())?;
                    out.push(ch);
                    self.pos += ch.len_utf8();
                }
            }
        }
    }

    fn parse_hex4(&mut self) -> Result<u16, String> {
        if self.pos + 4 > self.bytes.len() {
            return Err("truncated \\uXXXX escape".to_owned());
        }
        let hex = std::str::from_utf8(&self.bytes[self.pos..self.pos + 4])
            .map_err(|_| "invalid hex escape".to_owned())?;
        let val = u16::from_str_radix(hex, 16).map_err(|_| "invalid hex escape".to_owned())?;
        self.pos += 4;
        Ok(val)
    }

    fn parse_number(&mut self) -> Result<JsonValue, String> {
        let start = self.pos;
        if self.peek() == Some(b'-') {
            self.pos += 1;
        }
        match self.peek() {
            Some(b'0') => self.pos += 1,
            Some(b'1'..=b'9') => {
                while matches!(self.peek(), Some(b'0'..=b'9')) {
                    self.pos += 1;
                }
            }
            _ => return Err("invalid JSON number".to_owned()),
        }
        if self.peek() == Some(b'.') {
            self.pos += 1;
            if !matches!(self.peek(), Some(b'0'..=b'9')) {
                return Err("invalid JSON fraction".to_owned());
            }
            while matches!(self.peek(), Some(b'0'..=b'9')) {
                self.pos += 1;
            }
        }
        if matches!(self.peek(), Some(b'e' | b'E')) {
            self.pos += 1;
            if matches!(self.peek(), Some(b'+' | b'-')) {
                self.pos += 1;
            }
            if !matches!(self.peek(), Some(b'0'..=b'9')) {
                return Err("invalid JSON exponent".to_owned());
            }
            while matches!(self.peek(), Some(b'0'..=b'9')) {
                self.pos += 1;
            }
        }
        let raw = std::str::from_utf8(&self.bytes[start..self.pos])
            .map_err(|_| "invalid UTF-8 in number".to_owned())?;
        Ok(JsonValue::Number(raw.to_owned()))
    }

    fn parse_array(&mut self, depth: usize) -> Result<JsonValue, String> {
        self.pos += 1; // '['
        let mut items = Vec::new();
        self.skip_ws();
        if self.peek() == Some(b']') {
            self.pos += 1;
            return Ok(JsonValue::Array(items));
        }
        loop {
            items.push(self.parse_value(depth)?);
            self.skip_ws();
            match self.next() {
                Some(b',') => continue,
                Some(b']') => return Ok(JsonValue::Array(items)),
                _ => return Err("expected ',' or ']' in array".to_owned()),
            }
        }
    }

    fn parse_object(&mut self, depth: usize) -> Result<JsonValue, String> {
        self.pos += 1; // '{'
        let mut entries = Vec::new();
        self.skip_ws();
        if self.peek() == Some(b'}') {
            self.pos += 1;
            return Ok(JsonValue::Object(entries));
        }
        loop {
            self.skip_ws();
            let key = self.parse_string()?;
            self.skip_ws();
            if self.next() != Some(b':') {
                return Err("expected ':' in object".to_owned());
            }
            let val = self.parse_value(depth)?;
            entries.push((key, val));
            self.skip_ws();
            match self.next() {
                Some(b',') => continue,
                Some(b'}') => return Ok(JsonValue::Object(entries)),
                _ => return Err("expected ',' or '}' in object".to_owned()),
            }
        }
    }
}

/// UNIX domain socket client for `ksud` IPC.
#[derive(Debug, Clone)]
pub struct IpcClient {
    socket_path: String,
    timeout: Duration,
}

impl Default for IpcClient {
    fn default() -> Self {
        Self::new(DEFAULT_SOCKET_PATH)
    }
}

impl IpcClient {
    #[must_use]
    pub fn new(socket_path: impl Into<String>) -> Self {
        let raw = socket_path.into();
        let trimmed = raw.trim();
        Self {
            socket_path: if trimmed.is_empty() {
                DEFAULT_SOCKET_PATH.to_owned()
            } else {
                trimmed.to_owned()
            },
            timeout: DEFAULT_TIMEOUT,
        }
    }

    #[must_use]
    pub fn with_timeout(mut self, timeout: Duration) -> Self {
        self.timeout = timeout;
        self
    }

    #[must_use]
    pub fn socket_path(&self) -> &str {
        &self.socket_path
    }

    /// Probes whether the `ksud` UNIX socket is connectable.
    #[must_use]
    pub fn probe(&self) -> bool {
        UnixStream::connect(&self.socket_path).is_ok()
    }

    /// Sends a JSON-RPC request over NDJSON and returns the parsed `RpcResponse`.
    #[must_use]
    pub fn call_raw(
        &self,
        method: &str,
        api_version: u32,
        params_json: &str,
        request_id: Option<&str>,
    ) -> RpcResponse {
        let id = match request_id {
            Some(s) if !s.trim().is_empty() => s.trim().to_owned(),
            _ => next_request_id(),
        };

        if method.trim().is_empty() {
            return RpcResponse::err(id, IpcErrorCode::InvalidParams, "method must not be empty");
        }

        let trimmed_params = params_json.trim();
        let normalized_params = if trimmed_params.is_empty() {
            "{}".to_owned()
        } else {
            match JsonValue::parse(trimmed_params) {
                Ok(val) if val.as_object().is_some() => val.to_json_string(),
                Ok(_) => {
                    return RpcResponse::err(
                        id,
                        IpcErrorCode::InvalidParams,
                        "params must be a JSON object",
                    );
                }
                Err(e) => {
                    return RpcResponse::err(
                        id,
                        IpcErrorCode::InvalidParams,
                        format!("invalid params JSON: {e}"),
                    );
                }
            }
        };

        let frame = format!(
            "{{\"id\":{},\"method\":{},\"apiVersion\":{},\"params\":{}}}\n",
            json_string(&id),
            json_string(method.trim()),
            api_version,
            normalized_params
        );

        if frame.len() > MAX_FRAME_BYTES {
            return RpcResponse::err(
                id,
                IpcErrorCode::InvalidParams,
                "request exceeds 1 MiB frame limit",
            );
        }

        let mut stream = match UnixStream::connect(&self.socket_path) {
            Ok(s) => s,
            Err(e) => return RpcResponse::err(id, map_io_error(&e), e.to_string()),
        };

        let _ = stream.set_read_timeout(Some(self.timeout));
        let _ = stream.set_write_timeout(Some(self.timeout));

        if let Err(e) = stream
            .write_all(frame.as_bytes())
            .and_then(|()| stream.flush())
        {
            return RpcResponse::err(id, map_io_error(&e), e.to_string());
        }

        let mut reader = BufReader::new(stream).take((MAX_FRAME_BYTES + 1) as u64);
        let mut line = String::new();
        match reader.read_line(&mut line) {
            Ok(0) => {
                return RpcResponse::err(
                    id,
                    IpcErrorCode::ProtocolError,
                    "IPC server closed connection without a response",
                );
            }
            Ok(n) if n > MAX_FRAME_BYTES || !line.ends_with('\n') => {
                return RpcResponse::err(
                    id,
                    IpcErrorCode::ProtocolError,
                    "response exceeds 1 MiB frame limit or is missing newline",
                );
            }
            Ok(_) => {}
            Err(e) => return RpcResponse::err(id, map_io_error(&e), e.to_string()),
        }

        parse_response_line(&id, line.trim_end_matches(['\r', '\n']))
    }

    /// Convenience wrapper returning the normalized JSON envelope string.
    #[must_use]
    pub fn call_json_envelope(
        &self,
        method: &str,
        api_version: u32,
        params_json: &str,
        request_id: Option<&str>,
    ) -> String {
        self.call_raw(method, api_version, params_json, request_id)
            .to_envelope_json()
    }

    // -------------------------------------------------------------------------
    // HELPER_API_CONTRACT.md v1 methods
    // -------------------------------------------------------------------------

    #[must_use]
    pub fn get_capabilities(&self, api_version: u32) -> RpcResponse {
        self.call_raw("getCapabilities", api_version, "{}", None)
    }

    #[must_use]
    pub fn get_status(&self, probe: bool) -> RpcResponse {
        let params = format!("{{\"probe\":{probe}}}");
        self.call_raw("getStatus", API_VERSION_V1, &params, None)
    }

    #[must_use]
    pub fn apply_configuration(
        &self,
        request_id: &str,
        expected_generation: i64,
        desired_generation: i64,
        configuration_json: &str,
    ) -> RpcResponse {
        let config_val = match JsonValue::parse(configuration_json.trim()) {
            Ok(val) if val.as_object().is_some() => val.to_json_string(),
            Ok(_) => {
                return RpcResponse::err(
                    request_id,
                    IpcErrorCode::InvalidParams,
                    "configuration must be a JSON object",
                );
            }
            Err(e) => {
                return RpcResponse::err(
                    request_id,
                    IpcErrorCode::InvalidParams,
                    format!("invalid configuration JSON: {e}"),
                );
            }
        };
        let params = format!(
            "{{\"requestId\":{},\"expectedGeneration\":{},\"desiredGeneration\":{},\"configuration\":{}}}",
            json_string(request_id),
            expected_generation,
            desired_generation,
            config_val
        );
        self.call_raw(
            "applyConfiguration",
            API_VERSION_V1,
            &params,
            Some(request_id),
        )
    }

    #[must_use]
    pub fn diagnostics(&self, fresh_probe: bool) -> RpcResponse {
        let params = format!("{{\"freshProbe\":{fresh_probe}}}");
        self.call_raw("diagnostics", API_VERSION_V1, &params, None)
    }

    // -------------------------------------------------------------------------
    // Typed KSU RPCs
    // -------------------------------------------------------------------------

    #[must_use]
    pub fn feature_get(&self, id: &str) -> RpcResponse {
        let params = format!("{{\"id\":{}}}", json_string(id));
        self.call_raw("feature.get", API_VERSION_V1, &params, None)
    }

    #[must_use]
    pub fn feature_set(&self, id: &str, value: i64) -> RpcResponse {
        let params = format!("{{\"id\":{},\"value\":{}}}", json_string(id), value);
        self.call_raw("feature.set", API_VERSION_V1, &params, None)
    }

    #[must_use]
    pub fn feature_list(&self) -> RpcResponse {
        self.call_raw("feature.list", API_VERSION_V1, "{}", None)
    }

    #[must_use]
    pub fn module_list(&self) -> RpcResponse {
        self.call_raw("module.list", API_VERSION_V1, "{}", None)
    }

    #[must_use]
    pub fn module_enable(&self, id: &str) -> RpcResponse {
        let params = format!("{{\"id\":{}}}", json_string(id));
        self.call_raw("module.enable", API_VERSION_V1, &params, None)
    }

    #[must_use]
    pub fn module_disable(&self, id: &str) -> RpcResponse {
        let params = format!("{{\"id\":{}}}", json_string(id));
        self.call_raw("module.disable", API_VERSION_V1, &params, None)
    }

    #[must_use]
    pub fn module_uninstall(&self, id: &str) -> RpcResponse {
        let params = format!("{{\"id\":{}}}", json_string(id));
        self.call_raw("module.uninstall", API_VERSION_V1, &params, None)
    }

    #[must_use]
    pub fn module_install(&self, zip_path: &str) -> RpcResponse {
        let params = format!("{{\"zipPath\":{}}}", json_string(zip_path));
        self.call_raw("module.install", API_VERSION_V1, &params, None)
    }

    #[must_use]
    pub fn module_action(&self, id: &str) -> RpcResponse {
        let params = format!("{{\"id\":{}}}", json_string(id));
        self.call_raw("module.action", API_VERSION_V1, &params, None)
    }

    #[must_use]
    pub fn profile_get(&self, kind: &str, id: &str) -> RpcResponse {
        let params = format!(
            "{{\"kind\":{},\"id\":{}}}",
            json_string(kind),
            json_string(id)
        );
        self.call_raw("profile.get", API_VERSION_V1, &params, None)
    }

    #[must_use]
    pub fn profile_set(&self, kind: &str, id: &str, content: &str) -> RpcResponse {
        let params = format!(
            "{{\"kind\":{},\"id\":{},\"content\":{}}}",
            json_string(kind),
            json_string(id),
            json_string(content)
        );
        self.call_raw("profile.set", API_VERSION_V1, &params, None)
    }

    #[must_use]
    pub fn profile_list_templates(&self) -> RpcResponse {
        self.call_raw("profile.listTemplates", API_VERSION_V1, "{}", None)
    }

    #[must_use]
    pub fn profile_delete_template(&self, id: &str) -> RpcResponse {
        let params = format!("{{\"id\":{}}}", json_string(id));
        self.call_raw("profile.deleteTemplate", API_VERSION_V1, &params, None)
    }

    #[must_use]
    pub fn allowlist_get(&self, allow: bool) -> RpcResponse {
        let params = format!("{{\"allow\":{allow}}}");
        self.call_raw("allowlist.get", API_VERSION_V1, &params, None)
    }

    #[must_use]
    pub fn umount_list(&self) -> RpcResponse {
        self.call_raw("umount.list", API_VERSION_V1, "{}", None)
    }

    #[must_use]
    pub fn umount_add(&self, path: &str, flags: i32) -> RpcResponse {
        let params = format!("{{\"path\":{},\"flags\":{}}}", json_string(path), flags);
        self.call_raw("umount.add", API_VERSION_V1, &params, None)
    }

    #[must_use]
    pub fn umount_del(&self, path: &str) -> RpcResponse {
        let params = format!("{{\"path\":{}}}", json_string(path));
        self.call_raw("umount.del", API_VERSION_V1, &params, None)
    }

    #[must_use]
    pub fn resetprop_get(&self, name: &str) -> RpcResponse {
        let params = format!("{{\"name\":{}}}", json_string(name));
        self.call_raw("resetprop.get", API_VERSION_V1, &params, None)
    }

    #[must_use]
    pub fn resetprop_set(&self, name: &str, value: &str) -> RpcResponse {
        let params = format!(
            "{{\"name\":{},\"value\":{}}}",
            json_string(name),
            json_string(value)
        );
        self.call_raw("resetprop.set", API_VERSION_V1, &params, None)
    }
}

fn map_io_error(err: &std::io::Error) -> IpcErrorCode {
    use std::io::ErrorKind;
    match err.kind() {
        ErrorKind::TimedOut | ErrorKind::WouldBlock => IpcErrorCode::Timeout,
        ErrorKind::PermissionDenied
        | ErrorKind::NotFound
        | ErrorKind::ConnectionRefused
        | ErrorKind::ConnectionReset
        | ErrorKind::BrokenPipe => IpcErrorCode::Unavailable,
        _ => IpcErrorCode::Unavailable,
    }
}

fn parse_response_line(expected_id: &str, line: &str) -> RpcResponse {
    let parsed = match JsonValue::parse(line) {
        Ok(v) => v,
        Err(e) => {
            return RpcResponse::err(
                expected_id,
                IpcErrorCode::ProtocolError,
                format!("malformed JSON response: {e}"),
            );
        }
    };
    if parsed.as_object().is_none() {
        return RpcResponse::err(
            expected_id,
            IpcErrorCode::ProtocolError,
            "response envelope must be a JSON object",
        );
    }

    let resp_id = parsed
        .get("id")
        .and_then(JsonValue::as_str)
        .unwrap_or(expected_id);
    if !resp_id.is_empty() && resp_id != expected_id {
        return RpcResponse::err(
            expected_id,
            IpcErrorCode::ProtocolError,
            format!("response id mismatch: expected '{expected_id}', got '{resp_id}'"),
        );
    }

    let Some(ok) = parsed.get("ok").and_then(JsonValue::as_bool) else {
        return RpcResponse::err(
            expected_id,
            IpcErrorCode::ProtocolError,
            "response missing boolean 'ok' field",
        );
    };

    if ok {
        let result = parsed
            .get("result")
            .cloned()
            .filter(|v| !matches!(v, JsonValue::Null));
        return RpcResponse {
            id: expected_id.to_owned(),
            ok: true,
            result,
            error: None,
        };
    }

    let err_obj = parsed.get("error");
    let code_str = err_obj
        .and_then(|e| e.get("code"))
        .and_then(JsonValue::as_str)
        .unwrap_or("INTERNAL_ERROR");
    let numeric = err_obj
        .and_then(|e| e.get("numericCode"))
        .and_then(JsonValue::as_i64)
        .and_then(|n| i32::try_from(n).ok());
    let message = err_obj
        .and_then(|e| e.get("message"))
        .and_then(JsonValue::as_str)
        .unwrap_or("IPC request failed")
        .to_owned();

    let code = IpcErrorCode::from_wire(code_str, numeric);
    let numeric_code = numeric.unwrap_or_else(|| code.numeric_code());

    RpcResponse {
        id: expected_id.to_owned(),
        ok: false,
        result: None,
        error: Some(RpcError {
            code,
            numeric_code,
            message,
        }),
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::collections::HashMap;
    use std::os::unix::net::UnixListener;
    use std::path::PathBuf;
    use std::sync::{Arc, Mutex};
    use std::thread;

    struct TempSocket {
        path: PathBuf,
    }

    impl TempSocket {
        fn new(name: &str) -> Self {
            let seq = REQUEST_COUNTER.fetch_add(1, Ordering::Relaxed);
            let mut path = std::env::temp_dir();
            path.push(format!(
                "kaorios_ipc_test_{}_{}_{}.sock",
                name,
                std::process::id(),
                seq
            ));
            let _ = std::fs::remove_file(&path);
            Self { path }
        }
    }

    impl Drop for TempSocket {
        fn drop(&mut self) {
            let _ = std::fs::remove_file(&self.path);
        }
    }

    #[derive(Default)]
    struct MockState {
        generation: i64,
        applied_count: usize,
        idempotency_cache: HashMap<String, String>,
    }

    fn spawn_mock_server(
        path: &std::path::Path,
        max_requests: usize,
        unauthorized: bool,
    ) -> (Arc<Mutex<MockState>>, thread::JoinHandle<()>) {
        let listener = UnixListener::bind(path).expect("bind mock unix socket");
        let state = Arc::new(Mutex::new(MockState {
            generation: 1,
            applied_count: 0,
            idempotency_cache: HashMap::new(),
        }));
        let state_ref = Arc::clone(&state);

        let handle = thread::spawn(move || {
            for _ in 0..max_requests {
                let Ok((mut stream, _)) = listener.accept() else {
                    break;
                };
                let mut reader = BufReader::new(stream.try_clone().expect("clone stream"));
                let mut line = String::new();
                if reader.read_line(&mut line).unwrap_or(0) == 0 {
                    continue;
                }
                let req = JsonValue::parse(line.trim_end()).expect("valid request JSON");
                let id = req
                    .get("id")
                    .and_then(JsonValue::as_str)
                    .unwrap_or("")
                    .to_owned();
                let method = req.get("method").and_then(JsonValue::as_str).unwrap_or("");
                let api_ver = req
                    .get("apiVersion")
                    .and_then(JsonValue::as_i64)
                    .unwrap_or(0);

                if unauthorized {
                    let resp = format!(
                        "{{\"id\":{},\"ok\":false,\"result\":null,\"error\":{{\"code\":\"UNAUTHORIZED\",\"numericCode\":-32001,\"message\":\"caller not in companion allowlist\"}}}}\n",
                        json_string(&id)
                    );
                    let _ = stream.write_all(resp.as_bytes());
                    continue;
                }

                if api_ver != 1 {
                    let resp = format!(
                        "{{\"id\":{},\"ok\":false,\"result\":null,\"error\":{{\"code\":\"UNSUPPORTED_VERSION\",\"numericCode\":-32002,\"message\":\"unsupported apiVersion\"}}}}\n",
                        json_string(&id)
                    );
                    let _ = stream.write_all(resp.as_bytes());
                    continue;
                }

                let resp = match method {
                    "getCapabilities" => format!(
                        "{{\"id\":{},\"ok\":true,\"result\":{{\"apiVersion\":1,\"helperVersion\":\"1.0.0\",\"supportedOperations\":[\"getCapabilities\",\"getStatus\",\"applyConfiguration\",\"diagnostics\"],\"supportedAbi\":[\"arm64-v8a\"]}},\"error\":null}}\n",
                        json_string(&id)
                    ),
                    "getStatus" => {
                        let st = state_ref.lock().unwrap();
                        format!(
                            "{{\"id\":{},\"ok\":true,\"result\":{{\"availability\":\"READY\",\"moduleLoaded\":true,\"processHooked\":true,\"appliedGeneration\":{},\"errorCode\":null}},\"error\":null}}\n",
                            json_string(&id),
                            st.generation
                        )
                    }
                    "diagnostics" => format!(
                        "{{\"id\":{},\"ok\":true,\"result\":{{\"availability\":\"READY\",\"freshProbe\":true,\"apiVersion\":1}},\"error\":null}}\n",
                        json_string(&id)
                    ),
                    "applyConfiguration" => {
                        let params = req.get("params").unwrap();
                        let req_id = params
                            .get("requestId")
                            .and_then(JsonValue::as_str)
                            .unwrap_or("");
                        let expected_gen = params
                            .get("expectedGeneration")
                            .and_then(JsonValue::as_i64)
                            .unwrap_or(-1);
                        let desired_gen = params
                            .get("desiredGeneration")
                            .and_then(JsonValue::as_i64)
                            .unwrap_or(-1);

                        let mut st = state_ref.lock().unwrap();
                        if let Some(cached) = st.idempotency_cache.get(req_id).cloned() {
                            format!(
                                "{{\"id\":{},\"ok\":true,\"result\":{},\"error\":null}}\n",
                                json_string(&id),
                                cached
                            )
                        } else if expected_gen != st.generation {
                            format!(
                                "{{\"id\":{},\"ok\":false,\"result\":null,\"error\":{{\"code\":\"STALE_GENERATION\",\"numericCode\":-32003,\"message\":\"expected generation {} != current {}\"}}}}\n",
                                json_string(&id),
                                expected_gen,
                                st.generation
                            )
                        } else {
                            st.generation = desired_gen;
                            st.applied_count += 1;
                            let result_json = format!(
                                "{{\"requestId\":{},\"appliedGeneration\":{},\"success\":true,\"errorCode\":null}}",
                                json_string(req_id),
                                st.generation
                            );
                            st.idempotency_cache
                                .insert(req_id.to_owned(), result_json.clone());
                            format!(
                                "{{\"id\":{},\"ok\":true,\"result\":{},\"error\":null}}\n",
                                json_string(&id),
                                result_json
                            )
                        }
                    }
                    "feature.get" => format!(
                        "{{\"id\":{},\"ok\":true,\"result\":{{\"id\":\"su_compat\",\"value\":1,\"supported\":true}},\"error\":null}}\n",
                        json_string(&id)
                    ),
                    "module.list" => format!(
                        "{{\"id\":{},\"ok\":true,\"result\":{{\"modules\":[{{\"id\":\"kaorioshelper\",\"enabled\":true}}]}},\"error\":null}}\n",
                        json_string(&id)
                    ),
                    "resetprop.get" => format!(
                        "{{\"id\":{},\"ok\":false,\"result\":null,\"error\":{{\"code\":\"NOT_FOUND\",\"numericCode\":-32004,\"message\":\"property not found\"}}}}\n",
                        json_string(&id)
                    ),
                    _ => format!(
                        "{{\"id\":{},\"ok\":false,\"result\":null,\"error\":{{\"code\":\"NOT_FOUND\",\"numericCode\":-32004,\"message\":\"unknown method\"}}}}\n",
                        json_string(&id)
                    ),
                };
                let _ = stream.write_all(resp.as_bytes());
            }
        });

        (state, handle)
    }

    #[test]
    fn test_missing_socket_returns_unavailable() {
        let client = IpcClient::new("/tmp/kaorios_nonexistent_socket_99999.sock");
        assert!(!client.probe());
        let resp = client.get_capabilities(1);
        assert!(!resp.ok);
        let err = resp.error.expect("expected error");
        assert_eq!(err.code, IpcErrorCode::Unavailable);
        assert_eq!(err.numeric_code, -32010);
    }

    #[test]
    fn test_unsupported_version_error() {
        let sock = TempSocket::new("unsupported_ver");
        let (_state, handle) = spawn_mock_server(&sock.path, 1, false);
        let client = IpcClient::new(sock.path.to_string_lossy().into_owned());
        let resp = client.get_capabilities(2);
        assert!(!resp.ok);
        let err = resp.error.expect("expected error");
        assert_eq!(err.code, IpcErrorCode::UnsupportedVersion);
        assert_eq!(err.numeric_code, -32002);
        handle.join().unwrap();
    }

    #[test]
    fn test_unauthorized_error() {
        let sock = TempSocket::new("unauthorized");
        let (_state, handle) = spawn_mock_server(&sock.path, 1, true);
        let client = IpcClient::new(sock.path.to_string_lossy().into_owned());
        let resp = client.get_status(true);
        assert!(!resp.ok);
        let err = resp.error.expect("expected error");
        assert_eq!(err.code, IpcErrorCode::Unauthorized);
        assert_eq!(err.numeric_code, -32001);
        handle.join().unwrap();
    }

    #[test]
    fn test_generation_mismatch_and_request_id_idempotency() {
        let sock = TempSocket::new("gen_idempotency");
        let (state, handle) = spawn_mock_server(&sock.path, 3, false);
        let client = IpcClient::new(sock.path.to_string_lossy().into_owned());

        // 1. Stale generation (expected 0, server at 1) -> STALE_GENERATION (-32003)
        let stale = client.apply_configuration("req-1", 0, 2, "{\"kaorios_pif_json\":\"{}\"}");
        assert!(!stale.ok);
        let err = stale.error.expect("expected stale generation error");
        assert_eq!(err.code, IpcErrorCode::StaleGeneration);
        assert_eq!(err.numeric_code, -32003);

        // 2. Matching generation (expected 1, desired 2) -> success, applied_count == 1
        let ok1 = client.apply_configuration("req-2", 1, 2, "{\"kaorios_pif_json\":\"{}\"}");
        assert!(ok1.ok);
        assert_eq!(
            ok1.result
                .as_ref()
                .and_then(|r| r.get("appliedGeneration"))
                .and_then(JsonValue::as_i64),
            Some(2)
        );
        assert_eq!(state.lock().unwrap().applied_count, 1);

        // 3. Repeated requestId "req-2" -> idempotent success, applied_count still 1
        let ok2 = client.apply_configuration("req-2", 1, 2, "{\"kaorios_pif_json\":\"{}\"}");
        assert!(ok2.ok);
        assert_eq!(
            ok2.result
                .as_ref()
                .and_then(|r| r.get("appliedGeneration"))
                .and_then(JsonValue::as_i64),
            Some(2)
        );
        assert_eq!(state.lock().unwrap().applied_count, 1);

        handle.join().unwrap();
    }

    #[test]
    fn test_ksu_rpcs_and_not_found() {
        let sock = TempSocket::new("ksu_rpcs");
        let (_state, handle) = spawn_mock_server(&sock.path, 4, false);
        let client = IpcClient::new(sock.path.to_string_lossy().into_owned());

        assert!(client.probe());
        let feat = client.feature_get("su_compat");
        assert!(feat.ok);
        assert_eq!(
            feat.result
                .as_ref()
                .and_then(|r| r.get("value"))
                .and_then(JsonValue::as_i64),
            Some(1)
        );

        let mods = client.module_list();
        assert!(mods.ok);

        let prop = client.resetprop_get("ro.missing.prop");
        assert!(!prop.ok);
        let err = prop.error.expect("expected not found");
        assert_eq!(err.code, IpcErrorCode::NotFound);
        assert_eq!(err.numeric_code, -32004);

        handle.join().unwrap();
    }

    #[test]
    fn test_malformed_server_response_yields_protocol_error() {
        let sock = TempSocket::new("malformed");
        let listener = UnixListener::bind(&sock.path).unwrap();
        let handle = thread::spawn(move || {
            let (mut stream, _) = listener.accept().unwrap();
            let mut reader = BufReader::new(stream.try_clone().unwrap());
            let mut line = String::new();
            let _ = reader.read_line(&mut line);
            let _ = stream.write_all(b"{not-valid-json\n");
        });

        let client = IpcClient::new(sock.path.to_string_lossy().into_owned());
        let resp = client.diagnostics(true);
        assert!(!resp.ok);
        assert_eq!(resp.error.unwrap().code, IpcErrorCode::ProtocolError);
        handle.join().unwrap();
    }

    #[test]
    fn test_json_string_escaping_and_surrogates() {
        let parsed =
            JsonValue::parse("{\"msg\":\"hello\\n\\\"world\\\" \\uD83D\\uDE00\"}").unwrap();
        assert_eq!(
            parsed.get("msg").and_then(JsonValue::as_str),
            Some("hello\n\"world\" 😀")
        );
    }
}
