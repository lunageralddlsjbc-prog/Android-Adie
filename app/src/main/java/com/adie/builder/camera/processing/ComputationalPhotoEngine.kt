package com.adie.builder.camera.processing

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.adie.builder.camera.model.*
import com.adie.builder.nativebridge.NativeEngine
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ComputationalPhotoEngine(private val context: Context) {

    fun processAndSaveCapturedPhoto(
        tempFile: File,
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
            val exif = ExifInterface(tempFile.absolutePath)
            val orientation = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)

            val rawBmp = BitmapFactory.decodeFile(tempFile.absolutePath)
                ?: throw IllegalStateException("Failed to decode captured image.")
            val orientedBmp = applyExifTransform(rawBmp, orientation, mirrorHorizontally)
            if (orientedBmp !== rawBmp) rawBmp.recycle()

            val mutable = orientedBmp.copy(Bitmap.Config.ARGB_8888, true)
            if (mutable !== orientedBmp) orientedBmp.recycle()

            val w = mutable.width
            val h = mutable.height
            val pixels = IntArray(w * h)
            mutable.getPixels(pixels, 0, w, 0, 0, w, h)

            val base = if (style == PhotographicStyle.CUSTOM) customAdj else PhotoAdjustments(
                contrast = style.contrast,
                saturation = style.saturation,
                warmth = style.warmth,
                shadows = style.shadowLift,
                highlights = style.highlightRecover,
                sharpness = style.sharpness
            )

            val nightBoost = if (mode == CameraCaptureMode.NIGHT) 0.45f else 0f
            val nightDenoise = if (mode == CameraCaptureMode.NIGHT) 0.42f else if (aiEnhance) 0.14f else 0f
            val portraitBlur = if (mode == CameraCaptureMode.PORTRAIT) 0.72f else 0f
            val macroSharp = if (mode == CameraCaptureMode.MACRO) 0.45f else 0f
            val hdrShadow = if (hdrEnabled) maxOf(base.shadows, 0.25f) else base.shadows
            val hdrHigh = if (hdrEnabled) maxOf(base.highlights, 0.28f) else base.highlights

            NativeEngine.processPhotoPixels(
                pixels = pixels,
                width = w,
                height = h,
                exposureEv = base.exposureEv + nightBoost,
                contrast = base.contrast,
                saturation = base.saturation,
                warmth = base.warmth,
                tint = base.tint,
                shadowLift = hdrShadow,
                highlightRecover = hdrHigh,
                blackPoint = base.blackPoint,
                sharpness = base.sharpness + macroSharp + (if (aiEnhance) 0.15f else 0f),
                denoise = nightDenoise,
                vignette = base.vignette,
                portraitBlur = portraitBlur
            )

            mutable.setPixels(pixels, 0, w, 0, 0, w, h)
            val uri = saveBitmapToGallery(
                bitmap = mutable,
                format = format,
                note = "AndroidAdie | Mode:${mode.label} | Style:${style.label} | Zoom:$zoomLabel (${if (isOpticalZoom) "Optical" else "Software/Digital"})"
            )
            mutable.recycle()
            tempFile.delete()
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

        NativeEngine.processPhotoPixels(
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
            portraitBlur = adj.portraitBlur
        )
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    fun saveBitmapToGallery(bitmap: Bitmap, format: OutputPhotoFormat, note: String): Uri {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val name = "ADIE_${stamp}.jpg"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.DESCRIPTION, note)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/AndroidAdieCamera")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("MediaStore rejected image insert.")

        val quality = if (format == OutputPhotoFormat.JPEG_ULTRA_HDR) 98 else 94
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

    private fun applyExifTransform(bmp: Bitmap, orientation: Int, mirror: Boolean): Bitmap {
        val m = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
        }
        if (mirror) m.postScale(-1f, 1f)
        if (m.isIdentity) return bmp
        return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
    }
}
