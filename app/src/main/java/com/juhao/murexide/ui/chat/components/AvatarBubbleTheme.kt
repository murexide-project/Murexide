package com.juhao.murexide.ui.chat.components

import android.content.Context
import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import com.juhao.murexide.ui.theme.buildCustomColorScheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

@Composable
internal fun AvatarBubbleTheme(
    avatarUrl: String,
    enabled: Boolean,
    isDay: Boolean,
    content: @Composable () -> Unit
) {
    if (!enabled || avatarUrl.isBlank()) {
        content()
        return
    }
    val context = LocalContext.current.applicationContext
    val base = MaterialTheme.colorScheme
    val scrim = base.scrim.toArgb()
    val scheme by key(avatarUrl, isDay, scrim) {
        val cached = remember { AvatarBubbleColors.cachedScheme(avatarUrl, isDay, scrim) }
        produceState(initialValue = cached) {
            value = AvatarBubbleColors.scheme(context, avatarUrl, base, isDay)
            if (value == null) {
                delay(30_000L)
                value = AvatarBubbleColors.scheme(context, avatarUrl, base, isDay)
            }
        }
    }
    val colors = remember(base, scheme) {
        scheme?.let {
            base.copy(
                primary = it.primary,
                primaryContainer = it.primaryContainer,
                onPrimary = it.onPrimary,
                onPrimaryContainer = it.onPrimaryContainer
            )
        } ?: base
    }
    MaterialTheme(colorScheme = colors) {
        content()
    }
}

private object AvatarBubbleColors {
    private data class SchemeKey(val seed: Int, val isDay: Boolean, val scrim: Int)
    private data class SeedResult(val color: Int?, val loadedAt: Long)
    private data class PendingSeed(val task: Deferred<Int?>, var consumers: Int = 0)

    private val lock = Any()
    private val seeds = LruCache<String, SeedResult>(128)
    private val schemes = LruCache<SchemeKey, ColorScheme>(128)
    private val pending = mutableMapOf<String, PendingSeed>()
    private val schemeMutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val permits = Semaphore(2)

    fun cachedScheme(url: String, isDay: Boolean, scrim: Int): ColorScheme? = synchronized(lock) {
        val seed = seeds.get(url)?.color ?: return@synchronized null
        schemes.get(SchemeKey(seed, isDay, scrim))
    }

    suspend fun scheme(context: Context, url: String, base: ColorScheme, isDay: Boolean): ColorScheme? {
        cachedScheme(url, isDay, base.scrim.toArgb())?.let { return it }
        val seed = seed(context, url) ?: return null
        val key = SchemeKey(seed, isDay, base.scrim.toArgb())
        return withContext(Dispatchers.Default) {
            schemes.get(key) ?: schemeMutex.withLock {
                schemes.get(key) ?: buildCustomColorScheme(base, Color(seed), isDay).also {
                    schemes.put(key, it)
                }
            }
        }
    }

    private suspend fun seed(context: Context, url: String): Int? {
        val entry = synchronized(lock) {
            val cached = seeds.get(url)
            if (cached != null && (cached.color != null || android.os.SystemClock.elapsedRealtime() - cached.loadedAt < 30_000L)) {
                return cached.color
            }
            val shared = pending[url] ?: PendingSeed(scope.async(start = CoroutineStart.LAZY) {
                val color = permits.withPermit { loadSeed(context, url) }
                synchronized(lock) {
                    seeds.put(url, SeedResult(color, android.os.SystemClock.elapsedRealtime()))
                }
                color
            }).also { pending[url] = it }
            shared.consumers++
            shared
        }
        return try {
            entry.task.await()
        } finally {
            synchronized(lock) {
                entry.consumers--
                if (entry.consumers == 0) {
                    pending.remove(url)
                    entry.task.cancel()
                }
            }
        }
    }

    private suspend fun loadSeed(context: Context, url: String): Int? = try {
        val request = ImageRequest.Builder(context)
            .data(url)
            .size(48)
            .allowHardware(false)
            .crossfade(false)
            .apply {
                if (url.contains("jwznb.com")) {
                    setHeader("Referer", "https://myapp.jwznb.com")
                }
            }
            .build()
        val drawable = context.imageLoader.execute(request).drawable
        if (drawable == null) null else {
            val bitmap = (drawable as? BitmapDrawable)?.bitmap ?: drawable.toBitmap(32, 32)
            val weights = FloatArray(512)
            val red = FloatArray(512)
            val green = FloatArray(512)
            val blue = FloatArray(512)
            for (y in 0 until 24) {
                for (x in 0 until 24) {
                    val pixel = bitmap.getPixel(
                        ((x + 0.5f) * bitmap.width / 24).toInt().coerceAtMost(bitmap.width - 1),
                        ((y + 0.5f) * bitmap.height / 24).toInt().coerceAtMost(bitmap.height - 1)
                    )
                    val alpha = (pixel ushr 24) / 255f
                    if (alpha < 0.5f) continue
                    val r = (pixel ushr 16) and 255
                    val g = (pixel ushr 8) and 255
                    val b = pixel and 255
                    val max = maxOf(r, g, b)
                    val min = minOf(r, g, b)
                    val saturation = if (max == 0) 0f else (max - min).toFloat() / max
                    val weight = alpha * (0.05f + saturation * saturation)
                    val bucket = ((r shr 5) shl 6) or ((g shr 5) shl 3) or (b shr 5)
                    weights[bucket] += weight
                    red[bucket] += r * weight
                    green[bucket] += g * weight
                    blue[bucket] += b * weight
                }
            }
            val best = weights.indices.maxByOrNull { weights[it] }
            if (best == null || weights[best] == 0f) null else {
                android.graphics.Color.rgb(
                    (red[best] / weights[best]).toInt(),
                    (green[best] / weights[best]).toInt(),
                    (blue[best] / weights[best]).toInt()
                )
            }
        }
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        null
    }
}
