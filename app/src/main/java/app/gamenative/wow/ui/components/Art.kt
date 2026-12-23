package app.gamenative.wow.ui.components

import app.gamenative.wow.product.GameVersion
import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import app.gamenative.utils.Net
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import app.gamenative.wow.ui.theme.Fw
import kotlin.math.roundToInt
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Request
import timber.log.Timber

/**
 * WoW Forever promo art from Blizzard's official page, loaded at runtime from Blizzard's image CDN and
 * cached on the device, so Blizzard's art isn't redistributed inside the APK or the repo.
 * [zoom] crops the decorative frame some screenshots have baked into their edges.
 */
enum class ForeverArt(val path: String, val zoom: Float = 1f) {
    KEY_ART("blt4d412035d16da095/6aa204fb2c0580bfcf273e54/masthead-art.jpg"),
    INTERFACE("blt848d2f0dbc2d2d1e/6aa09dd67ec8fedf4f00059c/Every_Journey_Matters.jpg", 1.1f),
    ASHENVALE("blt58abba267979c75c/6a985e232437ed4648d48726/Updates_Ashenvale_01.jpg"),
    SKYBORNE("blt86ec9f1909d2e4f3/6a99ff068102310aeb81e0de/Skyborne-BG.jpg"),
    CAMP("blt50839e89a98e4d22/6aa09f512437ed84d9d48846/System_Revamps.jpg", 1.1f),
    ;

    val url get() = "https://blz-contentstack-images.akamaized.net/v3/assets/blt9c12f249ac15c7ec/$path?format=jpg&width=1280"
}

/**
 * Blizzard's own round game icons (the ones its site navigation uses), loaded at runtime like the art.
 * [viewBox] crops the icon to just its round crest (Classic's icon has a wordmark underneath).
 */
enum class GameIcon(val url: String, val viewBox: String? = null) {
    FOREVER("https://forge.akamaized.net/icons/world-of-warcraft-forever.svg"),
    CLASSIC("https://forge.akamaized.net/icons/world-of-warcraft-classic.svg", viewBox = "6 2 36 36"),
    RETAIL("https://forge.akamaized.net/icons/world-of-warcraft.svg"),
}

/** The round icon for a game version: Retail's own, the Classic one for every Classic version. */
val GameVersion.icon: GameIcon
    get() = when (this) {
        GameVersion.FOREVER -> GameIcon.FOREVER
        GameVersion.RETAIL -> GameIcon.RETAIL
        GameVersion.CLASSIC_ERA, GameVersion.ANNIVERSARY, GameVersion.MISTS -> GameIcon.CLASSIC
    }

/**
 * Returns [file], filling it first through [write] when it's missing. Each caller writes its own temp
 * file, so several screens loading one image at once can't trip over each other's half-written copy.
 */
internal fun cacheOnce(file: File, write: (File) -> Boolean): File? {
    if (file.isFile && file.length() > 0L) return file
    val temp = File.createTempFile(file.name, ".part", file.parentFile)
    try {
        if (!write(temp)) return null
        return file.takeIf { temp.renameTo(it) || (it.isFile && it.length() > 0L) }
    } finally {
        temp.delete()
    }
}

object ArtCache {
    /** Decoded images, capped at about 48 MB; anything evicted is re-read from the disk cache. */
    private val memory = object : android.util.LruCache<String, ImageBitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    /** Deduplicates concurrent loads for the same cache key so scrolling or dual panes never fetch twice. */
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<ImageBitmap?>>()

    internal fun cacheKey(url: String, maxWidthPx: Int): String =
        if (maxWidthPx >= MAX_WIDTH) url else "$url@w$maxWidthPx"

    /** Synchronous RAM-only lookup for zero-flicker initial Compose state. */
    fun peek(url: String?, maxWidthPx: Int = MAX_WIDTH): ImageBitmap? {
        if (url == null) return null
        return memory.get(cacheKey(url, maxWidthPx)) ?: memory.get(url)
    }

    fun peekSvg(icon: GameIcon, sizePx: Int): ImageBitmap? = memory.get("${icon.url}@$sizePx")

