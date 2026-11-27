#include "diagnostic.h"

#include <jni.h>
#ifdef KAORIPIF_HOST_TEST
#include "../../tools/native-diagnostic-test/system_properties_stub.h"
#else
#include <sys/system_properties.h>
#endif

#include <string>
#include <vector>

namespace {
#if defined(__aarch64__)
constexpr const char* kNativeAbi = "arm64-v8a";
#elif defined(__arm__)
constexpr const char* kNativeAbi = "armeabi-v7a";
#elif defined(__x86_64__)
constexpr const char* kNativeAbi = "x86_64";
#elif defined(__riscv) && (__riscv_xlen == 64)
constexpr const char* kNativeAbi = "riscv64";
#else
constexpr const char* kNativeAbi = "unknown";
#endif

constexpr const char* kModuleVersion = "1.0.0";
constexpr int kApiVersion = 1;

kaoripif::Diagnostic g_diagnostic;
class Utf final {
public:
    Utf(JNIEnv* env, jstring value, jsize max_length) : env_(env), value_(value) {
        if (!value_ || env_->ExceptionCheck()) return;
        const jsize length = env_->GetStringUTFLength(value_);
        if (env_->ExceptionCheck() || length > max_length) return;
        chars_ = env_->GetStringUTFChars(value_, nullptr);
    }
    ~Utf() { if (chars_) env_->ReleaseStringUTFChars(value_, chars_); }
    bool ok() const { return chars_ != nullptr; }
    std::string str() const { return chars_ ? std::string(chars_) : std::string(); }
private:
    JNIEnv* env_; jstring value_; const char* chars_ = nullptr;
};
bool copy_utf(JNIEnv* env, jstring value, jsize max_length, std::string& out) {
    Utf utf(env, value, max_length);
    if (!utf.ok() || env->ExceptionCheck()) return false;
    out = utf.str();
    return true;
}
jstring make(JNIEnv* env, const std::string& value) { return env->NewStringUTF(value.c_str()); }
jobjectArray status(JNIEnv* env, const kaoripif::Status& value) {
    jclass cls = env->FindClass("java/lang/String");
    if (!cls || env->ExceptionCheck()) return nullptr;
    jobjectArray result = env->NewObjectArray(5, cls, nullptr);
    env->DeleteLocalRef(cls);
    if (!result || env->ExceptionCheck()) return nullptr;

    const char* state_str = (value.state == kaoripif::State::kReady) ? "READY" :
                            (value.state == kaoripif::State::kDisabled) ? "DISABLED" : "INVALID_INPUT";
    const char* fields[5] = {
        state_str,
        value.detail.c_str(),
        kModuleVersion,
        "1",
        kNativeAbi
    };

    for (int i = 0; i < 5; ++i) {
        jstring str = make(env, fields[i]);
        if (!str || env->ExceptionCheck()) return nullptr;
        env->SetObjectArrayElement(result, i, str);
        env->DeleteLocalRef(str);
        if (env->ExceptionCheck()) return nullptr;
    }
    return result;
}
}

extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM*, void*) { return JNI_VERSION_1_6; }
extern "C" JNIEXPORT jint JNICALL Java_android_security_kaorios_PifNative_nativeApiVersion(JNIEnv*, jclass) { return kApiVersion; }
extern "C" JNIEXPORT jobjectArray JNICALL Java_android_security_kaorios_PifNative_nativeInitialize(JNIEnv* env, jclass) {
    try { return status(env, g_diagnostic.initialize()); } catch (...) { return nullptr; }
}
extern "C" JNIEXPORT jobjectArray JNICALL Java_android_security_kaorios_PifNative_nativeReplace(JNIEnv* env, jclass, jobjectArray keys, jobjectArray values) {
    try {
        if (!keys || !values) return status(env, {kaoripif::State::kInvalidInput, "invalid arrays"});
        const jsize count = env->GetArrayLength(keys);
        if (env->ExceptionCheck()) return nullptr;
        const jsize value_count = env->GetArrayLength(values);
        if (env->ExceptionCheck()) return nullptr;
        if (count != value_count) return status(env, {kaoripif::State::kInvalidInput, "invalid arrays"});
        if (count > 512) return status(env, {kaoripif::State::kInvalidInput, "too many entries"});
        jclass string_class = env->FindClass("java/lang/String");
        if (!string_class || env->ExceptionCheck()) return nullptr;
        std::vector<kaoripif::Entry> entries; entries.reserve(static_cast<std::size_t>(count));
        for (jsize i = 0; i < count; ++i) {
            jobject key = env->GetObjectArrayElement(keys, i);
            if (env->ExceptionCheck()) { env->DeleteLocalRef(string_class); return nullptr; }
            jobject value = env->GetObjectArrayElement(values, i);
            if (env->ExceptionCheck()) {
                if (key) env->DeleteLocalRef(key);
                env->DeleteLocalRef(string_class);
                return nullptr;
            }
            if (!key || !value || !env->IsInstanceOf(key, string_class) || !env->IsInstanceOf(value, string_class)) {
                if (key) env->DeleteLocalRef(key);
                if (value) env->DeleteLocalRef(value);
                env->DeleteLocalRef(string_class);
                if (env->ExceptionCheck()) return nullptr;
                return status(env, {kaoripif::State::kInvalidInput, "entries must be strings"});
            }
            if (env->ExceptionCheck()) { env->DeleteLocalRef(key); env->DeleteLocalRef(value); env->DeleteLocalRef(string_class); return nullptr; }
            std::string key_text, value_text;
            const bool copied = copy_utf(env, static_cast<jstring>(key), 256, key_text) && copy_utf(env, static_cast<jstring>(value), 256, value_text);
            env->DeleteLocalRef(key);
            env->DeleteLocalRef(value);
            if (!copied) {
                const bool has_exception = env->ExceptionCheck();
                env->DeleteLocalRef(string_class);
                if (has_exception) return nullptr;
                return status(env, {kaoripif::State::kInvalidInput, "entry exceeds field limit"});
            }
            entries.push_back({std::move(key_text), std::move(value_text)});
        }
        env->DeleteLocalRef(string_class);
        return status(env, g_diagnostic.replace(entries));
    } catch (...) { return nullptr; }
}
extern "C" JNIEXPORT jstring JNICALL Java_android_security_kaorios_PifNative_nativeResolve(JNIEnv* env, jclass, jstring input) {
    try {
        std::string text;
        if (!copy_utf(env, input, 256, text)) return env->ExceptionCheck() ? nullptr : make(env, "");
        return make(env, g_diagnostic.resolve(text));
    } catch (...) { return nullptr; }
}
extern "C" JNIEXPORT jstring JNICALL Java_android_security_kaorios_PifNative_nativeReadAndroidProperty(JNIEnv* env, jclass, jstring input) {
    try {
        std::string key;
        if (!copy_utf(env, input, PROP_NAME_MAX - 1, key)) return env->ExceptionCheck() ? nullptr : make(env, "");
        if (key.empty()) return make(env, "");
        char value[PROP_VALUE_MAX] = {};
        const int length = __system_property_get(key.c_str(), value);
        if (length <= 0) return make(env, "");
        if (length >= PROP_VALUE_MAX) return make(env, std::string(value, PROP_VALUE_MAX - 1));
        return make(env, std::string(value, static_cast<std::size_t>(length)));
    } catch (...) { return nullptr; }
}
