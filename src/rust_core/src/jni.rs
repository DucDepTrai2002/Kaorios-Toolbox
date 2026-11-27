//! JNI bridge implementation for com.kousei.kaorios.nativebridge.NativeToolbox.
//! Provides both dynamic registration (JNI_OnLoad) and unmangled static exports.
//! All native functions are guarded by `std::panic::catch_unwind` boundaries.

use std::ffi::{CStr, c_char, c_void};
use std::marker::PhantomData;
use std::panic::{AssertUnwindSafe, catch_unwind};
use std::ptr;

use crate::ipc::{self, IpcClient};
use crate::toolbox;

pub type Jint = i32;
pub type Jsize = i32;
pub type Jboolean = u8;
pub type Jbyte = i8;

pub const JNI_FALSE: Jboolean = 0;
pub const JNI_TRUE: Jboolean = 1;
pub const JNI_OK: Jint = 0;
pub const JNI_ERR: Jint = -1;
pub const JNI_VERSION_1_6: Jint = 0x00010006;

pub type Jobject = *mut c_void;
pub type Jclass = Jobject;
pub type Jstring = Jobject;
pub type Jarray = Jobject;
pub type JbyteArray = Jobject;
pub type JobjectArray = Jobject;

#[repr(C)]
#[derive(Debug, Clone, Copy)]
pub struct JNINativeMethod {
    pub name: *const c_char,
    pub signature: *const c_char,
    pub fn_ptr: *mut c_void,
}

unsafe impl Sync for JNINativeMethod {}
unsafe impl Send for JNINativeMethod {}

#[repr(C)]
pub struct JNINativeInterface {
    pub table: [*const (); 235],
}

#[repr(C)]
pub struct JNIInvokeInterface {
    pub table: [*const (); 8],
}

pub type JNIEnvPtr = *mut *const JNINativeInterface;
pub type JavaVMPtr = *mut *const JNIInvokeInterface;

struct Env<'a> {
    ptr: JNIEnvPtr,
    _marker: PhantomData<&'a ()>,
}

impl<'a> Env<'a> {
    #[inline]
    unsafe fn from_raw(ptr: JNIEnvPtr) -> Option<Self> {
        if ptr.is_null() || unsafe { (*ptr).is_null() } {
            None
        } else {
            Some(Self {
                ptr,
                _marker: PhantomData,
            })
        }
    }

    unsafe fn exception_pending(&self) -> bool {
        let f: unsafe extern "C" fn(JNIEnvPtr) -> Jboolean =
            unsafe { std::mem::transmute((*(*self.ptr)).table[228]) };
        unsafe { f(self.ptr) != JNI_FALSE }
    }

    unsafe fn find_class(&self, name: &CStr) -> Option<Jclass> {
        let f: unsafe extern "C" fn(JNIEnvPtr, *const c_char) -> Jclass =
            unsafe { std::mem::transmute((*(*self.ptr)).table[6]) };
        let res = unsafe { f(self.ptr, name.as_ptr()) };
        if unsafe { self.exception_pending() } || res.is_null() {
            None
        } else {
            Some(res)
        }
    }

    unsafe fn delete_local_ref(&self, obj: Jobject) {
        if !obj.is_null() {
            let f: unsafe extern "C" fn(JNIEnvPtr, Jobject) =
                unsafe { std::mem::transmute((*(*self.ptr)).table[23]) };
            unsafe { f(self.ptr, obj) };
        }
    }

    unsafe fn new_string(&self, s: &str) -> Jstring {
        let Ok(length) = Jsize::try_from(s.encode_utf16().count()) else {
            return ptr::null_mut();
        };
        let chars: Vec<u16> = s.encode_utf16().collect();
        let f: unsafe extern "C" fn(JNIEnvPtr, *const u16, Jsize) -> Jstring =
            unsafe { std::mem::transmute((*(*self.ptr)).table[163]) };
        let result = unsafe { f(self.ptr, chars.as_ptr(), length) };
        if unsafe { self.exception_pending() } || result.is_null() {
            ptr::null_mut()
        } else {
            result
        }
    }

