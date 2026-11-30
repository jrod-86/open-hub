package io.github.jrod86.openhub

import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.widget.ImageView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Hardware-accelerated animated WebP / PNG sticker renderer using Android's native
 * ImageDecoder + AnimatedImageDrawable (API 28+, zero external dependencies).
 */
@Composable
fun AnimatedStickerFile(
    file: File,
    modifier: Modifier = Modifier,
    targetPx: Int = 256,
) {
    val drawable by produceState<Drawable?>(null, file.absolutePath, targetPx) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val src = ImageDecoder.createSource(file)
                ImageDecoder.decodeDrawable(src) { decoder, info, _ ->
                    val maxDim = maxOf(info.size.width, info.size.height)
                    if (maxDim > targetPx) {
                        val scale = targetPx.toFloat() / maxDim
                        decoder.setTargetSize(
                            (info.size.width * scale).toInt().coerceAtLeast(1),
                            (info.size.height * scale).toInt().coerceAtLeast(1),
                        )
                    }
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            }.getOrNull()
        }
    }

    DisposableEffect(drawable) {
        val anim = drawable as? AnimatedImageDrawable
        anim?.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
        anim?.start()
        onDispose { anim?.stop() }
    }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        val d = drawable
        if (d != null) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    ImageView(ctx).apply {
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        setImageDrawable(d)
                    }
                },
                update = { iv ->
                    if (iv.drawable !== d) {
                        iv.setImageDrawable(d)
                        (d as? AnimatedImageDrawable)?.start()
                    }
                },
            )
        } else {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        }
    }
}

/** Downloads (and caches) a pack's animated WebP cover preview and loops it live on the Home grid. */
@Composable
fun AnimatedPackCover(
    pack: HubStickerPack,
    sizeDp: Int,
) {
    val ctx = LocalContext.current
    val mediaUrl = pack.previewUrl ?: pack.iconUrl
    val cachedFile by produceState<File?>(null, pack.id, mediaUrl) {
        value = withContext(Dispatchers.IO) {
            runCatching { CatalogRepository.cacheCoverPreview(ctx, pack.id, mediaUrl) }.getOrNull()
        }
    }

    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF1E2330)),
        contentAlignment = Alignment.Center,
    ) {
        val f = cachedFile
        if (f != null) {
            AnimatedStickerFile(
                file = f,
                modifier = Modifier.fillMaxSize().padding(6.dp),
                targetPx = 280,
            )
        } else {
            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
        }
    }
}
