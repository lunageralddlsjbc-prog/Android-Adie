package com.adie.builder.nativebridge

object NativeEngine {
    init {
        System.loadLibrary("adie_native")
    }

    external fun getNativeEngineInfo(): String
    external fun scanCodeIssues(code: String, filename: String): String
    external fun computeIntegrityHash(input: String): String

    external fun processPhotoPixels(
        pixels: IntArray,
        width: Int,
        height: Int,
        exposureEv: Float,
        contrast: Float,
        saturation: Float,
        warmth: Float,
        tint: Float,
        shadowLift: Float,
        highlightRecover: Float,
        blackPoint: Float,
        sharpness: Float,
        denoise: Float,
        vignette: Float,
        portraitBlur: Float
    )

    external fun computeLumaHistogram(pixels: IntArray): IntArray
}
