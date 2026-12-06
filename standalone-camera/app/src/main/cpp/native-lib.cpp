#include <jni.h>
#include <cstdint>
#include <cmath>
#include <vector>
#include <array>
#include <algorithm>

namespace {
inline int clamp255(float v) {
    if (v < 0.0f) return 0;
    if (v > 255.0f) return 255;
    return static_cast<int>(v + 0.5f);
}

inline int lumaAt(uint32_t argb) {
    int r = (argb >> 16) & 0xFF;
    int g = (argb >> 8) & 0xFF;
    int b = argb & 0xFF;
    return (77 * r + 150 * g + 29 * b) >> 8;
}

// Fast block alignment between base frame and secondary frame on center crop
void findBestShift(const jint* base, const jint* alt, int w, int h, int& outDx, int& outDy) {
    int cx = w / 2;
    int cy = h / 2;
    int halfBox = std::min({w / 5, h / 5, 96});
    int bestDx = 0, bestDy = 0;
    long long bestSad = 9223372036854775807LL;

    for (int dy = -8; dy <= 8; dy += 2) {
        for (int dx = -8; dx <= 8; dx += 2) {
            long long sad = 0;
            for (int y = cy - halfBox; y < cy + halfBox; y += 3) {
                int sy = std::clamp(y + dy, 0, h - 1);
                for (int x = cx - halfBox; x < cx + halfBox; x += 3) {
                    int sx = std::clamp(x + dx, 0, w - 1);
                    int l0 = lumaAt(static_cast<uint32_t>(base[y * w + x]));
                    int l1 = lumaAt(static_cast<uint32_t>(alt[sy * w + sx]));
                    sad += std::abs(l0 - l1);
                }
            }
            if (sad < bestSad) {
                bestSad = sad;
                bestDx = dx;
                bestDy = dy;
            }
        }
    }
    outDx = bestDx;
    outDy = bestDy;
}
} // namespace

extern "C" JNIEXPORT void JNICALL
Java_com_adie_procamera_nativebridge_NativeImagingEngine_mergeBurstFrames(
        JNIEnv* env,
        jobject /* thiz */,
        jintArray jFrame0,
        jintArray jFrame1,
        jintArray jFrame2,
        jint width,
        jint height) {
    if (!jFrame0 || !jFrame1 || !jFrame2 || width <= 32 || height <= 32) return;
    jint* f0 = env->GetIntArrayElements(jFrame0, nullptr);
    jint* f1 = env->GetIntArrayElements(jFrame1, nullptr);
    jint* f2 = env->GetIntArrayElements(jFrame2, nullptr);
    if (!f0 || !f1 || !f2) {
        if (f0) env->ReleaseIntArrayElements(jFrame0, f0, JNI_ABORT);
        if (f1) env->ReleaseIntArrayElements(jFrame1, f1, JNI_ABORT);
        if (f2) env->ReleaseIntArrayElements(jFrame2, f2, JNI_ABORT);
        return;
    }

    int dx1 = 0, dy1 = 0, dx2 = 0, dy2 = 0;
    findBestShift(f0, f1, width, height, dx1, dy1);
    findBestShift(f0, f2, width, height, dx2, dy2);

    for (int y = 0; y < height; ++y) {
        int y1 = std::clamp(y + dy1, 0, height - 1);
        int y2 = std::clamp(y + dy2, 0, height - 1);
        for (int x = 0; x < width; ++x) {
            int idx = y * width + x;
            uint32_t c0 = static_cast<uint32_t>(f0[idx]);
            uint32_t c1 = static_cast<uint32_t>(f1[y1 * width + std::clamp(x + dx1, 0, width - 1)]);
            uint32_t c2 = static_cast<uint32_t>(f2[y2 * width + std::clamp(x + dx2, 0, width - 1)]);

            int l0 = lumaAt(c0);
            int l1 = lumaAt(c1);
            int l2 = lumaAt(c2);

            float w1 = (std::abs(l1 - l0) < 26) ? 1.0f : 0.12f;
            float w2 = (std::abs(l2 - l0) < 26) ? 1.0f : 0.12f;
            float wSum = 1.0f + w1 + w2;

            float r = (((c0 >> 16) & 0xFF) + w1 * ((c1 >> 16) & 0xFF) + w2 * ((c2 >> 16) & 0xFF)) / wSum;
            float g = (((c0 >> 8) & 0xFF) + w1 * ((c1 >> 8) & 0xFF) + w2 * ((c2 >> 8) & 0xFF)) / wSum;
            float b = ((c0 & 0xFF) + w1 * (c1 & 0xFF) + w2 * (c2 & 0xFF)) / wSum;

            uint32_t a = (c0 >> 24) & 0xFF;
            f0[idx] = static_cast<jint>((a << 24) | (clamp255(r) << 16) | (clamp255(g) << 8) | clamp255(b));
        }
    }

    env->ReleaseIntArrayElements(jFrame2, f2, JNI_ABORT);
    env->ReleaseIntArrayElements(jFrame1, f1, JNI_ABORT);
    env->ReleaseIntArrayElements(jFrame0, f0, 0);
}

