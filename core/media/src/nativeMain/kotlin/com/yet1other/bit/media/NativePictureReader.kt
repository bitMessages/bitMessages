package com.yet1other.bit.media

import dev.zacsweers.metro.Inject
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.DoubleVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.LongVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.refTo
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDataCreateMutable
import platform.CoreFoundation.CFDataGetBytePtr
import platform.CoreFoundation.CFDataGetLength
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionaryGetValue
import platform.CoreFoundation.CFMutableDictionaryRef
import platform.CoreFoundation.CFNumberCreate
import platform.CoreFoundation.CFNumberGetValue
import platform.CoreFoundation.CFNumberRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringCreateWithCString
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.CFURLCreateFromFileSystemRepresentation
import platform.CoreFoundation.kCFBooleanFalse
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFNumberDoubleType
import platform.CoreFoundation.kCFNumberLongLongType
import platform.CoreFoundation.kCFStringEncodingUTF8
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGBitmapContextCreateImage
import platform.CoreGraphics.CGBitmapContextGetBytesPerRow
import platform.CoreGraphics.CGBitmapContextGetData
import platform.CoreGraphics.CGBitmapContextGetHeight
import platform.CoreGraphics.CGBitmapContextGetWidth
import platform.CoreGraphics.CGColorSpaceCreateWithName
import platform.CoreGraphics.CGContextDrawImage
import platform.CoreGraphics.CGContextFillRect
import platform.CoreGraphics.CGContextRef
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGContextSetInterpolationQuality
import platform.CoreGraphics.CGContextSetRGBFillColor
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageGetHeight
import platform.CoreGraphics.CGImageGetWidth
import platform.CoreGraphics.CGImageRef
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.kCGColorSpaceSRGB
import platform.CoreGraphics.kCGInterpolationHigh
import platform.ImageIO.CGImageDestinationAddImage
import platform.ImageIO.CGImageDestinationCreateWithData
import platform.ImageIO.CGImageDestinationFinalize
import platform.ImageIO.CGImageSourceCopyPropertiesAtIndex
import platform.ImageIO.CGImageSourceCreateThumbnailAtIndex
import platform.ImageIO.CGImageSourceCreateWithURL
import platform.ImageIO.CGImageSourceRef
import platform.ImageIO.kCGImageDestinationLossyCompressionQuality
import platform.ImageIO.kCGImagePropertyPixelHeight
import platform.ImageIO.kCGImagePropertyPixelWidth
import platform.ImageIO.kCGImageSourceCreateThumbnailFromImageAlways
import platform.ImageIO.kCGImageSourceCreateThumbnailWithTransform
import platform.ImageIO.kCGImageSourceShouldCache
import platform.ImageIO.kCGImageSourceThumbnailMaxPixelSize

/**
 * ImageIO turns a picture upright by its EXIF and reads JPEG, PNG, WebP and HEIC by parts to about the size asked for.
 * A file that ends too early gives a picture without its rest: ImageIO calls it complete, whichever way it is asked.
 * Android refuses such a file.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
@Inject
internal class NativePictureReader : PictureReader {
    override fun read(path: String, maxSide: Int): Picture? = autoreleasepool {
        val source = open(path) ?: return@autoreleasepool null
        try {
            if (source.pixels() !in 1..DefaultPhotoEncoder.MAX_PIXELS) return@autoreleasepool null
            val image = source.upright(maxSide) ?: return@autoreleasepool null
            try {
                val (width, height) = fitted(CGImageGetWidth(image).toInt(), CGImageGetHeight(image).toInt(), maxSide)
                drawn(image, width, height)
            } finally {
                CGImageRelease(image)
            }
        } finally {
            CFRelease(source)
        }
    }

    private fun open(path: String): CGImageSourceRef? = memScoped {
        val bytes = path.encodeToByteArray()
        val url =
            CFURLCreateFromFileSystemRepresentation(null, bytes.toUByteArray().refTo(0), bytes.size.toLong(), false)
                ?: return null
        val options = dictionary { CFDictionaryAddValue(it, kCGImageSourceShouldCache, kCFBooleanFalse) }
        try {
            CGImageSourceCreateWithURL(url, options)
        } finally {
            CFRelease(options)
            CFRelease(url)
        }
    }

    /** What the header says; 0 when it says nothing. */
    private fun CGImageSourceRef.pixels(): Long {
        val properties = CGImageSourceCopyPropertiesAtIndex(this, 0u, null) ?: return 0
        fun number(key: CFStringRef?): Long = memScoped {
            val value = alloc<LongVar>()
            val number: CFNumberRef = CFDictionaryGetValue(properties, key)?.reinterpret() ?: return 0
            if (CFNumberGetValue(number, kCFNumberLongLongType, value.ptr)) value.value else 0
        }
        val sides = number(kCGImagePropertyPixelWidth) to number(kCGImagePropertyPixelHeight)
        CFRelease(properties)
        return if (sides.first in 1..Int.MAX_VALUE && sides.second in 1..Int.MAX_VALUE) sides.first * sides.second
        else 0
    }

    private fun CGImageSourceRef.upright(maxSide: Int): CGImageRef? = memScoped {
        val side = alloc<LongVar>().also { it.value = maxSide.toLong() }
        val number = CFNumberCreate(null, kCFNumberLongLongType, side.ptr)
        val options = dictionary {
            // Always: the small picture that a camera puts into its file is another one.
            CFDictionaryAddValue(it, kCGImageSourceCreateThumbnailFromImageAlways, kCFBooleanTrue)
            CFDictionaryAddValue(it, kCGImageSourceCreateThumbnailWithTransform, kCFBooleanTrue)
            CFDictionaryAddValue(it, kCGImageSourceThumbnailMaxPixelSize, number)
        }
        try {
            CGImageSourceCreateThumbnailAtIndex(this@upright, 0u, options)
        } finally {
            CFRelease(options)
            CFRelease(number)
        }
    }
}

