#include <jni.h>
#include <string>
#include <sstream>
#include <iomanip>
#include <cstdint>

namespace {
std::string jstringToStd(JNIEnv* env, jstring jstr) {
    if (!jstr) return "";
    const char* chars = env->GetStringUTFChars(jstr, nullptr);
    std::string out(chars ? chars : "");
    if (chars) env->ReleaseStringUTFChars(jstr, chars);
    return out;
}

std::string getTargetAbi() {
#if defined(__aarch64__)
    return "arm64-v8a";
#elif defined(__arm__)
    return "armeabi-v7a";
#elif defined(__x86_64__)
    return "x86_64";
#elif defined(__i386__)
    return "x86";
#else
    return "unknown";
#endif
}
} // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_com_adie_builder_nativebridge_NativeEngine_getNativeEngineInfo(
        JNIEnv* env, jobject /* thiz */) {
    std::string info = "ADIE C++17 NDK Analyzer | ABI: " + getTargetAbi();
    return env->NewStringUTF(info.c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_adie_builder_nativebridge_NativeEngine_scanCodeIssues(
        JNIEnv* env, jobject /* thiz */, jstring jCode, jstring jFilename) {
    std::string code = jstringToStd(env, jCode);
    std::string file = jstringToStd(env, jFilename);
    std::ostringstream findings;

    if (code.empty()) {
        findings << "ERROR|" << file << "|File is empty.\n";
    }
    if (code.find("onClick = {}") != std::string::npos ||
        code.find("onClick={}") != std::string::npos) {
        findings << "ERROR|" << file << "|Empty onClick = {} handler detected (broken button).\n";
    }
    if (code.find("TODO") != std::string::npos ||
        code.find("FIXME") != std::string::npos) {
        findings << "WARN|" << file << "|Unfinished TODO/FIXME marker detected.\n";
    }
    if (code.find("ghp_") != std::string::npos ||
        code.find("sk-") != std::string::npos ||
        code.find("AIza") != std::string::npos) {
        findings << "ERROR|" << file << "|Potential hardcoded API secret detected.\n";
    }
    if (code.find("http://") != std::string::npos &&
        code.find("localhost") == std::string::npos &&
        code.find("127.0.0.1") == std::string::npos) {
        findings << "WARN|" << file << "|Cleartext http:// URL detected; prefer HTTPS.\n";
    }
    if ((code.find("HttpURLConnection") != std::string::npos ||
         code.find("OkHttpClient") != std::string::npos) &&
        file.find("AndroidManifest") == std::string::npos) {
        findings << "INFO|" << file << "|Network client call detected; verify INTERNET permission.\n";
    }
    return env->NewStringUTF(findings.str().c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_adie_builder_nativebridge_NativeEngine_computeIntegrityHash(
        JNIEnv* env, jobject /* thiz */, jstring jInput) {
    std::string data = jstringToStd(env, jInput);
    uint64_t hash = 14695981039346656037ULL;
    for (unsigned char c : data) {
        hash ^= static_cast<uint64_t>(c);
        hash *= 1099511628211ULL;
    }
    std::ostringstream hex;
    hex << std::hex << std::setw(16) << std::setfill('0') << hash;
    return env->NewStringUTF(hex.str().c_str());
}