extern "C" JNIEXPORT void JNICALL
Java_com_adie_procamera_nativebridge_NativeImagingEngine_processComputationalPhoto(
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
        jfloat portraitBlur,
        jfloat faceCxNorm,
        jfloat faceCyNorm,
        jfloat faceRadiusNorm,
        jboolean autoToneOptimize) {
    if (!jPixels || width <= 4 || height <= 4) return;
    jint* px = env->GetIntArrayElements(jPixels, nullptr);
    if (!px) return;

    const int count = width * height;

    // 1. Analyze scene histogram & face brightness for dehaze + face-aware fill light
    std::array<int, 256> hist{};
    int totalSamples = 0;
    double faceLumaSum = 0.0;
    int faceSamples = 0;

    const bool hasFace = faceRadiusNorm > 0.02f;
    const float fCx = faceCxNorm * width;
    const float fCy = faceCyNorm * height;
    const float fR = faceRadiusNorm * std::min(width, height);
    const float fR2 = std::max(1.0f, fR * fR);

    for (int y = 0; y < height; y += 3) {
        for (int x = 0; x < width; x += 3) {
            int l = lumaAt(static_cast<uint32_t>(px[y * width + x]));
            hist[std::clamp(l, 0, 255)]++;
            totalSamples++;
            if (hasFace) {
                float dx = x - fCx;
                float dy = y - fCy;
                if (dx * dx + dy * dy <= fR2) {
                    faceLumaSum += l / 255.0;
                    faceSamples++;
                }
            }
        }
    }

    float p02Luma = 0.0f;
    float p96Luma = 1.0f;
    if (totalSamples > 0) {
        int acc = 0;
        int t02 = static_cast<int>(totalSamples * 0.02f);
        int t96 = static_cast<int>(totalSamples * 0.96f);
        bool got02 = false;
        for (int i = 0; i < 256; ++i) {
            acc += hist[i];
            if (!got02 && acc >= t02) {
                p02Luma = i / 255.0f;
                got02 = true;
            }
            if (acc >= t96) {
                p96Luma = i / 255.0f;
                break;
            }
        }
    }

    // Remove gray sensor/haze pedestal without crushing real shadows
    const float autoBlackPedestal = autoToneOptimize ? std::clamp(p02Luma * 0.82f, 0.0f, 0.14f) : 0.0f;
    float faceAutoEv = 0.0f;
    if (autoToneOptimize) {
        float subjectLuma = (faceSamples > 10) ? static_cast<float>(faceLumaSum / faceSamples) : (p02Luma + p96Luma) * 0.38f;
        if (subjectLuma < 0.42f && subjectLuma > 0.03f) {
            // Smoothly lift dark indoor faces (like photos 1 & 2) toward luminous ~0.46 target
            faceAutoEv = std::clamp((0.44f - subjectLuma) * 2.1f, 0.0f, 1.05f);
        }
    }

    const float baseGain = std::pow(2.0f, std::clamp(exposureEv + faceAutoEv * 0.45f, -2.5f, 2.5f));
    const float halfW = width * 0.5f;
    const float halfH = height * 0.5f;
    const float maxR2 = halfW * halfW + halfH * halfH;

    // 2. Pass 1: Dehaze, Face-Aware Fill Light, Filmic S-Curve, Natural Skin Warmth & Highlight Shoulder
    for (int y = 0; y < height; ++y) {
        for (int x = 0; x < width; ++x) {
            const int idx = y * width + x;
            const uint32_t argb = static_cast<uint32_t>(px[idx]);
            const uint32_t a = (argb >> 24) & 0xFF;

            float r = ((argb >> 16) & 0xFF) / 255.0f;
            float g = ((argb >> 8) & 0xFF) / 255.0f;
            float b = (argb & 0xFF) / 255.0f;

            // Black-level haze subtraction + normalization (eliminates milky low-light gray veil)
            float ped = autoBlackPedestal + blackPoint * 0.10f;
            if (ped > 0.001f) {
                float denom = std::max(0.35f, 1.0f - ped);
                r = std::max(0.0f, (r - ped) / denom);
                g = std::max(0.0f, (g - ped) / denom);
                b = std::max(0.0f, (b - ped) / denom);
            }

            // Spatial face fill light (lifts face & shoulders smoothly while preserving dark background)
            float localGain = baseGain;
            if (hasFace && faceAutoEv > 0.05f) {
                float dx = (x - fCx) / std::max(1.0f, fR * 2.2f);
                float dy = (y - fCy) / std::max(1.0f, fR * 2.6f);
                float d2 = dx * dx + dy * dy;
                float faceWeight = std::exp(-d2 * 1.15f);
                localGain *= std::pow(2.0f, faceAutoEv * 0.65f * faceWeight);
            }

            r *= localGain;
            g *= localGain;
            b *= localGain;

            // Midtone shadow curve (multiplicative gamma-like lift, NEVER flat additive gray!)
            float luma = 0.299f * r + 0.587f * g + 0.114f * b;
            if (shadowLift > 0.01f && luma > 0.02f && luma < 0.55f) {
                float curveBoost = 1.0f + shadowLift * 0.55f * (1.0f - luma / 0.55f) * (luma / (luma + 0.06f));
                r *= curveBoost;
                g *= curveBoost;
                b *= curveBoost;
            }

            // Soft-knee highlight recovery (protects bright windows/lamps like photo 2)
            luma = 0.299f * r + 0.587f * g + 0.114f * b;
            if (luma > 0.72f) {
                float knee = 0.72f + (luma - 0.72f) / (1.0f + (luma - 0.72f) * (1.2f + highlightRecover * 2.0f));
                float scale = knee / std::max(0.001f, luma);
                r *= scale; g *= scale; b *= scale;
            }

            // Filmic S-Curve Contrast (keeps deep blacks & luminous skin highlights)
            float effContrast = contrast * (autoToneOptimize ? 1.07f : 1.0f);
            r = std::clamp(r, 0.0f, 1.0f);
            g = std::clamp(g, 0.0f, 1.0f);
            b = std::clamp(b, 0.0f, 1.0f);
            r = (r - 0.5f) * effContrast + 0.5f;
            g = (g - 0.5f) * effContrast + 0.5f;
            b = (b - 0.5f) * effContrast + 0.5f;

            // Natural warmth & tint
            float effWarmth = warmth + (autoToneOptimize ? 0.05f : 0.0f);
            r += effWarmth * 0.07f;
            b -= effWarmth * 0.07f;
            g += tint * 0.06f;

            // Saturation
            float gray = 0.299f * r + 0.587f * g + 0.114f * b;
            float effSat = saturation * (autoToneOptimize ? 1.06f : 1.0f);
            r = gray + (r - gray) * effSat;
            g = gray + (g - gray) * effSat;
            b = gray + (b - gray) * effSat;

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

    // 3. Pass 2: Edge-Preserving Bilateral Skin Denoise + Portrait Bokeh + Luma-Only Crisp Sharpening
    if (denoise > 0.02f || sharpness > 0.02f || portraitBlur > 0.02f) {
        std::vector<jint> copy(px, px + count);
        const float rangeThresh = 26.0f + denoise * 30.0f;
        const float sCenterX = hasFace ? fCx : halfW;
        const float sCenterY = hasFace ? fCy : halfH;
        const float sRadX = hasFace ? std::max(width * 0.22f, fR * 1.65f) : halfW * 0.65f;
        const float sRadY = hasFace ? std::max(height * 0.28f, fR * 2.15f) : halfH * 0.72f;

        for (int y = 2; y < height - 2; ++y) {
            for (int x = 2; x < width - 2; ++x) {
                const int idx = y * width + x;
                const uint32_t c = static_cast<uint32_t>(copy[idx]);
                const uint32_t a = (c >> 24) & 0xFF;

                const float cR = (c >> 16) & 0xFF;
                const float cG = (c >> 8) & 0xFF;
                const float cB = c & 0xFF;
                const float cLuma = 0.299f * cR + 0.587f * cG + 0.114f * cB;

                // Edge-preserving bilateral smooth (cleans skin blotches, keeps hair/eyes sharp!)
                float bR = 0.0f, bG = 0.0f, bB = 0.0f, wSum = 0.0f;
                float avgLuma = 0.0f;
                for (int dy = -1; dy <= 1; ++dy) {
                    for (int dx = -1; dx <= 1; ++dx) {
                        uint32_t n = static_cast<uint32_t>(copy[(y + dy) * width + (x + dx)]);
                        float nR = (n >> 16) & 0xFF;
                        float nG = (n >> 8) & 0xFF;
                        float nB = n & 0xFF;
                        float nLuma = 0.299f * nR + 0.587f * nG + 0.114f * nB;
                        avgLuma += nLuma;

                        float diff = std::abs(nLuma - cLuma);
                        float weight = (diff < rangeThresh) ? (1.0f - diff / rangeThresh) : 0.04f;
                        bR += nR * weight;
                        bG += nG * weight;
                        bB += nB * weight;
                        wSum += weight;
                    }
                }
                avgLuma /= 9.0f;

                float outR = cR, outG = cG, outB = cB;
                if (denoise > 0.02f && wSum > 0.01f) {
                    float d = std::clamp(denoise * 1.1f, 0.0f, 0.88f);
                    outR = cR * (1.0f - d) + (bR / wSum) * d;
                    outG = cG * (1.0f - d) + (bG / wSum) * d;
                    outB = cB * (1.0f - d) + (bB / wSum) * d;
                }

                // Portrait Mode subject-aware bokeh
                if (portraitBlur > 0.02f) {
                    float nx = (x - sCenterX) / std::max(1.0f, sRadX);
                    float ny = (y - sCenterY) / std::max(1.0f, sRadY);
                    float radial = std::sqrt(nx * nx + ny * ny);
                    float blurWeight = std::clamp((radial - 0.85f) * 1.35f, 0.0f, 1.0f) * std::clamp(portraitBlur, 0.0f, 1.0f);
                    if (blurWeight > 0.05f) {
                        int rB = 0, gB = 0, bB_acc = 0, taps = 0;
                        for (int dy = -2; dy <= 2; ++dy) {
                            int sy = std::clamp(y + dy * 2, 0, height - 1);
                            for (int dx = -2; dx <= 2; ++dx) {
                                int sx = std::clamp(x + dx * 2, 0, width - 1);
                                uint32_t p = static_cast<uint32_t>(copy[sy * width + sx]);
                                rB += (p >> 16) & 0xFF;
                                gB += (p >> 8) & 0xFF;
                                bB_acc += p & 0xFF;
                                ++taps;
                            }
                        }
                        outR = outR * (1.0f - blurWeight) + (rB / static_cast<float>(taps)) * blurWeight;
                        outG = outG * (1.0f - blurWeight) + (gB / static_cast<float>(taps)) * blurWeight;
                        outB = outB * (1.0f - blurWeight) + (bB_acc / static_cast<float>(taps)) * blurWeight;
                    }
                }

                // Luma-only thresholded unsharp sharpening (sharpens hair & eyes, ignores flat noise!)
                if (sharpness > 0.02f) {
                    float detail = cLuma - avgLuma;
                    if (std::abs(detail) > 3.5f) {
                        float delta = detail * std::clamp(sharpness, 0.0f, 1.35f);
                        outR += delta;
                        outG += delta;
                        outB += delta;
                    }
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