    unsafe fn get_string(&self, jstr: Jstring) -> Option<String> {
        if jstr.is_null() {
            return None;
        }
        let get_len: unsafe extern "C" fn(JNIEnvPtr, Jstring) -> Jsize =
            unsafe { std::mem::transmute((*(*self.ptr)).table[164]) };
        let get_chars: unsafe extern "C" fn(JNIEnvPtr, Jstring, *mut Jboolean) -> *const u16 =
            unsafe { std::mem::transmute((*(*self.ptr)).table[165]) };
        let release_chars: unsafe extern "C" fn(JNIEnvPtr, Jstring, *const u16) =
            unsafe { std::mem::transmute((*(*self.ptr)).table[166]) };

        let length = unsafe { get_len(self.ptr, jstr) };
        if length < 0 || unsafe { self.exception_pending() } {
            return None;
        }
        let chars = unsafe { get_chars(self.ptr, jstr, ptr::null_mut()) };
        if unsafe { self.exception_pending() } || chars.is_null() {
            return None;
        }
        let units = unsafe { std::slice::from_raw_parts(chars, length as usize) };
        let result = String::from_utf16_lossy(units);
        unsafe { release_chars(self.ptr, jstr, chars) };
        if unsafe { self.exception_pending() } {
            None
        } else {
            Some(result)
        }
    }

    unsafe fn get_byte_array(&self, array: JbyteArray) -> Option<Vec<u8>> {
        if array.is_null() {
            return None;
        }
        let get_len: unsafe extern "C" fn(JNIEnvPtr, Jarray) -> Jsize =
            unsafe { std::mem::transmute((*(*self.ptr)).table[171]) };
        let len = unsafe { get_len(self.ptr, array) };
        if len <= 0 || unsafe { self.exception_pending() } {
            return None;
        }
        let usize_len = len as usize;
        let mut buffer: Vec<u8> = vec![0; usize_len];

        let get_region: unsafe extern "C" fn(JNIEnvPtr, JbyteArray, Jsize, Jsize, *mut Jbyte) =
            unsafe { std::mem::transmute((*(*self.ptr)).table[200]) };
        unsafe { get_region(self.ptr, array, 0, len, buffer.as_mut_ptr() as *mut Jbyte) };
        if unsafe { self.exception_pending() } {
            None
        } else {
            Some(buffer)
        }
    }

    unsafe fn new_object_array(
        &self,
        len: Jsize,
        element_class: Jclass,
        initial: Jobject,
    ) -> Option<JobjectArray> {
        let f: unsafe extern "C" fn(JNIEnvPtr, Jsize, Jclass, Jobject) -> JobjectArray =
            unsafe { std::mem::transmute((*(*self.ptr)).table[172]) };
        let arr = unsafe { f(self.ptr, len, element_class, initial) };
        if unsafe { self.exception_pending() } || arr.is_null() {
            None
        } else {
            Some(arr)
        }
    }

    unsafe fn set_object_array_element(&self, array: JobjectArray, index: Jsize, val: Jobject) {
        let f: unsafe extern "C" fn(JNIEnvPtr, JobjectArray, Jsize, Jobject) =
            unsafe { std::mem::transmute((*(*self.ptr)).table[174]) };
        unsafe { f(self.ptr, array, index, val) };
    }

    unsafe fn register_natives(&self, clazz: Jclass, methods: &[JNINativeMethod]) -> bool {
        let f: unsafe extern "C" fn(JNIEnvPtr, Jclass, *const JNINativeMethod, Jint) -> Jint =
            unsafe { std::mem::transmute((*(*self.ptr)).table[215]) };
        let status = unsafe { f(self.ptr, clazz, methods.as_ptr(), methods.len() as Jint) };
        status == JNI_OK && !unsafe { self.exception_pending() }
    }
}

