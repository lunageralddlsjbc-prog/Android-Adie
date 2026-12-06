package com.adie.procamera.processing

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.PointF
import android.media.FaceDetector
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.adie.procamera.model.*
import com.adie.procamera.nativebridge.NativeImagingEngine
import java.io.ByteArrayInputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ComputationalPhotoEngine(private val context: Context) {

    fun processBurstAndSave(
        jpegFrames: List<ByteArray>,
        mode: CameraCaptureMode,
        style: PhotographicStyle,
        customAdj: PhotoAdjustments,
        hdrEnabled: Boolean,
        aiEnhance: Boolean,
        mirrorHorizontally: Boolean,
        format: OutputPhotoFormat,
        isOpticalZoom: Boolean,
        zoomLabel: String
    ): Result<Uri> {
        return runCatching {
            require(jpegFrames.isNotEmpty()) { "No frames captured." }

            val bitmaps = jpegFrames.map { decodeOrientedBitmap(it, mirrorHorizontally) }
            val base = bitmaps.first().copy(Bitmap.Config.ARGB_8888, true)
            val w = base.width
            val h = base.height
            val pixels0 = IntArray(w * h)
            base.getPixels(pixels0, 0, w, 0, 0, w, h)

            // 1. Multi-frame C++17 aligned burst stacking when >= 3 frames available
            if (bitmaps.size >= 3 && bitmaps[1].width == w && bitmaps[1].height == h && bitmaps[2].width == w && bitmaps[2].height == h) {
                val p1 = IntArray(w * h)
                val p2 = IntArray(w * h)
                bitmaps[1].getPixels(p1, 0, w, 0, 0, w, h)
                bitmaps[2].getPixels(p2, 0, w, 0, 0, w, h)
                NativeImagingEngine.mergeBurstFrames(pixels0, p1, p2, w, h)
            }
            bitmaps.forEach { if (it !== base) it.recycle() }
            base.setPixels(pixels0, 0, w, 0, 0, w, h)

            // 2. Offline Face Detection (fixes dark faces against bright windows/night like photos 1 & 2)
            val (faceCx, faceCy, faceR) = detectPrimaryFaceNormalized(base)

            val baseStyle = if (style == PhotographicStyle.CUSTOM) customAdj else PhotoAdjustments(
                contrast = style.contrast,
                saturation = style.saturation,
                warmth = style.warmth,
                shadows = style.shadowLift,
                highlights = style.highlightRecover,
                sharpness = style.sharpness
            )

            val nightEv = if (mode == CameraCaptureMode.NIGHT) 0.35f else 0f
            val denoiseStrength = when {
                mode == CameraCaptureMode.NIGHT -> 0.48f
                aiEnhance -> 0.28f
                else -> 0.12f
            }
            val portraitBlur = if (mode == CameraCaptureMode.PORTRAIT) 0.76f else 0f
            val macroSharp = if (mode == CameraCaptureMode.MACRO) 0.38f else 0f

            NativeImagingEngine.processComputationalPhoto(
                pixels = pixels0,
                width = w,
                height = h,
                exposureEv = baseStyle.exposureEv + nightEv,
                contrast = baseStyle.contrast,
                saturation = baseStyle.saturation,
                warmth = baseStyle.warmth,
                tint = baseStyle.tint,
                shadowLift = if (hdrEnabled) maxOf(baseStyle.shadows, 0.24f) else baseStyle.shadows,
                highlightRecover = if (hdrEnabled) maxOf(baseStyle.highlights, 0.30f) else baseStyle.highlights,
                blackPoint = baseStyle.blackPoint,
                sharpness = baseStyle.sharpness + macroSharp + (if (aiEnhance) 0.14f else 0f),
                denoise = denoiseStrength,
                vignette = baseStyle.vignette,
                portraitBlur = portraitBlur,
                faceCxNorm = faceCx,
                faceCyNorm = faceCy,
                faceRadiusNorm = faceR,
                autoToneOptimize = hdrEnabled || aiEnhance
            )

            base.setPixels(pixels0, 0, w, 0, 0, w, h)
            val uri = saveBitmapToGallery(
                bitmap = base,
                format = format,
                note = "AdieProCamera | Mode:${mode.label} | Style:${style.label} | Frames:${jpegFrames.size} | Zoom:$zoomLabel (${if (isOpticalZoom) "Optical" else "Software/Digital"})"
            )
            base.recycle()
            uri
        }
    }

    fun applyAdjustmentsToBitmap(source: Bitmap, adj: PhotoAdjustments): Bitmap {
        val working = if (adj.rotationDeg != 0) {
            val m = Matrix().apply { postRotate(adj.rotationDeg.toFloat()) }
            Bitmap.createBitmap(source, 0, 0, source.width, source.height, m, true)
        } else {
            source.copy(Bitmap.Config.ARGB_8888, true)
        }
        val out = working.copy(Bitmap.Config.ARGB_8888, true)
        if (out !== working) working.recycle()

        val w = out.width
        val h = out.height
        val pixels = IntArray(w * h)
        out.getPixels(pixels, 0, w, 0, 0, w, h)
        val (faceCx, faceCy, faceR) = detectPrimaryFaceNormalized(out)

        NativeImagingEngine.processComputationalPhoto(
            pixels = pixels,
            width = w,
            height = h,
            exposureEv = adj.exposureEv + adj.brightness * 0.8f,
            contrast = adj.contrast + adj.brilliance * 0.15f,
            saturation = adj.saturation + adj.vibrance * 0.25f,
            warmth = adj.warmth,
            tint = adj.tint,
            shadowLift = adj.shadows,
            highlightRecover = adj.highlights,
            blackPoint = adj.blackPoint,
            sharpness = adj.sharpness,
            denoise = adj.noiseReduction,
            vignette = adj.vignette,
            portraitBlur = adj.portraitBlur,
            faceCxNorm = faceCx,
            faceCyNorm = faceCy,
            faceRadiusNorm = faceR,
            autoToneOptimize = false
        )
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    private fun detectPrimaryFaceNormalized(bmp: Bitmap): Triple<Float, Float, Float> {
        return runCatching {
            val targetW = 240
            val targetH = ((bmp.height * targetW) / bmp.width.coerceAtLeast(1)).coerceAtLeast(2)
            val evenW = targetW and 1.inv()
            val scaled = Bitmap.createScaledBitmap(bmp, evenW, targetH, true)
            val rgb565 = scaled.copy(Bitmap.Config.RGB_565, false)
            if (scaled !== bmp) scaled.recycle()

            val faces = arrayOfNulls<FaceDetector.Face>(2)
            val count = FaceDetector(rgb565.width, rgb565.height, 2).findFaces(rgb565, faces)
            rgb565.recycle()

            if (count > 0 && faces[0] != null) {
                val f = faces[0]!!
                val mid = PointF()
                f.getMidPoint(mid)
                val cx = (mid.x / evenW).coerceIn(0f, 1f)
                val cy = (mid.y / targetH).coerceIn(0f, 1f)
                val r = ((f.eyesDistance() * 2.1f) / minOf(evenW, targetH)).coerceIn(0.08f, 0.45f)
                Triple(cx, cy, r)
            } else {
                Triple(0.5f, 0.45f, 0f)
            }
        }.getOrDefault(Triple(0.5f, 0.45f, 0f))
    }

    private fun decodeOrientedBitmap(jpegBytes: ByteArray, mirror: Boolean): Bitmap {
        val exif = ExifInterface(ByteArrayInputStream(jpegBytes))
        val orientation = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        val raw = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size)
            ?: throw IllegalStateException("Failed to decode JPEG frame.")
        val m = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
        }
        if (mirror) m.postScale(-1f, 1f)
        if (m.isIdentity) return raw
        val transformed = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
        if (transformed !== raw) raw.recycle()
        return transformed
    }

    fun saveBitmapToGallery(bitmap: Bitmap, format: OutputPhotoFormat, note: String): Uri {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val name = "ADIE_CAM_$stamp.jpg"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.DESCRIPTION, note)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/AdieProCamera")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("MediaStore rejected image insert.")
        val quality = if (format == OutputPhotoFormat.JPEG_ULTRA_HDR) 98 else 95
        resolver.openOutputStream(uri)?.use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        return uri
    }
}