    internal suspend fun deduplicate(key: String, loader: suspend () -> ImageBitmap?): ImageBitmap? {
        while (true) {
            val created = CompletableDeferred<ImageBitmap?>()
            val existing = inFlight.putIfAbsent(key, created)
            if (existing == null) {
                return try {
                    loader().also { created.complete(it) }
                } finally {
                    inFlight.remove(key, created)
                    created.cancel()
                }
            }
            try {
                return existing.await()
            } catch (_: CancellationException) {
                // The row that was loading it scrolled away, or this one did. Only the first case loads it again.
                currentCoroutineContext().ensureActive()
            }
        }
    }

    /** Renders an SVG icon to a square bitmap of [sizePx], cached like other art. */
    suspend fun loadSvg(context: Context, icon: GameIcon, sizePx: Int): ImageBitmap? {
        val key = "${icon.url}@$sizePx"
        memory.get(key)?.let { return it }
        return deduplicate(key) {
            memory.get(key)?.let { return@deduplicate it }
            withContext(Dispatchers.IO) {
                runCatching {
                    val file = fetch(context, icon.url) ?: return@runCatching null
                    val svg = com.caverock.androidsvg.SVG.getFromString(file.readText())
                    icon.viewBox?.split(" ")?.map { it.toFloat() }?.let { (x, y, w, h) -> svg.setDocumentViewBox(x, y, w, h) }
                    svg.documentWidth = sizePx.toFloat()
                    svg.documentHeight = sizePx.toFloat()
                    val bitmap = android.graphics.Bitmap.createBitmap(sizePx, sizePx, android.graphics.Bitmap.Config.ARGB_8888)
                    svg.renderToCanvas(android.graphics.Canvas(bitmap))
                    bitmap.asImageBitmap().also { memory.put(key, it) }
                }.onFailure { Timber.w(it, "Icon load failed: ${icon.url}") }.getOrNull()
            }
        }
    }

    /** Downloads [url] into the disk cache once and returns the cached file. */
    private fun fetch(context: Context, url: String): File? {
        val dir = File(context.cacheDir, "art").apply { mkdirs() }
        return cacheOnce(File(dir, sha1(url) + ".img")) { temp -> download(url, temp) }
    }

    private fun download(url: String, to: File): Boolean =
        Net.http.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) return false
            to.outputStream().use { response.body!!.byteStream().copyTo(it) }
            true
        }

    /**
     * Loads [url], from memory, then the disk cache, then the network. Addon icons and screenshots
     * pass [keepOnDisk] false: CurseForge's API terms don't allow storing its data, so those stay in
     * memory only and are downloaded again in a later session.
     */
    suspend fun load(context: Context, url: String, keepOnDisk: Boolean = true, maxWidthPx: Int = MAX_WIDTH): ImageBitmap? {
        peek(url, maxWidthPx)?.let { return it }
        val key = cacheKey(url, maxWidthPx)
        return deduplicate(key) {
            peek(url, maxWidthPx)?.let { return@deduplicate it }
            withContext(Dispatchers.IO) {
                runCatching {
                    if (!keepOnDisk) {
                        val bytes = Net.http.newCall(Request.Builder().url(url).build()).execute().use { response ->
                            if (!response.isSuccessful) return@runCatching null
                            response.body!!.bytes()
                        }
                        return@runCatching decode(bytes, maxWidthPx)?.asImageBitmap()?.also { memory.put(key, it) }
                    }
                    val file = fetch(context, url) ?: return@runCatching null
                    decode(file.readBytes(), maxWidthPx)?.asImageBitmap()?.also { memory.put(key, it) }
                }.onFailure { Timber.w(it, "Art load failed: $url") }.getOrNull()
            }
        }
    }

    /** Decodes downsampled to at most [maxWidthPx] wide so small icons never allocate multi-MB bitmaps. */
    private fun decode(bytes: ByteArray, maxWidthPx: Int = MAX_WIDTH): android.graphics.Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val sample = computeSampleSize(bounds.outWidth, bounds.outHeight, maxWidthPx)
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    /** Pure power-of-two downsample factor so decoded width stays near [maxWidthPx]. */
    internal fun computeSampleSize(width: Int, height: Int, maxWidthPx: Int): Int {
        if (width <= 0 || height <= 0 || maxWidthPx <= 0) return 1
        val target = maxWidthPx.coerceAtMost(MAX_WIDTH)
        var sample = 1
        while (width / (sample * 2) >= target) sample *= 2
        return sample
    }

    internal const val MAX_WIDTH = 1600

    private fun sha1(s: String) = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}

