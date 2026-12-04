package dev.ysd.genshinplan.ui

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 头像按需从 assets 解码并常驻内存。
 * 缓存按实际像素字节数限制，避免图鉴扩充后按“张数”估算导致内存失控。
 */
object AvatarLoader {

    private const val MAX_CACHE_BYTES = 48 * 1024 * 1024

    private val cache = object : LruCache<String, Bitmap>(MAX_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    /** 同步取已解码的头像，命中时不产生一帧空白。 */
    fun peek(id: String): ImageBitmap? = cache.get(id)?.asImageBitmap()

    suspend fun load(assets: AssetManager, id: String): ImageBitmap? {
        cache.get(id)?.let { return it.asImageBitmap() }
        // 缓存未命中时才读 assets，解码放到 IO 线程，避免阻塞首帧。
        return withContext(Dispatchers.IO) { decode(assets, id)?.asImageBitmap() }
    }

    /** 后台预解码整份图鉴，筛选切换时所有头像都能直接命中缓存。 */
    suspend fun preload(assets: AssetManager, ids: List<String>) {
        withContext(Dispatchers.IO) {
            for (id in ids) {
                if (cache.get(id) == null) decode(assets, id)
            }
        }
    }

    private fun decode(assets: AssetManager, id: String): Bitmap? = try {
        assets.open("avatars/$id.png").use { stream ->
            BitmapFactory.decodeStream(stream)?.also { cache.put(id, it) }
        }
    } catch (error: Exception) {
        null
    }
}

@Composable
fun rememberAvatar(assets: AssetManager, id: String): ImageBitmap? {
    // 先用同步缓存占位，未命中再异步加载，减少滚动时头像闪白。
    var image by remember(id) { mutableStateOf(AvatarLoader.peek(id)) }
    LaunchedEffect(id) {
        if (image == null) image = AvatarLoader.load(assets, id)
    }
    return image
}
