package com.xavior.baiyunkeys.qr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 从相册选中的图片里解二维码。
 *
 * 照片由系统照片选择器（PickVisualMedia）提供，只授予这一张图的临时读取 URI，
 * 所以这里不需要 READ_MEDIA_IMAGES / READ_EXTERNAL_STORAGE 之类的存储权限。
 * 解码在后台线程调用，URI 授权只在本次 Activity 生命周期内有意义，不做持久化。
 */
internal object QrImageDecoder {

    /** 图片可能来自高像素截图；先按最长边降采样，限制 ARGB_8888 的内存占用。 */
    private const val MAX_DIMENSION = 2048

    /** 解码成功返回二维码原文；图片打不开或没有可用的二维码时返回 null。 */
    fun decode(context: Context, uri: Uri): String? {
        val bitmap = runCatching { loadBitmap(context, uri) }.getOrNull() ?: return null
        return try {
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            decodeQrPixels(bitmap.width, bitmap.height, pixels)
        } finally {
            bitmap.recycle()
        }
    }

    private fun loadBitmap(context: Context, uri: Uri): Bitmap {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            // getPixels 需要软件位图，不能拿 ImageDecoder 默认的硬件位图。
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val width = info.size.width
            val height = info.size.height
            val longest = max(width, height)
            if (longest > MAX_DIMENSION) {
                val scale = MAX_DIMENSION.toFloat() / longest
                decoder.setTargetSize(
                    (width * scale).roundToInt().coerceAtLeast(1),
                    (height * scale).roundToInt().coerceAtLeast(1),
                )
            }
        }
    }
}

/** 纯像素解码：不依赖 Bitmap/Context，便于 JVM 单测。 */
internal fun decodeQrPixels(width: Int, height: Int, pixels: IntArray): String? {
    if (width <= 0 || height <= 0 || pixels.size != width * height) return null
    val reader = MultiFormatReader().apply {
        setHints(
            mapOf(
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                DecodeHintType.TRY_HARDER to true,
                DecodeHintType.CHARACTER_SET to "UTF-8",
            ),
        )
    }
    return runCatching {
        val source = RGBLuminanceSource(width, height, pixels)
        val bitmap = BinaryBitmap(HybridBinarizer(source))
        reader.decodeWithState(bitmap).text
    }.getOrNull()?.takeIf { it.isNotBlank() }
}