/** Full-bleed art that fills its parent; shows nothing (the parent's surface) until loaded or when offline. */
@Composable
fun ArtImage(
    url: String?,
    modifier: Modifier = Modifier,
    zoom: Float = 1f,
    fitIfNarrowerThan: Int = 0,
    keepOnDisk: Boolean = true,
    maxWidthPx: Int = ArtCache.MAX_WIDTH,
    colorFilter: ColorFilter? = null,
) {
    val context = LocalContext.current
    val cached = remember(url, maxWidthPx) { ArtCache.peek(url, maxWidthPx) }
    val image = cached ?: produceState<ImageBitmap?>(null, url, maxWidthPx) {
        value = url?.let { ArtCache.load(context, it, keepOnDisk, maxWidthPx) }
    }.value
    image?.let {
        Image(
            bitmap = it,
            contentDescription = null,
            colorFilter = colorFilter,
            // Small previews stay sharp at their own size instead of being blown up to fill the box.
            contentScale = if (it.width < fitIfNarrowerThan) ContentScale.Fit else ContentScale.Crop,
            modifier = modifier.graphicsLayer {
                scaleX = zoom
                scaleY = zoom
            },
        )
    }
}

@Composable
fun ArtImage(art: ForeverArt, modifier: Modifier = Modifier) = ArtImage(art.url, modifier, art.zoom)

/**
 * The page background of every screen but Home and the Quick Menu: a faint crop of Home's key art that fades into [Fw.Ground] by
 * 44 % of the height. The shell draws it once behind the pages, so a page must not paint a ground of its own.
 */
@Composable
fun FwArtBackground(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val url = ForeverArt.KEY_ART.url
    val art by produceState(ArtCache.peek(url, BACKGROUND_WIDTH)) { value = value ?: ArtCache.load(context, url, maxWidthPx = BACKGROUND_WIDTH) }
    // Its own layer, so what scrolls over it doesn't draw it again.
    Spacer(
        modifier.fillMaxSize().graphicsLayer {}.drawWithCache {
            val fade = size.height * 0.44f
            val shade = Brush.verticalGradient(listOf(Color(0x9E0D1B29), Fw.Ground), endY = fade)
            val placed = art?.let { image ->
                val scale = maxOf(size.width / image.width, size.height / image.height)
                val shown = IntSize((image.width * scale).roundToInt(), (image.height * scale).roundToInt())
                image to shown
            }
            onDrawBehind {
                drawRect(Fw.Ground)
                if (placed == null) return@onDrawBehind
                val (image, shown) = placed
                clipRect(bottom = fade) {
                    drawImage(image, dstOffset = IntOffset(((size.width - shown.width) / 2).roundToInt(), ((size.height - shown.height) * 0.26f).roundToInt()), dstSize = shown, alpha = 0.55f)
                    drawRect(shade, alpha = 0.55f)
                }
                // The art is see-through itself, so its last lines still have to go.
                drawRect(Brush.verticalGradient(0.6f to Color.Transparent, 1f to Fw.Ground, startY = 0f, endY = fade), size = size.copy(height = fade))
            }
        },
    )
}

/** Faint and shaded, it needs no more. */
private const val BACKGROUND_WIDTH = 640

/** A Blizzard game icon at [size]; shows [placeholder] until it loads (or when offline). */
@Composable
fun GameIconImage(icon: GameIcon, size: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier, placeholder: @Composable () -> Unit = {}) {
    val context = LocalContext.current
    val px = with(androidx.compose.ui.platform.LocalDensity.current) { size.roundToPx() }
    val cached = remember(icon, px) { ArtCache.peekSvg(icon, px) }
    val loaded = cached ?: produceState<ImageBitmap?>(null, icon, px) {
        value = ArtCache.loadSvg(context, icon, px)
    }.value
    if (loaded != null) {
        Image(loaded, contentDescription = null, modifier = modifier.then(Modifier.size(size)))
    } else {
        placeholder()
    }
}
