package kz.siva.app.feature.social

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.readRawBytes
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kz.siva.app.net.Api
import kz.siva.app.net.ApiEnv
import kz.siva.app.net.TokenStore
import kz.siva.app.ui.web.WebLinks
import kz.siva.app.ui.theme.Siva
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.koin.compose.koinInject

/** Post images and channel avatars. The project has no image loader, and the feed only ever shows our own
    `/api/social/images/<name>.jpg` (≤ 1280 px JPEG, `ownMedia`), so a tiny loader does: bytes over the platform's Ktor
    engine with the same Cookie / Accept-Language the shared Api sends (an author sees their own pending post's
    images), decoded by Compose (`decodeToImageBitmap`), kept in a small in-memory LRU. No new dependency. */
class SocialImageLoader(private val env: ApiEnv, private val tokens: TokenStore, engine: HttpClientEngine) {
    private val http = HttpClient(engine) {
        expectSuccess = false
        // the request carries the session cookie and Ktor keeps a Cookie header across a redirect to another host:
        // the images are served directly (GET /api/social/images/{name}), so a redirect is never followed
        followRedirects = false
        install(HttpTimeout) { connectTimeoutMillis = 10_000; requestTimeoutMillis = 30_000; socketTimeoutMillis = 20_000 }
    }
    private val cache = LinkedHashMap<String, ImageBitmap>()
    private val lock = Mutex()

    fun cached(url: String): ImageBitmap? = cache[url]

    @OptIn(ExperimentalResourceApi::class)
    suspend fun load(path: String): ImageBitmap? {
        cache[path]?.let { return it }
        // only our own image files ([IMAGE_PREFIX] on the API origin); anything else is not fetched (it would get the cookie)
        val url = WebLinks.ownMediaUrl(path, env.baseUrl, IMAGE_PREFIX) ?: return null
        return try {
            val res = http.get(url) {
                header("User-Agent", "SIVA-App")
                header("Accept-Language", env.serverLang)
                tokens.get()?.let { header("Cookie", "${Api.COOKIE}=$it") }
            }
            if (res.status.value !in 200..299) return null
            val bmp = res.readRawBytes().decodeToImageBitmap()
            lock.withLock {
                cache[path] = bmp
                while (cache.size > MAX) cache.remove(cache.keys.first())
            }
            bmp
        } catch (e: CancellationException) { throw e } catch (_: Throwable) { null }
    }

    companion object {
        const val MAX = 48
        /** the only images the feed shows (backend internal/social: GET /api/social/images/{name}) */
        const val IMAGE_PREFIX = "/api/social/images/"
    }
}

/** an image of ours by its path; a flat placeholder while it loads or when it cannot be shown */
@Composable
fun RemoteImage(path: String, contentDescription: String?, modifier: Modifier = Modifier, scale: ContentScale = ContentScale.Crop) {
    val loader: SocialImageLoader = koinInject()
    var bmp by remember(path) { mutableStateOf(loader.cached(path)) }
    LaunchedEffect(path) { if (bmp == null) bmp = loader.load(path) }
    val b = bmp
    if (b != null) Image(b, contentDescription, modifier, contentScale = scale)
    else Box(modifier.background(Siva.c.surface2))
}

/** a picked file's preview (the composer's thumbnails) */
@OptIn(ExperimentalResourceApi::class)
@Composable
fun BytesImage(bytes: ByteArray, contentDescription: String?, modifier: Modifier = Modifier) {
    val bmp = remember(bytes) { runCatching { bytes.decodeToImageBitmap() }.getOrNull() }
    if (bmp != null) Image(bmp, contentDescription, modifier, contentScale = ContentScale.Crop)
    else Box(modifier.background(Siva.c.surface2))
}
