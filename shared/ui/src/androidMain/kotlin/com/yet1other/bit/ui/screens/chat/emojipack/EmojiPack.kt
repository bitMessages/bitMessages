package com.yet1other.bit.ui.screens.chat.emojipack

import android.content.Context
import android.content.res.AssetManager
import android.graphics.Bitmap
import android.util.LruCache
import android.util.Log
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/**
 * The optional emoji pack: an EPK3 file at `app/androidApp/src/main/assets/emoji.pack` (docs/licenses/emoji-pack.md).
 * The repository ships none. Without the file, or when it is damaged, [images] returns null and the caller keeps
 * the system emoji font.
 */
internal object EmojiPack {
    const val ASSET_NAME = "emoji.pack"
    private const val TAG = "EmojiPack"

    private val lock = Any()
    private var opened = false
    private var reader: EmojiPackReader? = null
    private val bitmaps = LruCache<Int, Bitmap>(64)

    /**
     * One 64 by 64 image per emoji in [text] (spaces between them are skipped), or null when there is no pack or any
     * part of [text] is not an emoji the pack has. Reads the file, so call it off the main thread.
     */
    fun images(context: Context, text: String): List<Bitmap>? {
        val keys = EmojiPackKeys.split(text) ?: return null
        val pack = open(context.applicationContext.assets) ?: return null
        return keys.map { key -> bitmap(pack, key) ?: return null }
    }

    private fun bitmap(pack: EmojiPackReader, key: Int): Bitmap? {
        bitmaps.get(key)?.let { return it }
        val bitmap = try {
            pack.emoji(key / EmojiPackKeys.PAGE, key % EmojiPackKeys.PAGE)
        } catch (e: Exception) {
            // IOException for a damaged record; anything else is a bug in the reader. Either way, stop using the pack.
            Log.w(TAG, "emoji.pack is damaged; using the system emoji font", e)
            synchronized(lock) { reader = null }
            null
        } ?: return null
        bitmaps.put(key, bitmap)
        return bitmap
    }

    private fun open(assets: AssetManager): EmojiPackReader? = synchronized(lock) {
        if (!opened) {
            opened = true
            reader = try {
                EmojiPackReader(map(assets))
            } catch (_: FileNotFoundException) {
                null
            } catch (e: Exception) {
                Log.w(TAG, "emoji.pack can't be read; using the system emoji font", e)
                null
            }
        }
        reader
    }

    /** Maps the asset when it is stored uncompressed (androidApp sets noCompress "pack"), else reads it. */
    private fun map(assets: AssetManager): ByteBuffer =
        try {
            assets.openFd(ASSET_NAME).use { fd ->
                FileInputStream(fd.fileDescriptor).channel.use { channel ->
                    channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.length)
                }
            }
        } catch (e: FileNotFoundException) {
            // openFd also fails this way for a compressed asset, so try a plain read before giving up.
            assets.open(ASSET_NAME).use { ByteBuffer.wrap(it.readBytes()) }
        }
}

/** Finds an emoji's key in the pack from Telegram's emoji order, the way Telegram does: without U+FE0F, then aliases. */
internal object EmojiPackKeys {
    const val PAGE = 4096

    private val keys: Map<String, Int> by lazy {
        val map = HashMap<String, Int>(4096)
        TELEGRAM_EMOJI_PAGES.forEachIndexed { page, lines ->
            lines.split('\n').forEachIndexed { index, emoji ->
                map.putIfAbsent(emoji, page * PAGE + index)
                map.putIfAbsent(emoji.withoutVs16(), page * PAGE + index)
            }
        }
        TELEGRAM_EMOJI_ALIASES.split('\n').forEach { line ->
            val (old, new) = line.split('\t')
            map[new]?.let { map.putIfAbsent(old, it) }
        }
        map
    }

    private val longest: Int by lazy { keys.keys.maxOf { it.length } }

    /** The key of [emoji] alone, or null. */
    fun key(emoji: String): Int? = keys[emoji] ?: keys[emoji.withoutVs16()]

    /** Keys for each emoji in [text], longest match first; null if anything else is in it. */
    fun split(text: String): List<Int>? {
        val plain = text.withoutVs16()
        val result = ArrayList<Int>(3)
        var i = 0
        while (i < plain.length) {
            if (plain[i].isWhitespace()) {
                i++
                continue
            }
            var end = minOf(plain.length, i + longest)
            var found: Int? = null
            while (end > i) {
                found = keys[plain.substring(i, end)]
                if (found != null) break
                end--
            }
            result += found ?: return null
            i = end
        }
        return result.ifEmpty { null }
    }

    private fun String.withoutVs16(): String = replace("️", "")
}