// -----------------------------------------------------------------------------
// Native implementations with catch_unwind
// -----------------------------------------------------------------------------

unsafe fn native_sh_quote_impl(env: JNIEnvPtr, _obj: Jobject, input: Jstring) -> Jstring {
    let Some(env) = (unsafe { Env::from_raw(env) }) else {
        return ptr::null_mut();
    };
    let Some(source) = (unsafe { env.get_string(input) }) else {
        return ptr::null_mut();
    };
    let quoted = toolbox::sh_quote(&source);
    unsafe { env.new_string(&quoted) }
}

unsafe fn native_is_valid_package_name_impl(
    env: JNIEnvPtr,
    _obj: Jobject,
    input: Jstring,
) -> Jboolean {
    let Some(env) = (unsafe { Env::from_raw(env) }) else {
        return JNI_FALSE;
    };
    if input.is_null() {
        return JNI_FALSE;
    }
    let Some(source) = (unsafe { env.get_string(input) }) else {
        return JNI_FALSE;
    };
    if toolbox::is_valid_package_name(&source) {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

unsafe fn native_format_security_patch_impl(
    env: JNIEnvPtr,
    _obj: Jobject,
    raw: Jstring,
    mode: Jint,
) -> Jstring {
    let Some(env) = (unsafe { Env::from_raw(env) }) else {
        return ptr::null_mut();
    };
    let Some(source) = (unsafe { env.get_string(raw) }) else {
        return ptr::null_mut();
    };
    let result = toolbox::format_security_patch(&source, mode);
    unsafe { env.new_string(&result) }
}

unsafe fn native_parse_attestation_data_impl(
    env: JNIEnvPtr,
    _obj: Jobject,
    input: JbyteArray,
) -> JobjectArray {
    let Some(env) = (unsafe { Env::from_raw(env) }) else {
        return ptr::null_mut();
    };
    let Some(bytes) = (unsafe { env.get_byte_array(input) }) else {
        return ptr::null_mut();
    };
    let Some((unlocked, hash)) = toolbox::parse_attestation_data(&bytes) else {
        return ptr::null_mut();
    };

    let string_class_name = c"java/lang/String";
    let Some(string_class) = (unsafe { env.find_class(string_class_name) }) else {
        return ptr::null_mut();
    };

    let Some(result_array) = (unsafe { env.new_object_array(2, string_class, ptr::null_mut()) })
    else {
        unsafe { env.delete_local_ref(string_class) };
        return ptr::null_mut();
    };

    let unlocked_str = unsafe { env.new_string(if unlocked { "1" } else { "0" }) };
    if unlocked_str.is_null() {
        unsafe {
            env.delete_local_ref(result_array);
            env.delete_local_ref(string_class);
        }
        return ptr::null_mut();
    }
    let hash_str = unsafe { env.new_string(&hash) };
    if hash_str.is_null() {
        unsafe {
            env.delete_local_ref(unlocked_str);
            env.delete_local_ref(result_array);
            env.delete_local_ref(string_class);
        }
        return ptr::null_mut();
    }

    unsafe {
        env.set_object_array_element(result_array, 0, unlocked_str);
        let exception_after_first = env.exception_pending();
        if !exception_after_first {
            env.set_object_array_element(result_array, 1, hash_str);
        }
        let exception_after_second = env.exception_pending();
        env.delete_local_ref(unlocked_str);
        env.delete_local_ref(hash_str);
        env.delete_local_ref(string_class);
        if exception_after_first || exception_after_second {
            env.delete_local_ref(result_array);
            return ptr::null_mut();
        }
    }

    result_array
}

unsafe fn native_parse_setting_boolean_impl(
    env: JNIEnvPtr,
    _obj: Jobject,
    input: Jstring,
    default_val: Jboolean,
) -> Jboolean {
    let Some(env) = (unsafe { Env::from_raw(env) }) else {
        return default_val;
    };
    let Some(source) = (unsafe { env.get_string(input) }) else {
        return default_val;
    };
    if toolbox::parse_setting_boolean(&source, default_val != 0) {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

unsafe fn native_needs_setting_boolean_default_impl(
    env: JNIEnvPtr,
    _obj: Jobject,
    input: Jstring,
) -> Jboolean {
    let Some(env) = (unsafe { Env::from_raw(env) }) else {
        return JNI_TRUE;
    };
    let Some(source) = (unsafe { env.get_string(input) }) else {
        return JNI_TRUE;
    };
    if toolbox::needs_setting_boolean_default(&source) {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

unsafe fn native_apply_all_mode_impl(env: JNIEnvPtr, _obj: Jobject, input: Jstring) -> Jint {
    let Some(env) = (unsafe { Env::from_raw(env) }) else {
        return 2;
    };
    let Some(source) = (unsafe { env.get_string(input) }) else {
        return 2;
    };
    toolbox::apply_all_mode(&source)
}

unsafe fn native_is_json_object_impl(env: JNIEnvPtr, _obj: Jobject, input: Jstring) -> Jboolean {
    let Some(env) = (unsafe { Env::from_raw(env) }) else {
        return JNI_FALSE;
    };
    let Some(source) = (unsafe { env.get_string(input) }) else {
        return JNI_FALSE;
    };
    if toolbox::is_json_object(&source) {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

unsafe fn native_aweyuki_ipc_call_impl(
    env: JNIEnvPtr,
    _obj: Jobject,
    socket_path: Jstring,
    method: Jstring,
    api_version: Jint,
    params_json: Jstring,
    request_id: Jstring,
) -> Jstring {
    let Some(env) = (unsafe { Env::from_raw(env) }) else {
        return ptr::null_mut();
    };
    let sock = unsafe { env.get_string(socket_path) }.unwrap_or_default();
    let method_str = unsafe { env.get_string(method) }.unwrap_or_default();
    let params_str = unsafe { env.get_string(params_json) }.unwrap_or_else(|| "{}".to_owned());
    let req_id_opt = unsafe { env.get_string(request_id) };
    let version = u32::try_from(api_version).unwrap_or(0);

    let client = IpcClient::new(sock);
    let envelope =
        client.call_json_envelope(&method_str, version, &params_str, req_id_opt.as_deref());
    unsafe { env.new_string(&envelope) }
}

unsafe fn native_aweyuki_ipc_probe_impl(
    env: JNIEnvPtr,
    _obj: Jobject,
    socket_path: Jstring,
) -> Jboolean {
    let Some(env) = (unsafe { Env::from_raw(env) }) else {
        return JNI_FALSE;
    };
    let sock = unsafe { env.get_string(socket_path) }.unwrap_or_default();
    if IpcClient::new(sock).probe() {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

unsafe fn native_aweyuki_default_socket_path_impl(env: JNIEnvPtr, _obj: Jobject) -> Jstring {
    let Some(env) = (unsafe { Env::from_raw(env) }) else {
        return ptr::null_mut();
    };
    unsafe { env.new_string(ipc::DEFAULT_SOCKET_PATH) }
}

// -----------------------------------------------------------------------------
// Panic-wrapped dynamic registration entrypoints
// -----------------------------------------------------------------------------

unsafe extern "C" fn dynamic_sh_quote(env: JNIEnvPtr, obj: Jobject, input: Jstring) -> Jstring {
    catch_unwind(AssertUnwindSafe(|| unsafe {
        native_sh_quote_impl(env, obj, input)
    }))
    .unwrap_or(ptr::null_mut())
}

unsafe extern "C" fn dynamic_is_valid_package_name(
    env: JNIEnvPtr,
    obj: Jobject,
    input: Jstring,
) -> Jboolean {
    catch_unwind(AssertUnwindSafe(|| unsafe {
        native_is_valid_package_name_impl(env, obj, input)
    }))
    .unwrap_or(JNI_FALSE)
}

unsafe extern "C" fn dynamic_format_security_patch(
    env: JNIEnvPtr,
    obj: Jobject,
    raw: Jstring,
    mode: Jint,
) -> Jstring {
    catch_unwind(AssertUnwindSafe(|| unsafe {
        native_format_security_patch_impl(env, obj, raw, mode)
    }))
    .unwrap_or(ptr::null_mut())
}

unsafe extern "C" fn dynamic_parse_attestation_data(
    env: JNIEnvPtr,
    obj: Jobject,
    input: JbyteArray,
) -> JobjectArray {
    catch_unwind(AssertUnwindSafe(|| unsafe {
        native_parse_attestation_data_impl(env, obj, input)
    }))
    .unwrap_or(ptr::null_mut())
}

unsafe extern "C" fn dynamic_parse_setting_boolean(
    env: JNIEnvPtr,
    obj: Jobject,
    input: Jstring,
    default_val: Jboolean,
) -> Jboolean {
    catch_unwind(AssertUnwindSafe(|| unsafe {
        native_parse_setting_boolean_impl(env, obj, input, default_val)
    }))
    .unwrap_or(default_val)
}

unsafe extern "C" fn dynamic_needs_setting_boolean_default(
    env: JNIEnvPtr,
    obj: Jobject,
    input: Jstring,
) -> Jboolean {
    catch_unwind(AssertUnwindSafe(|| unsafe {
        native_needs_setting_boolean_default_impl(env, obj, input)
    }))
    .unwrap_or(JNI_TRUE)
}

unsafe extern "C" fn dynamic_apply_all_mode(env: JNIEnvPtr, obj: Jobject, input: Jstring) -> Jint {
    catch_unwind(AssertUnwindSafe(|| unsafe {
        native_apply_all_mode_impl(env, obj, input)
    }))
    .unwrap_or(2)
}

unsafe extern "C" fn dynamic_is_json_object(
    env: JNIEnvPtr,
    obj: Jobject,
    input: Jstring,
) -> Jboolean {
    catch_unwind(AssertUnwindSafe(|| unsafe {
        native_is_json_object_impl(env, obj, input)
    }))
    .unwrap_or(JNI_FALSE)
}

unsafe extern "C" fn dynamic_aweyuki_ipc_call(
    env: JNIEnvPtr,
    obj: Jobject,
    socket_path: Jstring,
    method: Jstring,
    api_version: Jint,
    params_json: Jstring,
    request_id: Jstring,
) -> Jstring {
    catch_unwind(AssertUnwindSafe(|| unsafe {
        native_aweyuki_ipc_call_impl(
            env,
            obj,
            socket_path,
            method,
            api_version,
            params_json,
            request_id,
        )
    }))
    .unwrap_or(ptr::null_mut())
}

unsafe extern "C" fn dynamic_aweyuki_ipc_probe(
    env: JNIEnvPtr,
    obj: Jobject,
    socket_path: Jstring,
) -> Jboolean {
    catch_unwind(AssertUnwindSafe(|| unsafe {
        native_aweyuki_ipc_probe_impl(env, obj, socket_path)
    }))
    .unwrap_or(JNI_FALSE)
}

unsafe extern "C" fn dynamic_aweyuki_default_socket_path(env: JNIEnvPtr, obj: Jobject) -> Jstring {
    catch_unwind(AssertUnwindSafe(|| unsafe {
        native_aweyuki_default_socket_path_impl(env, obj)
    }))
    .unwrap_or(ptr::null_mut())
}

// -----------------------------------------------------------------------------
// JNI_OnLoad
// -----------------------------------------------------------------------------

/// Dynamic registration entrypoint invoked by the JVM on `System.loadLibrary`.
///
/// # Safety
///
/// Must be passed a valid non-null `JavaVM` pointer from the JVM.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn JNI_OnLoad(vm: JavaVMPtr, _reserved: *mut c_void) -> Jint {
    catch_unwind(AssertUnwindSafe(|| {
        if vm.is_null() || unsafe { (*vm).is_null() } {
            return JNI_ERR;
        }
        let mut env_ptr: *mut c_void = ptr::null_mut();
        let get_env: unsafe extern "C" fn(JavaVMPtr, *mut *mut c_void, Jint) -> Jint =
            unsafe { std::mem::transmute((*(*vm)).table[6]) };

        if unsafe { get_env(vm, &mut env_ptr, JNI_VERSION_1_6) } != JNI_OK || env_ptr.is_null() {
            return JNI_ERR;
        }

        let env = env_ptr as JNIEnvPtr;
        let Some(env_wrapper) = (unsafe { Env::from_raw(env) }) else {
            return JNI_ERR;
        };

        let bridge_class_name = c"com/kousei/kaorios/nativebridge/NativeToolbox";
        let Some(bridge_class) = (unsafe { env_wrapper.find_class(bridge_class_name) }) else {
            return JNI_ERR;
        };

        let methods = [
            JNINativeMethod {
                name: c"shQuote".as_ptr(),
                signature: c"(Ljava/lang/String;)Ljava/lang/String;".as_ptr(),
                fn_ptr: dynamic_sh_quote as *mut c_void,
            },
            JNINativeMethod {
                name: c"isValidPackageName".as_ptr(),
                signature: c"(Ljava/lang/String;)Z".as_ptr(),
                fn_ptr: dynamic_is_valid_package_name as *mut c_void,
            },
            JNINativeMethod {
                name: c"formatSecurityPatch".as_ptr(),
                signature: c"(Ljava/lang/String;I)Ljava/lang/String;".as_ptr(),
                fn_ptr: dynamic_format_security_patch as *mut c_void,
            },
            JNINativeMethod {
                name: c"parseAttestationData".as_ptr(),
                signature: c"([B)[Ljava/lang/String;".as_ptr(),
                fn_ptr: dynamic_parse_attestation_data as *mut c_void,
            },
            JNINativeMethod {
                name: c"parseSettingBoolean".as_ptr(),
                signature: c"(Ljava/lang/String;Z)Z".as_ptr(),
                fn_ptr: dynamic_parse_setting_boolean as *mut c_void,
            },
            JNINativeMethod {
                name: c"needsSettingBooleanDefault".as_ptr(),
                signature: c"(Ljava/lang/String;)Z".as_ptr(),
                fn_ptr: dynamic_needs_setting_boolean_default as *mut c_void,
            },
            JNINativeMethod {
                name: c"applyAllMode".as_ptr(),
                signature: c"(Ljava/lang/String;)I".as_ptr(),
                fn_ptr: dynamic_apply_all_mode as *mut c_void,
            },
            JNINativeMethod {
                name: c"isJsonObject".as_ptr(),
                signature: c"(Ljava/lang/String;)Z".as_ptr(),
                fn_ptr: dynamic_is_json_object as *mut c_void,
            },
            JNINativeMethod {
                name: c"aweyukiIpcCall".as_ptr(),
                signature: c"(Ljava/lang/String;Ljava/lang/String;ILjava/lang/String;Ljava/lang/String;)Ljava/lang/String;".as_ptr(),
                fn_ptr: dynamic_aweyuki_ipc_call as *mut c_void,
            },
            JNINativeMethod {
                name: c"aweyukiIpcProbe".as_ptr(),
                signature: c"(Ljava/lang/String;)Z".as_ptr(),
                fn_ptr: dynamic_aweyuki_ipc_probe as *mut c_void,
            },
            JNINativeMethod {
                name: c"aweyukiDefaultSocketPath".as_ptr(),
                signature: c"()Ljava/lang/String;".as_ptr(),
                fn_ptr: dynamic_aweyuki_default_socket_path as *mut c_void,
            },
        ];

        let registered = unsafe { env_wrapper.register_natives(bridge_class, &methods) };
        unsafe { env_wrapper.delete_local_ref(bridge_class) };

        if registered { JNI_VERSION_1_6 } else { JNI_ERR }
    }))
    .unwrap_or(JNI_ERR)
}

// -----------------------------------------------------------------------------
// Unmangled static JNI exports
// -----------------------------------------------------------------------------

/// # Safety
/// Must be called with a valid `JNIEnv` pointer from the JVM.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn Java_com_kousei_kaorios_nativebridge_NativeToolbox_shQuote(
    env: JNIEnvPtr,
    obj: Jobject,
    input: Jstring,
) -> Jstring {
    unsafe { dynamic_sh_quote(env, obj, input) }
}

/// # Safety
/// Must be called with a valid `JNIEnv` pointer from the JVM.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn Java_com_kousei_kaorios_nativebridge_NativeToolbox_isValidPackageName(
    env: JNIEnvPtr,
    obj: Jobject,
    input: Jstring,
) -> Jboolean {
    unsafe { dynamic_is_valid_package_name(env, obj, input) }
}

/// # Safety
/// Must be called with a valid `JNIEnv` pointer from the JVM.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn Java_com_kousei_kaorios_nativebridge_NativeToolbox_formatSecurityPatch(
    env: JNIEnvPtr,
    obj: Jobject,
    raw: Jstring,
    mode: Jint,
) -> Jstring {
    unsafe { dynamic_format_security_patch(env, obj, raw, mode) }
}

/// # Safety
/// Must be called with a valid `JNIEnv` pointer from the JVM.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn Java_com_kousei_kaorios_nativebridge_NativeToolbox_parseAttestationData(
    env: JNIEnvPtr,
    obj: Jobject,
    input: JbyteArray,
) -> JobjectArray {
    unsafe { dynamic_parse_attestation_data(env, obj, input) }
}

/// # Safety
/// Must be called with a valid `JNIEnv` pointer from the JVM.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn Java_com_kousei_kaorios_nativebridge_NativeToolbox_parseSettingBoolean(
    env: JNIEnvPtr,
    obj: Jobject,
    input: Jstring,
    default_val: Jboolean,
) -> Jboolean {
    unsafe { dynamic_parse_setting_boolean(env, obj, input, default_val) }
}

/// # Safety
/// Must be called with a valid `JNIEnv` pointer from the JVM.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn Java_com_kousei_kaorios_nativebridge_NativeToolbox_needsSettingBooleanDefault(
    env: JNIEnvPtr,
    obj: Jobject,
    input: Jstring,
) -> Jboolean {
    unsafe { dynamic_needs_setting_boolean_default(env, obj, input) }
}

/// # Safety
/// Must be called with a valid `JNIEnv` pointer from the JVM.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn Java_com_kousei_kaorios_nativebridge_NativeToolbox_applyAllMode(
    env: JNIEnvPtr,
    obj: Jobject,
    input: Jstring,
) -> Jint {
    unsafe { dynamic_apply_all_mode(env, obj, input) }
}

/// # Safety
/// Must be called with a valid `JNIEnv` pointer from the JVM.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn Java_com_kousei_kaorios_nativebridge_NativeToolbox_isJsonObject(
    env: JNIEnvPtr,
    obj: Jobject,
    input: Jstring,
) -> Jboolean {
    unsafe { dynamic_is_json_object(env, obj, input) }
}

/// # Safety
/// Must be called with a valid `JNIEnv` pointer from the JVM.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn Java_com_kousei_kaorios_nativebridge_NativeToolbox_aweyukiIpcCall(
    env: JNIEnvPtr,
    obj: Jobject,
    socket_path: Jstring,
    method: Jstring,
    api_version: Jint,
    params_json: Jstring,
    request_id: Jstring,
) -> Jstring {
    unsafe {
        dynamic_aweyuki_ipc_call(
            env,
            obj,
            socket_path,
            method,
            api_version,
            params_json,
            request_id,
        )
    }
}

