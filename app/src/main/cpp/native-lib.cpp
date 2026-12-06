#include <jni.h>
#include <string>
#include <sstream>
#include <iomanip>
#include <cstdint>
#include <cmath>
#include <vector>
#include <algorithm>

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

inline int clamp255(float v) {
    if (v < 0.0f) return 0;
    if (v > 255.0f) return 255;
    return static_cast<int>(v + 0.5f);
}
} // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_com_adie_builder_nativebridge_NativeEngine_getNativeEngineInfo(
        JNIEnv* env, jobject /* thiz */) {
    std::string info = "ADIE C++17 NDK Engine (Code + Imaging) | ABI: " + getTargetAbi();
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

extern "C" JNIEXPORT void JNICALL
Java_com_adie_builder_nativebridge_NativeEngine_processPhotoPixels(
        JNIEnv* env,
        jobject /* thiz */,
        jintArray jPixels,
        jint width,
        jint height,
        jfloat exposureEv,
        jfloat contrast,
        jfloat saturation,
        jfloat warmth,
        jfloat tint,
        jfloat shadowLift,
        jfloat highlightRecover,
        jfloat blackPoint,
        jfloat sharpness,
        jfloat denoise,
        jfloat vignette,
        jfloat portraitBlur) {
    if (!jPixels || width <= 2 || height <= 2) return;
    jint* px = env->GetIntArrayElements(jPixels, nullptr);
    if (!px) return;

    const int count = width * height;
    const float expGain = std::pow(2.0f, std::clamp(exposureEv, -2.5f, 2.5f));
    const float halfW = width * 0.5f;
    const float halfH = height * 0.5f;
    const float maxR2 = halfW * halfW + halfH * halfH;

    // Pass 1: Tone mapping, HDR shadow/highlight recovery, color grading & vignette
    for (int y = 0; y < height; ++y) {
        for (int x = 0; x < width; ++x) {
            const int idx = y * width + x;
            const uint32_t argb = static_cast<uint32_t>(px[idx]);
            const uint32_t a = (argb >> 24) & 0xFF;

            float r = ((argb >> 16) & 0xFF) / 255.0f;
            float g = ((argb >> 8) & 0xFF) / 255.0f;
            float b = (argb & 0xFF) / 255.0f;

            // Exposure
            r *= expGain;
            g *= expGain;
            b *= expGain;

            // Luminance for HDR shadow lift & highlight protection
            float luma = 0.299f * r + 0.587f * g + 0.114f * b;
            if (shadowLift > 0.001f && luma < 0.45f) {
                float lift = shadowLift * (0.45f - luma) * 0.85f;
                r += lift; g += lift; b += lift;
            }
            if (highlightRecover > 0.001f && luma > 0.65f) {
                float comp = highlightRecover * (luma - 0.65f) * 0.75f;
                r -= comp; g -= comp; b -= comp;
            }

            // Black point & Contrast
            if (blackPoint != 0.0f) {
                float bp = blackPoint * 0.12f;
                r = (r - bp) / std::max(0.2f, 1.0f - bp);
                g = (g - bp) / std::max(0.2f, 1.0f - bp);
                b = (b - bp) / std::max(0.2f, 1.0f - bp);
            }
            r = (r - 0.5f) * contrast + 0.5f;
            g = (g - 0.5f) * contrast + 0.5f;
            b = (b - 0.5f) * contrast + 0.5f;

            // Warmth & Tint
            r += warmth * 0.08f;
            b -= warmth * 0.08f;
            g += tint * 0.06f;

            // Saturation
            float gray = 0.299f * r + 0.587f * g + 0.114f * b;
            r = gray + (r - gray) * saturation;
            g = gray + (g - gray) * saturation;
            b = gray + (b - gray) * saturation;

            // Vignette
            if (vignette > 0.001f) {
                float dx = x - halfW;
                float dy = y - halfH;
                float distRatio = (dx * dx + dy * dy) / std::max(1.0f, maxR2);
                float vFactor = 1.0f - vignette * 0.65f * distRatio;
                r *= vFactor; g *= vFactor; b *= vFactor;
            }

            px[idx] = static_cast<jint>(
                (a << 24) |
                (clamp255(r * 255.0f) << 16) |
                (clamp255(g * 255.0f) << 8) |
                clamp255(b * 255.0f)
            );
        }
    }

    // Pass 2: Spatial Noise Reduction, Unsharp Mask Sharpening & Portrait Depth Blur
    if (denoise > 0.02f || sharpness > 0.02f || portraitBlur > 0.02f) {
        std::vector<jint> copy(px, px + count);
        for (int y = 1; y < height - 1; ++y) {
            for (int x = 1; x < width - 1; ++x) {
                const int idx = y * width + x;
                const uint32_t c = static_cast<uint32_t>(copy[idx]);
                const uint32_t a = (c >> 24) & 0xFF;

                int rSum = 0, gSum = 0, bSum = 0;
                for (int dy = -1; dy <= 1; ++dy) {
                    for (int dx = -1; dx <= 1; ++dx) {
                        uint32_t n = static_cast<uint32_t>(copy[(y + dy) * width + (x + dx)]);
                        rSum += (n >> 16) & 0xFF;
                        gSum += (n >> 8) & 0xFF;
                        bSum += n & 0xFF;
                    }
                }
                float avgR = rSum / 9.0f;
                float avgG = gSum / 9.0f;
                float avgB = bSum / 9.0f;

                float origR = (c >> 16) & 0xFF;
                float origG = (c >> 8) & 0xFF;
                float origB = c & 0xFF;

                float outR = origR;
                float outG = origG;
                float outB = origB;

                if (denoise > 0.02f) {
                    float d = std::clamp(denoise, 0.0f, 0.85f);
                    outR = outR * (1.0f - d) + avgR * d;
                    outG = outG * (1.0f - d) + avgG * d;
                    outB = outB * (1.0f - d) + avgB * d;
                }

                if (portraitBlur > 0.02f) {
                    float nx = (x - halfW) / std::max(1.0f, halfW * 0.68f);
                    float ny = (y - halfH) / std::max(1.0f, halfH * 0.72f);
                    float radial = std::sqrt(nx * nx + ny * ny);
                    float blurWeight = std::clamp((radial - 0.65f) * 1.4f, 0.0f, 1.0f) * std::clamp(portraitBlur, 0.0f, 1.0f);
                    if (blurWeight > 0.05f) {
                        int rB = 0, gB = 0, bB = 0, taps = 0;
                        int rad = 2;
                        for (int dy = -rad; dy <= rad; ++dy) {
                            int sy = std::clamp(y + dy * 2, 0, height - 1);
                            for (int dx = -rad; dx <= rad; ++dx) {
                                int sx = std::clamp(x + dx * 2, 0, width - 1);
                                uint32_t p = static_cast<uint32_t>(copy[sy * width + sx]);
                                rB += (p >> 16) & 0xFF;
                                gB += (p >> 8) & 0xFF;
                                bB += p & 0xFF;
                                ++taps;
                            }
                        }
                        outR = outR * (1.0f - blurWeight) + (rB / static_cast<float>(taps)) * blurWeight;
                        outG = outG * (1.0f - blurWeight) + (gB / static_cast<float>(taps)) * blurWeight;
                        outB = outB * (1.0f - blurWeight) + (bB / static_cast<float>(taps)) * blurWeight;
                    }
                }

                if (sharpness > 0.02f) {
                    float s = std::clamp(sharpness, 0.0f, 1.5f);
                    outR = outR + (origR - avgR) * s;
                    outG = outG + (origG - avgG) * s;
                    outB = outB + (origB - avgB) * s;
                }

                px[idx] = static_cast<jint>(
                    (a << 24) |
                    (clamp255(outR) << 16) |
                    (clamp255(outG) << 8) |
                    clamp255(outB)
                );
            }
        }
    }

    env->ReleaseIntArrayElements(jPixels, px, 0);
}

extern "C" JNIEXPORT jintArray JNICALL
Java_com_adie_builder_nativebridge_NativeEngine_computeLumaHistogram(
        JNIEnv* env, jobject /* thiz */, jintArray jPixels) {
    jintArray result = env->NewIntArray(64);
    if (!jPixels || !result) return result;
    jsize len = env->GetArrayLength(jPixels);
    jint* px = env->GetIntArrayElements(jPixels, nullptr);
    if (!px) return result;

    std::vector<jint> bins(64, 0);
    int step = std::max(1, static_cast<int>(len / 12000));
    for (jsize i = 0; i < len; i += step) {
        uint32_t c = static_cast<uint32_t>(px[i]);
        int r = (c >> 16) & 0xFF;
        int g = (c >> 8) & 0xFF;
        int b = c & 0xFF;
        int luma = (77 * r + 150 * g + 29 * b) >> 8;
        int bin = std::clamp(luma >> 2, 0, 63);
        bins[bin]++;
    }
    env->ReleaseIntArrayElements(jPixels, px, JNI_ABORT);
    env->SetIntArrayRegion(result, 0, 64, bins.data());
    return result;
}
