package com.memento.media

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.CancellationSignal
import android.util.LruCache
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * Bounded LRU thumbnail cache using ContentResolver.loadThumbnail (API 29+).
 * Never decodes full-resolution images for gallery cells and cancels promptly when scrolled offscreen.
 */
class ThumbnailLoader(private val context: Context) {
    val revision = kotlinx.coroutines.flow.MutableStateFlow(0L)
    private val maxMemoryKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt()
    private val cacheSizeKb = maxOf(8 * 1024, maxMemoryKb / 10) // ~10% heap, min 8 MB

    private val cache = object : LruCache<String, Bitmap>(cacheSizeKb) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }

    fun getCached(uriString: String, maxSizePx: Int): Bitmap? = cache.get("$uriString@$maxSizePx")

    suspend fun loadThumbnail(uriString: String, maxSizePx: Int = 480): Bitmap? {
        val key = "$uriString@$maxSizePx"
        val version = revision.value
        cache.get(key)?.let { return it }

        return withContext(Dispatchers.IO) {
            suspendCancellableCoroutine { continuation ->
                val signal = CancellationSignal()
                continuation.invokeOnCancellation { signal.cancel() }
                try {
                    val uri = Uri.parse(uriString)
                    val bitmap = context.contentResolver.loadThumbnail(
                        uri,
                        Size(maxSizePx, maxSizePx),
                        signal,
                    )
                    val current = synchronized(cache) {
                        if (version == revision.value) bitmap.also { cache.put(key, it) } else null
                    }
                    if (continuation.isActive) continuation.resume(current)
                } catch (_: Exception) {
                    if (continuation.isActive) continuation.resume(null)
                }
            }
        }
    }

    fun clear() = synchronized(cache) {
        revision.value++
        cache.evictAll()
    }
}