/** [image] on white in sRGB, eight bits a colour. */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private fun drawn(image: CGImageRef, width: Int, height: Int): NativePicture? {
    val space = CGColorSpaceCreateWithName(kCGColorSpaceSRGB) ?: return null
    val context =
        CGBitmapContextCreate(
            null,
            width.toULong(),
            height.toULong(),
            8u,
            0u,
            space,
            CGImageAlphaInfo.kCGImageAlphaNoneSkipLast.value,
        )
    CFRelease(space)
    if (context == null) return null
    val all = CGRectMake(0.0, 0.0, width.toDouble(), height.toDouble())
    CGContextSetRGBFillColor(context, 1.0, 1.0, 1.0, 1.0)
    CGContextFillRect(context, all)
    CGContextSetInterpolationQuality(context, kCGInterpolationHigh)
    CGContextDrawImage(context, all, image)
    return NativePicture(context)
}

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private class NativePicture(private var context: CGContextRef?) : Picture {
    override val width = CGBitmapContextGetWidth(context).toInt()
    override val height = CGBitmapContextGetHeight(context).toInt()

    private inline fun <T> withImage(block: (CGImageRef) -> T): T? {
        val image = CGBitmapContextCreateImage(context) ?: return null
        return try {
            block(image)
        } finally {
            CGImageRelease(image)
        }
    }

    override fun smaller(maxSide: Int): Picture {
        val (toWidth, toHeight) = fitted(width, height, maxSide)
        return checkNotNull(withImage { drawn(it, toWidth, toHeight) }) { "no memory for $toWidth x $toHeight" }
    }

    override fun jpeg(quality: Int): ByteArray? = autoreleasepool {
        withImage { image -> written(image, quality / 100.0) }
    }

    private fun written(image: CGImageRef, quality: Double): ByteArray? = memScoped {
        val data = CFDataCreateMutable(null, 0) ?: return null
        val type = CFStringCreateWithCString(null, "public.jpeg", kCFStringEncodingUTF8)
        val destination = CGImageDestinationCreateWithData(data, type, 1u, null)
        CFRelease(type)
        val number = CFNumberCreate(null, kCFNumberDoubleType, alloc<DoubleVar>().also { it.value = quality }.ptr)
        val options = dictionary { CFDictionaryAddValue(it, kCGImageDestinationLossyCompressionQuality, number) }
        try {
            if (destination == null) return null
            CGImageDestinationAddImage(destination, image, options)
            if (!CGImageDestinationFinalize(destination)) return null
            CFDataGetBytePtr(data)?.readBytes(CFDataGetLength(data).toInt())
        } finally {
            destination?.let { CFRelease(it) }
            CFRelease(options)
            CFRelease(number)
            CFRelease(data)
        }
    }

    override fun pixels(): Pixels {
        val row = CGBitmapContextGetBytesPerRow(context).toInt()
        val bytes = checkNotNull(CGBitmapContextGetData(context)).reinterpret<ByteVar>()
        fun at(index: Int) = bytes[index].toInt() and 0xFF
        return Pixels(
            width,
            height,
            IntArray(width * height) {
                val from = it / width * row + it % width * 4
                (0xFF shl 24) or (at(from) shl 16) or (at(from + 1) shl 8) or at(from + 2)
            },
        )
    }

    override fun close() {
        CGContextRelease(context)
        context = null
    }
}

/** The caller releases it. */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private inline fun dictionary(fill: (CFMutableDictionaryRef) -> Unit): CFMutableDictionaryRef =
    checkNotNull(
            CFDictionaryCreateMutable(null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr),
        )
        .also(fill)
