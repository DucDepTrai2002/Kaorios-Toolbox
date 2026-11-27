#include "installer.h"

#include <jni.h>
#include <string>
#include <utility>
#include <vector>

namespace {

constexpr jsize kMinOverrides = 1;
constexpr jsize kMaxOverrides = 256;

class LocalRef final {
public:
    LocalRef(JNIEnv* env, jobject obj) : env_(env), obj_(obj) {}
    ~LocalRef() {
        if (obj_) env_->DeleteLocalRef(obj_);
    }
    LocalRef(const LocalRef&) = delete;
    LocalRef& operator=(const LocalRef&) = delete;
    jobject get() const { return obj_; }
private:
    JNIEnv* env_;
    jobject obj_;
};

class JStringUtf final {
public:
    JStringUtf(JNIEnv* env, jstring str) : env_(env), str_(str) {
        if (str_ && !env_->ExceptionCheck()) {
            chars_ = env_->GetStringUTFChars(str_, nullptr);
        }
    }
    ~JStringUtf() {
        if (chars_) env_->ReleaseStringUTFChars(str_, chars_);
    }
    JStringUtf(const JStringUtf&) = delete;
    JStringUtf& operator=(const JStringUtf&) = delete;
    bool ok() const { return chars_ != nullptr; }
    const char* c_str() const { return chars_ ? chars_ : ""; }
private:
    JNIEnv* env_;
    jstring str_;
    const char* chars_ = nullptr;
};

} // namespace

extern "C" {

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* /*vm*/, void* /*reserved*/) {
    return JNI_VERSION_1_6;
}

JNIEXPORT jint JNICALL Java_android_security_kaorios_KaoriosPifInstaller_nativeInstallPif(
        JNIEnv* env, jclass /*clazz*/, jobjectArray keys, jobjectArray values) {
    if (!keys || !values) return kaoripif::ERR_INVALID_ARGS;

    const jsize count = env->GetArrayLength(keys);
    if (env->ExceptionCheck()) return kaoripif::ERR_INVALID_ARGS;

    const jsize val_count = env->GetArrayLength(values);
    if (env->ExceptionCheck()) return kaoripif::ERR_INVALID_ARGS;

    if (count < kMinOverrides || count > kMaxOverrides || count != val_count) {
        return kaoripif::ERR_INVALID_ARGS;
    }

    std::vector<kaoripif::PropertyOverride> overrides;
    overrides.reserve(static_cast<size_t>(count));

    for (jsize i = 0; i < count; ++i) {
        LocalRef key_ref(env, env->GetObjectArrayElement(keys, i));
        if (env->ExceptionCheck()) return kaoripif::ERR_INVALID_ARGS;

        LocalRef val_ref(env, env->GetObjectArrayElement(values, i));
        if (env->ExceptionCheck() || !key_ref.get() || !val_ref.get()) {
            return kaoripif::ERR_INVALID_ARGS;
        }

        std::string key;
        std::string val;
        {
            JStringUtf key_utf(env, static_cast<jstring>(key_ref.get()));
            JStringUtf val_utf(env, static_cast<jstring>(val_ref.get()));
            if (!key_utf.ok() || !val_utf.ok()) {
                return kaoripif::ERR_INVALID_ARGS;
            }
            key = key_utf.c_str();
            val = val_utf.c_str();
        }

        if (key.empty() || key.length() > kaoripif::PROP_KEY_MAX ||
            val.length() > kaoripif::PROP_LONG_VALUE_MAX) {
            return kaoripif::ERR_INVALID_ARGS;
        }

        overrides.push_back({std::move(key), std::move(val)});
    }

    return kaoripif::install_native_pif(overrides);
}

} // extern "C"
