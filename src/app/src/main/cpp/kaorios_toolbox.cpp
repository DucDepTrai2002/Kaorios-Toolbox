#include <jni.h>

#include <algorithm>
#include <cctype>
#include <cstdint>
#include <iterator>
#include <string>
#include <vector>

namespace {

class UtfChars final {
public:
    UtfChars(JNIEnv* env, jstring value)
            : env_(env), value_(value), chars_(value == nullptr
                    ? nullptr : env->GetStringUTFChars(value, nullptr)) {}
    ~UtfChars() {
        if (chars_ != nullptr) env_->ReleaseStringUTFChars(value_, chars_);
    }
    const char* get() const { return chars_; }
    UtfChars(const UtfChars&) = delete;
    UtfChars& operator=(const UtfChars&) = delete;
private:
    JNIEnv* env_;
    jstring value_;
    const char* chars_;
};

std::string trim(const std::string& value) {
    const auto space = [](unsigned char c) { return std::isspace(c) != 0; };
    auto first = std::find_if_not(value.begin(), value.end(), space);
    if (first == value.end()) return {};
    auto last = std::find_if_not(value.rbegin(), value.rend(), space).base();
    return std::string(first, last);
}

std::string lower(std::string value) {
    std::transform(value.begin(), value.end(), value.begin(), [](unsigned char c) {
        return static_cast<char>(std::tolower(c));
    });
    return value;
}

bool equalsIgnoreCase(const std::string& value, const char* expected) {
    return lower(value) == expected;
}

jstring nativeShQuote(JNIEnv* env, jobject, jstring input) {
    const UtfChars chars(env, input);
    const char* source = chars.get();
    std::string output("'");
    if (source != nullptr) {
        for (const char* p = source; *p != '\0'; ++p) {
            if (*p == '\'') output.append("'\\''");
            else output.push_back(*p);
        }
    }
    output.push_back('\'');
    return env->NewStringUTF(output.c_str());
}

jboolean nativeIsValidPackageName(JNIEnv* env, jobject, jstring input) {
    const UtfChars chars(env, input);
    const char* value = chars.get();
    if (value == nullptr) return JNI_FALSE;
    const size_t length = std::char_traits<char>::length(value);
    if (length == 0 || length > 255) return JNI_FALSE;
    const auto isAlpha = [](char c) {
        const unsigned char u = static_cast<unsigned char>(c);
        return std::isalpha(u) != 0;
    };
    const auto isAlnum = [](char c) {
        const unsigned char u = static_cast<unsigned char>(c);
        return std::isalnum(u) != 0 || c == '_';
    };
    // Each segment must start with a letter; at least one dot required.
    bool hasDot = false;
    bool startOfSegment = true;
    for (size_t i = 0; i < length; ++i) {
        char c = value[i];
        if (c == '.') {
            if (startOfSegment) return JNI_FALSE; // consecutive dots or leading dot
            hasDot = true;
            startOfSegment = true;
        } else if (startOfSegment) {
            if (!isAlpha(c)) return JNI_FALSE;
            startOfSegment = false;
        } else {
            if (!isAlnum(c)) return JNI_FALSE;
        }
    }
    if (startOfSegment) return JNI_FALSE; // trailing dot
    return hasDot ? JNI_TRUE : JNI_FALSE;
}

bool isLeapYear(int year) {
    return year % 4 == 0 && (year % 100 != 0 || year % 400 == 0);
}

bool validDate(const std::string& value) {
    if (value.size() != 8
            || !std::all_of(value.begin(), value.end(), [](unsigned char c) {
                return std::isdigit(c) != 0;
            })) return false;
    const int year = std::stoi(value.substr(0, 4));
    const int month = std::stoi(value.substr(4, 2));
    const int day = std::stoi(value.substr(6, 2));
    if (year <= 0 || month < 1 || month > 12 || day < 1) return false;
    static constexpr int kDays[] = {31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31};
    const int maximum = month == 2 && isLeapYear(year) ? 29 : kDays[month - 1];
    return day <= maximum;
}

std::string firstNonBlankLine(const std::string& value) {
    size_t offset = 0;
    while (offset <= value.size()) {
        const size_t end = value.find_first_of("\r\n", offset);
        const std::string line = trim(value.substr(offset,
                end == std::string::npos ? std::string::npos : end - offset));
        if (!line.empty()) return line;
        if (end == std::string::npos) break;
        offset = end + 1;
        if (value[end] == '\r' && offset < value.size() && value[offset] == '\n') ++offset;
    }
    return {};
}

std::string digits(const std::string& value) {
    std::string output;
    for (unsigned char c : value) {
        if (std::isdigit(c) != 0) output.push_back(static_cast<char>(c));
        if (output.size() == 8) break;
    }
    return output;
}

jstring nativeFormatSecurityPatch(JNIEnv* env, jobject, jstring raw, jint mode) {
    const UtfChars chars(env, raw);
    const std::string source = chars.get() == nullptr ? "" : chars.get();
    std::string compact = digits(mode == 0 || mode == 3 ? source : firstNonBlankLine(source));
    if (mode == 1) {
        if (compact.size() == 8 && !validDate(compact)) compact.pop_back();
    } else if (compact.size() != 8 || !validDate(compact)) {
        compact.clear();
    }
    return env->NewStringUTF(compact.c_str());
}

bool readDerLength(const uint8_t* data, size_t size, size_t& offset, size_t& length) {
    if (offset >= size) return false;
    const uint8_t first = data[offset++];
    if ((first & 0x80U) == 0) {
        length = first;
        return length <= size - offset;
    }
    const size_t count = first & 0x7FU;
    if (count == 0 || count > sizeof(size_t) || count > size - offset) return false;
    length = 0;
    for (size_t i = 0; i < count; ++i) length = (length << 8U) | data[offset++];
    return length <= size - offset;
}

jobjectArray nativeParseAttestationData(JNIEnv* env, jobject, jbyteArray input) {
    if (input == nullptr) return nullptr;
    const jsize length = env->GetArrayLength(input);
    if (length <= 0) return nullptr;
    std::vector<uint8_t> bytes(static_cast<size_t>(length));
    env->GetByteArrayRegion(input, 0, length, reinterpret_cast<jbyte*>(bytes.data()));
    static constexpr uint8_t kRootTag[] = {0xBF, 0x85, 0x40};
    auto found = std::search(bytes.begin(), bytes.end(), std::begin(kRootTag), std::end(kRootTag));
    if (found == bytes.end()) return nullptr;
    size_t offset = static_cast<size_t>(found - bytes.begin()) + sizeof(kRootTag);
    size_t outerLength = 0;
    if (!readDerLength(bytes.data(), bytes.size(), offset, outerLength)
            || offset >= bytes.size() || bytes[offset++] != 0x30) return nullptr;
    size_t sequenceLength = 0;
    if (!readDerLength(bytes.data(), bytes.size(), offset, sequenceLength)) return nullptr;
    const size_t end = offset + sequenceLength;
    if (end > bytes.size() || offset >= end || bytes[offset++] != 0x04) return nullptr;
    size_t fieldLength = 0;
    if (!readDerLength(bytes.data(), end, offset, fieldLength)) return nullptr;
    offset += fieldLength;
    if (offset >= end || bytes[offset++] != 0x01) return nullptr;
    if (!readDerLength(bytes.data(), end, offset, fieldLength)
            || fieldLength != 1 || offset >= end) return nullptr;
    const bool unlocked = bytes[offset++] != 0xFF;
    if (offset < end && bytes[offset] == 0x0A) {
        ++offset;
        if (!readDerLength(bytes.data(), end, offset, fieldLength)) return nullptr;
        offset += fieldLength;
    }
    std::string hash;
    if (offset < end && bytes[offset++] == 0x04
            && readDerLength(bytes.data(), end, offset, fieldLength)) {
        static constexpr char kHex[] = "0123456789abcdef";
        hash.reserve(fieldLength * 2);
        for (size_t i = 0; i < fieldLength; ++i) {
            const uint8_t value = bytes[offset + i];
            hash.push_back(kHex[value >> 4U]);
            hash.push_back(kHex[value & 0x0FU]);
        }
    }
    jclass stringClass = env->FindClass("java/lang/String");
    if (stringClass == nullptr) return nullptr;
    jobjectArray result = env->NewObjectArray(2, stringClass, nullptr);
    env->DeleteLocalRef(stringClass);
    if (result == nullptr) return nullptr;
    jstring unlockedValue = env->NewStringUTF(unlocked ? "1" : "0");
    jstring hashValue = env->NewStringUTF(hash.c_str());
    env->SetObjectArrayElement(result, 0, unlockedValue);
    env->SetObjectArrayElement(result, 1, hashValue);
    env->DeleteLocalRef(unlockedValue);
    env->DeleteLocalRef(hashValue);
    return result;
}

jboolean nativeParseSettingBoolean(JNIEnv* env, jobject, jstring input, jboolean defaultValue) {
    const UtfChars chars(env, input);
    const std::string value = trim(chars.get() == nullptr ? "" : chars.get());
    if (value == "0" || equalsIgnoreCase(value, "false")) return JNI_FALSE;
    if (value == "1" || equalsIgnoreCase(value, "true")) return JNI_TRUE;
    return defaultValue;
}

jboolean nativeNeedsSettingBooleanDefault(JNIEnv* env, jobject, jstring input) {
    const UtfChars chars(env, input);
    const std::string value = trim(chars.get() == nullptr ? "" : chars.get());
    return !(value == "0" || value == "1"
            || equalsIgnoreCase(value, "true") || equalsIgnoreCase(value, "false"));
}

jint nativeApplyAllMode(JNIEnv* env, jobject, jstring input) {
    const UtfChars chars(env, input);
    const std::string value = lower(trim(chars.get() == nullptr ? "" : chars.get()));
    if (value == "auto") return 0;
    if (value == "leaf") return 1;
    return 2;
}

jboolean nativeIsJsonObject(JNIEnv* env, jobject, jstring input) {
    const UtfChars chars(env, input);
    const std::string value = trim(chars.get() == nullptr ? "" : chars.get());
    return (!value.empty() && value.front() == '{') ? JNI_TRUE : JNI_FALSE;
}

JNINativeMethod kMethods[] = {
        {const_cast<char*>("shQuote"), const_cast<char*>("(Ljava/lang/String;)Ljava/lang/String;"),
         reinterpret_cast<void*>(nativeShQuote)},
        {const_cast<char*>("isValidPackageName"), const_cast<char*>("(Ljava/lang/String;)Z"),
         reinterpret_cast<void*>(nativeIsValidPackageName)},
        {const_cast<char*>("formatSecurityPatch"),
         const_cast<char*>("(Ljava/lang/String;I)Ljava/lang/String;"),
         reinterpret_cast<void*>(nativeFormatSecurityPatch)},
        {const_cast<char*>("parseAttestationData"), const_cast<char*>("([B)[Ljava/lang/String;"),
         reinterpret_cast<void*>(nativeParseAttestationData)},
        {const_cast<char*>("parseSettingBoolean"), const_cast<char*>("(Ljava/lang/String;Z)Z"),
         reinterpret_cast<void*>(nativeParseSettingBoolean)},
        {const_cast<char*>("needsSettingBooleanDefault"), const_cast<char*>("(Ljava/lang/String;)Z"),
         reinterpret_cast<void*>(nativeNeedsSettingBooleanDefault)},
        {const_cast<char*>("applyAllMode"), const_cast<char*>("(Ljava/lang/String;)I"),
         reinterpret_cast<void*>(nativeApplyAllMode)},
        {const_cast<char*>("isJsonObject"), const_cast<char*>("(Ljava/lang/String;)Z"),
         reinterpret_cast<void*>(nativeIsJsonObject)},
};

}  // namespace

extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm, void*) {
    JNIEnv* env = nullptr;
    if (vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK) return JNI_ERR;
    jclass bridge = env->FindClass("com/kousei/kaorios/nativebridge/NativeToolbox");
    if (bridge == nullptr) return JNI_ERR;
    const jint count = static_cast<jint>(sizeof(kMethods) / sizeof(kMethods[0]));
    const jint status = env->RegisterNatives(bridge, kMethods, count);
    env->DeleteLocalRef(bridge);
    return status == JNI_OK ? JNI_VERSION_1_6 : JNI_ERR;
}