/// # Safety
/// Must be called with a valid `JNIEnv` pointer from the JVM.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn Java_com_kousei_kaorios_nativebridge_NativeToolbox_aweyukiIpcProbe(
    env: JNIEnvPtr,
    obj: Jobject,
    socket_path: Jstring,
) -> Jboolean {
    unsafe { dynamic_aweyuki_ipc_probe(env, obj, socket_path) }
}

/// # Safety
/// Must be called with a valid `JNIEnv` pointer from the JVM.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn Java_com_kousei_kaorios_nativebridge_NativeToolbox_aweyukiDefaultSocketPath(
    env: JNIEnvPtr,
    obj: Jobject,
) -> Jstring {
    unsafe { dynamic_aweyuki_default_socket_path(env, obj) }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_jni_on_load_null_vm() {
        let status = unsafe { JNI_OnLoad(ptr::null_mut(), ptr::null_mut()) };
        assert_eq!(status, JNI_ERR);
    }

    #[test]
    fn test_jni_null_env_safety() {
        unsafe {
            assert!(
                Java_com_kousei_kaorios_nativebridge_NativeToolbox_shQuote(
                    ptr::null_mut(),
                    ptr::null_mut(),
                    ptr::null_mut(),
                )
                .is_null()
            );

            assert_eq!(
                Java_com_kousei_kaorios_nativebridge_NativeToolbox_isValidPackageName(
                    ptr::null_mut(),
                    ptr::null_mut(),
                    ptr::null_mut(),
                ),
                JNI_FALSE
            );

            assert!(
                Java_com_kousei_kaorios_nativebridge_NativeToolbox_formatSecurityPatch(
                    ptr::null_mut(),
                    ptr::null_mut(),
                    ptr::null_mut(),
                    0,
                )
                .is_null()
            );

            assert!(
                Java_com_kousei_kaorios_nativebridge_NativeToolbox_parseAttestationData(
                    ptr::null_mut(),
                    ptr::null_mut(),
                    ptr::null_mut(),
                )
                .is_null()
            );

            assert_eq!(
                Java_com_kousei_kaorios_nativebridge_NativeToolbox_parseSettingBoolean(
                    ptr::null_mut(),
                    ptr::null_mut(),
                    ptr::null_mut(),
                    JNI_TRUE,
                ),
                JNI_TRUE
            );

            assert_eq!(
                Java_com_kousei_kaorios_nativebridge_NativeToolbox_needsSettingBooleanDefault(
                    ptr::null_mut(),
                    ptr::null_mut(),
                    ptr::null_mut(),
                ),
                JNI_TRUE
            );

            assert_eq!(
                Java_com_kousei_kaorios_nativebridge_NativeToolbox_applyAllMode(
                    ptr::null_mut(),
                    ptr::null_mut(),
                    ptr::null_mut(),
                ),
                2
            );

            assert_eq!(
                Java_com_kousei_kaorios_nativebridge_NativeToolbox_isJsonObject(
                    ptr::null_mut(),
                    ptr::null_mut(),
                    ptr::null_mut(),
                ),
                JNI_FALSE
            );

            assert!(
                Java_com_kousei_kaorios_nativebridge_NativeToolbox_aweyukiIpcCall(
                    ptr::null_mut(),
                    ptr::null_mut(),
                    ptr::null_mut(),
                    ptr::null_mut(),
                    1,
                    ptr::null_mut(),
                    ptr::null_mut(),
                )
                .is_null()
            );

            assert_eq!(
                Java_com_kousei_kaorios_nativebridge_NativeToolbox_aweyukiIpcProbe(
                    ptr::null_mut(),
                    ptr::null_mut(),
                    ptr::null_mut(),
                ),
                JNI_FALSE
            );

            assert!(
                Java_com_kousei_kaorios_nativebridge_NativeToolbox_aweyukiDefaultSocketPath(
                    ptr::null_mut(),
                    ptr::null_mut(),
                )
                .is_null()
            );
        }
    }
}
