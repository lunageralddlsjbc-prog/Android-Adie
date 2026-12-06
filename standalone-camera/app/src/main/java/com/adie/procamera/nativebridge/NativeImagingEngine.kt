package com.adie.procamera.nativebridge

object NativeImagingEngine {
    init {
        System.loadLibrary("procam_native")
    }

    external fun mergeBurstFrames(
        frame0: IntArray,
        frame1: IntArray,
        frame2: IntArray,
        width: Int,
        height: Int
    )

    external fun processComputationalPhoto(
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
        portraitBlur: Float,
        faceCxNorm: Float,
        faceCyNorm: Float,
        faceRadiusNorm: Float,
        autoToneOptimize: Boolean
    )
}
