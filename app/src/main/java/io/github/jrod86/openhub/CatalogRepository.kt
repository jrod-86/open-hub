package io.github.jrod86.openhub

import android.content.Context
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

data class HubStickerPack(
    val id: String,
    val name: String,
    val author: String,
    val credit: String,
    val count: Int,
    val featured: Boolean,
    val tier: String,
    val iconUrl: String,
    val previewUrl: String?,
    val zipUrl: String,
    val whatsappUrl: String?,
    val telegramUrl: String?,
    val sizeKb: Int,
    val extraZipUrls: List<String> = emptyList(),
    val extraWhatsappUrls: List<String> = emptyList(),
    val isMergedPro: Boolean = false,
    val freeCount: Int = count,
    val proCount: Int = 0,
    val proPreviewUrl: String? = null,
) {
    val isPro: Boolean get() = tier.equals("pro", ignoreCase = true)
    val hasProBonus: Boolean get() = proCount > 0
    val totalCount: Int get() = if (proCount > 0 && !isMergedPro) freeCount + proCount else count
}

data class PackStickerItem(
    val file: File,
    val isProOnly: Boolean,
)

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
                        previewUrl = p.optString("preview").takeIf { it.isNotBlank() }?.let { BASE + it },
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

    /**
     * Always combines any `<id>` (50 Free) + `<id>-pro` (50 Pro) pair into ONE single character card:
     * - On Free: installs the 50 Free right away, previews all 100 (tagging the 50 bonus as PRO),
     *   and shows a clean `50 Free · +50 Pro` badge.
     * - On Pro: seamlessly upgrades that same card into a unified 100-sticker pack (`50 Free + 50 Pro`).
     */
    fun displayPacks(packs: List<HubStickerPack>, isProUnlocked: Boolean): List<HubStickerPack> {
        val proByBaseId = packs
            .filter { it.isPro && it.id.endsWith("-pro") }
            .associateBy { it.id.removeSuffix("-pro") }
        val consumedProIds = mutableSetOf<String>()
        val result = mutableListOf<HubStickerPack>()
        for (p in packs) {
            if (p.id in consumedProIds) continue
            val proMate = if (!p.isPro) proByBaseId[p.id] else null
            if (proMate != null) {
                consumedProIds.add(proMate.id)
                if (isProUnlocked) {
                    result.add(
                        p.copy(
                            id = "${p.id}-full",
                            count = p.count + proMate.count,
                            tier = "pro",
                            credit = proMate.credit.ifBlank { p.credit },
                            telegramUrl = p.telegramUrl ?: proMate.telegramUrl,
                            sizeKb = p.sizeKb + proMate.sizeKb,
                            extraZipUrls = listOf(proMate.zipUrl),
                            extraWhatsappUrls = listOfNotNull(proMate.whatsappUrl),
                            isMergedPro = true,
                            freeCount = p.count,
                            proCount = proMate.count,
                            proPreviewUrl = null,
                        )
                    )
                } else {
                    result.add(
                        p.copy(
                            tier = "free",
                            credit = proMate.credit.ifBlank { p.credit },
                            telegramUrl = p.telegramUrl ?: proMate.telegramUrl,
                            freeCount = p.count,
                            proCount = proMate.count,
                            proPreviewUrl = proMate.whatsappUrl ?: proMate.zipUrl,
                        )
                    )
                }
            } else {
                result.add(p)
            }
        }
        return result
    }

    /** Downloads and caches a single remote animated preview WebP file. */
    fun cacheCoverPreview(ctx: Context, packId: String, url: String): File {
        val dir = File(ctx.cacheDir, "cover_previews").apply { mkdirs() }
        val ext = if (url.endsWith(".webp", true)) "webp" else "png"
        val file = File(dir, "${packId.replace(Regex("[^a-zA-Z0-9._-]"), "_")}.$ext")
        if (!file.exists() || file.length() < 1024) {
            file.writeBytes(downloadBytes(url))
        }
        return file
    }

    private fun extractZipWebps(url: String, dir: File): List<File> {
        val bytes = downloadBytes(url)
        val out = mutableListOf<File>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var e = zis.nextEntry
            while (e != null) {
                if (!e.isDirectory && e.name.endsWith(".webp", true)) {
                    val name = e.name.substringAfterLast('/')
                    val f = File(dir, name)
                    f.writeBytes(zis.readBytes())
                    out.add(f)
                }
                e = zis.nextEntry
            }
        }
        return out
    }

    /**
     * Loads all animated preview stickers for a pack, tagging locked bonus Pro stickers
     * with `isProOnly = true` when the user is on the Free tier so they can browse all 100.
     */
    fun loadPackStickerItems(ctx: Context, pack: HubStickerPack): List<PackStickerItem> {
        val safeId = pack.id.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val baseDir = File(File(ctx.cacheDir, "pack_previews"), safeId)
        val freeDir = File(baseDir, "free")
        val proDir = File(baseDir, "pro")
        val readyFlag = File(baseDir, ".ready_v2")
        val expectedTotal = pack.totalCount

        if (readyFlag.exists()) {
            val freeFiles = freeDir.listFiles { f -> f.isFile && f.name.endsWith(".webp", true) }.orEmpty()
            val proFiles = proDir.listFiles { f -> f.isFile && f.name.endsWith(".webp", true) }.orEmpty()
            if (freeFiles.size + proFiles.size >= expectedTotal && expectedTotal > 0) {
                return (freeFiles.map { PackStickerItem(it, false) } + proFiles.map { PackStickerItem(it, true) })
                    .distinctBy { it.file.name }
                    .sortedBy { it.file.name }
            }
        }

        if (baseDir.exists()) baseDir.deleteRecursively()
        freeDir.mkdirs()

        val unlockedUrls = if (pack.whatsappUrl != null) {
            listOf(pack.whatsappUrl) + pack.extraWhatsappUrls
        } else {
            listOf(pack.zipUrl) + pack.extraZipUrls
        }
        val items = mutableListOf<PackStickerItem>()
        for (url in unlockedUrls) {
            extractZipWebps(url, freeDir).forEach { items.add(PackStickerItem(it, false)) }
        }
        pack.proPreviewUrl?.let { proUrl ->
            proDir.mkdirs()
            extractZipWebps(proUrl, proDir).forEach { items.add(PackStickerItem(it, true)) }
        }
        readyFlag.writeText("ok")
        return items.distinctBy { it.file.name }.sortedBy { it.file.name }
    }
}
