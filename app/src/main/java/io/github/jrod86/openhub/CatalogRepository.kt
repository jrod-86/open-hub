package io.github.jrod86.openhub

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class HubStickerPack(
    val id: String,
    val name: String,
    val author: String,
    val credit: String,
    val count: Int,
    val featured: Boolean,
    val tier: String,
    val iconUrl: String,
    val zipUrl: String,
    val whatsappUrl: String?,
    val telegramUrl: String?,
    val sizeKb: Int,
) {
    val isPro: Boolean get() = tier.equals("pro", ignoreCase = true)
}

data class HubWallpaperItem(
    val id: String,
    val name: String,
    val tier: String,
    val previewUrl: String,
    val mediaUrl: String,
    val isLive: Boolean,
)

data class HubCatalog(
    val packs: List<HubStickerPack>,
    val wallpapers: List<HubWallpaperItem>,
)

/**
 * Shared live catalog powered by the exact same `origin/stickers/catalog.json` used by Open Keyboard.
 * Publishing a new pack once updates BOTH Open Keyboard and Open Hub automatically.
 */
object CatalogRepository {
    private const val BASE = "https://raw.githubusercontent.com/jrod-86/open-keyboard/stickers/"

    fun downloadBytes(url: String): ByteArray {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 60_000
            instanceFollowRedirects = true
        }
        try {
            val code = conn.responseCode
            require(code in 200..299) { "HTTP $code for $url" }
            return conn.inputStream.use { it.readBytes() }
        } finally {
            conn.disconnect()
        }
    }

    fun fetchCatalog(): HubCatalog {
        val root = JSONObject(String(downloadBytes(BASE + "catalog.json")))
        val packsArr = root.optJSONArray("packs")
        val packs = mutableListOf<HubStickerPack>()
        if (packsArr != null) {
            for (i in 0 until packsArr.length()) {
                val p = packsArr.getJSONObject(i)
                packs.add(
                    HubStickerPack(
                        id = p.getString("id"),
                        name = p.getString("name"),
                        author = p.optString("author", "Open Hub"),
                        credit = p.optString("credit", ""),
                        count = p.optInt("count", 0),
                        featured = p.optBoolean("featured", true),
                        tier = p.optString("tier", "free").ifBlank { "free" },
                        iconUrl = BASE + p.getString("icon"),
                        zipUrl = BASE + p.getString("zip"),
                        whatsappUrl = p.optString("whatsapp").takeIf { it.isNotBlank() }?.let { BASE + it },
                        telegramUrl = p.optString("telegram").takeIf { it.isNotBlank() },
                        sizeKb = p.optInt("size", 0) / 1024,
                    )
                )
            }
        }

        val wallArr = root.optJSONArray("wallpapers")
        val wallpapers = mutableListOf<HubWallpaperItem>()
        if (wallArr != null) {
            for (i in 0 until wallArr.length()) {
                val w = wallArr.getJSONObject(i)
                wallpapers.add(
                    HubWallpaperItem(
                        id = w.getString("id"),
                        name = w.getString("name"),
                        tier = w.optString("tier", "free").ifBlank { "free" },
                        previewUrl = BASE + w.getString("preview"),
                        mediaUrl = BASE + w.getString("media"),
                        isLive = w.optBoolean("live", true),
                    )
                )
            }
        }

        return HubCatalog(packs = packs, wallpapers = wallpapers)
    }
}
