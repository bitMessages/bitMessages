package com.yet1other.bit.ui.common

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import com.yet1other.bit.media.Pixels
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.LongVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import platform.CoreFoundation.CFDataCreate
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionaryGetValue
import platform.CoreFoundation.CFNumberCreate
import platform.CoreFoundation.CFNumberGetValue
import platform.CoreFoundation.CFNumberRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFNumberLongLongType
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGColorSpaceCreateWithName
import platform.CoreGraphics.CGContextDrawImage
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageGetHeight
import platform.CoreGraphics.CGImageGetWidth
import platform.CoreGraphics.CGImageRef
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.kCGColorSpaceSRGB
import platform.ImageIO.CGImageSourceCopyPropertiesAtIndex
import platform.ImageIO.CGImageSourceCreateThumbnailAtIndex
import platform.ImageIO.CGImageSourceCreateWithData
import platform.ImageIO.CGImageSourceRef
import platform.ImageIO.kCGImagePropertyPixelHeight
import platform.ImageIO.kCGImagePropertyPixelWidth
import platform.ImageIO.kCGImageSourceCreateThumbnailFromImageAlways
import platform.ImageIO.kCGImageSourceThumbnailMaxPixelSize

/** ImageIO reads a JPEG by parts to about the size asked for, so a large one never stands in memory whole. */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal actual fun decodePhoto(jpeg: ByteArray, width: Int, height: Int): ImageBitmap? = autoreleasepool {
    if (jpeg.isEmpty()) return@autoreleasepool null
    val data =
        jpeg.usePinned { CFDataCreate(null, it.addressOf(0).reinterpret(), jpeg.size.toLong()) }
            ?: return@autoreleasepool null
    val source = CGImageSourceCreateWithData(data, null)
    try {
        val (fromWidth, fromHeight) = source?.size() ?: return@autoreleasepool null
        val image = source.thumbnail(coveringSide(fromWidth, fromHeight, width, height)) ?: return@autoreleasepool null
        try {
            image.toBitmap()
        } finally {
            CGImageRelease(image)
        }
    } finally {
        source?.let { CFRelease(it) }
        CFRelease(data)
    }
}

/** As the header says; null when it says nothing. */
@OptIn(ExperimentalForeignApi::class)
private fun CGImageSourceRef.size(): Pair<Int, Int>? {
    val properties = CGImageSourceCopyPropertiesAtIndex(this, 0u, null) ?: return null
    fun number(key: CFStringRef?): Int = memScoped {
        val value = alloc<LongVar>()
        val number: CFNumberRef = CFDictionaryGetValue(properties, key)?.reinterpret() ?: return 0
        if (CFNumberGetValue(number, kCFNumberLongLongType, value.ptr)) value.value.toInt() else 0
    }
    val size = number(kCGImagePropertyPixelWidth) to number(kCGImagePropertyPixelHeight)
    CFRelease(properties)
    return size.takeIf { it.first > 0 && it.second > 0 }
}

@OptIn(ExperimentalForeignApi::class)
private fun CGImageSourceRef.thumbnail(maxSide: Int): CGImageRef? = memScoped {
    val side = alloc<LongVar>().also { it.value = maxSide.toLong() }
    val number = CFNumberCreate(null, kCFNumberLongLongType, side.ptr)
    val options =
        CFDictionaryCreateMutable(null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
    CFDictionaryAddValue(options, kCGImageSourceCreateThumbnailFromImageAlways, kCFBooleanTrue)
    CFDictionaryAddValue(options, kCGImageSourceThumbnailMaxPixelSize, number)
    try {
        CGImageSourceCreateThumbnailAtIndex(this@thumbnail, 0u, options)
    } finally {
        CFRelease(options)
        CFRelease(number)
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun CGImageRef.toBitmap(): ImageBitmap? {
    val width = CGImageGetWidth(this).toInt()
    val height = CGImageGetHeight(this).toInt()
    if (width <= 0 || height <= 0) return null
    val bytes = ByteArray(width * height * 4)
    val space = CGColorSpaceCreateWithName(kCGColorSpaceSRGB) ?: return null
    val drawn = bytes.usePinned { pinned ->
        val context =
            CGBitmapContextCreate(
                pinned.addressOf(0),
                width.toULong(),
                height.toULong(),
                8u,
                (width * 4).toULong(),
                space,
                CGImageAlphaInfo.kCGImageAlphaNoneSkipLast.value,
            )
        if (context != null) {
            CGContextDrawImage(context, CGRectMake(0.0, 0.0, width.toDouble(), height.toDouble()), this)
            CGContextRelease(context)
        }
        context != null
    }
    CFRelease(space)
    return if (drawn) bitmap(width, height, ColorType.RGBA_8888, bytes) else null
}

internal actual fun imageOf(pixels: Pixels): ImageBitmap =
    bitmap(
        pixels.width,
        pixels.height,
        ColorType.BGRA_8888,
        ByteArray(pixels.argb.size * 4) { (pixels.argb[it / 4] ushr (it % 4 * 8)).toByte() },
    )

private fun bitmap(width: Int, height: Int, type: ColorType, bytes: ByteArray): ImageBitmap =
    Bitmap().run {
        installPixels(ImageInfo(width, height, type, ColorAlphaType.OPAQUE), bytes, width * 4)
        setImmutable()
        asComposeImageBitmap()
    }
