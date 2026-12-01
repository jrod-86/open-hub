package io.github.jrod86.openhub

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val OpenHubColors = darkColorScheme(
    primary = Color(0xFFFF7A45),
    onPrimary = Color(0xFF1A0B05),
    primaryContainer = Color(0xFF3A1E12),
    onPrimaryContainer = Color(0xFFFFB596),
    secondary = Color(0xFF38BDF8),
    onSecondary = Color(0xFF06202C),
    secondaryContainer = Color(0xFF132A38),
    onSecondaryContainer = Color(0xFFBAE6FD),
    background = Color(0xFF0F1117),
    onBackground = Color(0xFFF3F4F6),
    surface = Color(0xFF161A23),
    onSurface = Color(0xFFF3F4F6),
    surfaceVariant = Color(0xFF202634),
    onSurfaceVariant = Color(0xFF9CA3AF),
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = OpenHubColors) {
                OpenHubApp()
            }
        }
    }
}

private fun prettyStickerLabel(file: File): String =
    file.nameWithoutExtension
        .removePrefix("upg_")
        .replace(Regex("^\\d+[_-]"), "")
        .replace(Regex("^(mood|life|meme|cheeky|holiday|joy)[_-]"), "")
        .replace('_', ' ')
        .replace('-', ' ')
        .replaceFirstChar { it.uppercase() }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OpenHubApp() {
    val ctx = LocalContext.current
    val activity = ctx as? Activity
    val scope = rememberCoroutineScope()

    var navTab by remember { mutableIntStateOf(0) } // 0=Stickers, 1=Wallpapers, 2=Pro
    var tierFilter by remember { mutableIntStateOf(0) } // 0=All, 1=Free, 2=Pro
    var catalog by remember { mutableStateOf<HubCatalog?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var viewingPack by remember { mutableStateOf<HubStickerPack?>(null) }
    var waDialogPack by remember { mutableStateOf<HubStickerPack?>(null) }
    var waBusy by remember { mutableStateOf(false) }

    val billing = remember { OpenHubProBilling(ctx) { msg -> statusMsg = msg } }
    DisposableEffect(billing) {
        billing.start()
        onDispose { billing.end() }
    }
    val isProUnlocked by billing.isProUnlocked.collectAsState()
    val yearlyPrice by billing.yearlyPrice.collectAsState()
    val monthlyPrice by billing.monthlyPrice.collectAsState()
    val hasWhatsApp = remember { WhatsAppStickerBridge.isWhatsAppInstalled(ctx) }
    val openKeyboardPkg = remember {
        listOf("io.github.jrod86.openkeyboard", "io.github.jrod86.openkeyboard.debug").firstOrNull { pkg ->
            runCatching { ctx.packageManager.getPackageInfo(pkg, 0) }.isSuccess
        }
    }

    val waLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val err = result.data?.getStringExtra("validation_error")
        statusMsg = when {
            !err.isNullOrBlank() -> "WhatsApp rejected pack: $err"
            result.resultCode == Activity.RESULT_OK -> "Added animated sticker pack to WhatsApp!"
            else -> statusMsg
        }
    }

    LaunchedEffect(Unit) {
        val res = withContext(Dispatchers.IO) { runCatching { CatalogRepository.fetchCatalog() } }
        res.onSuccess { catalog = it }
            .onFailure { error = "Couldn't load the Open Hub store. Check your internet connection." }
    }

    // Hardware back returns from pack browser to home grid
    BackHandler(enabled = viewingPack != null) {
        viewingPack = null
    }

    // WhatsApp 25-sticker part picker dialog
    waDialogPack?.let { pack ->
        val chunks = WhatsAppStickerBridge.chunkCount(pack.count)
        AlertDialog(
            onDismissRequest = { if (!waBusy) waDialogPack = null },
            title = { Text("Add ${pack.name} to WhatsApp") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        if (chunks > 1)
                            "Split evenly into $chunks parts of ${WhatsAppStickerProvider.MAX_PER_PACK} stickers for WhatsApp:"
                        else
                            "Tap below to add ${pack.name} directly into WhatsApp.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (waBusy) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text("Preparing WhatsApp pack…", style = MaterialTheme.typography.bodySmall)
                        }
                    } else if (!hasWhatsApp) {
                        Text(
                            "Install WhatsApp on this device to export native WhatsApp packs.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        for (idx in 0 until chunks) {
                            val start = idx * WhatsAppStickerProvider.MAX_PER_PACK + 1
                            val end = minOf((idx + 1) * WhatsAppStickerProvider.MAX_PER_PACK, pack.count)
                            FilledTonalButton(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    waBusy = true
                                    scope.launch {
                                        val staged = withContext(Dispatchers.IO) {
                                            runCatching { WhatsAppStickerBridge.stageChunk(ctx, pack, idx) }
                                        }
                                        waBusy = false
                                        staged.onSuccess { (waId, waName) ->
                                            runCatching {
                                                waLauncher.launch(WhatsAppStickerBridge.buildEnablePackIntent(waId, waName))
                                            }.onFailure {
                                                statusMsg = "Couldn't open WhatsApp."
                                            }
                                        }.onFailure {
                                            statusMsg = "Couldn't prepare WhatsApp pack: ${it.message}"
                                        }
                                    }
                                },
                            ) {
                                Text(if (chunks > 1) "Add Part ${idx + 1} (stickers $start–$end)" else "Add to WhatsApp")
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = !waBusy, onClick = { waDialogPack = null }) { Text("Done") }
            },
        )
    }

    val openPack = viewingPack
    if (openPack != null) {
        PackDetailScreen(
            pack = openPack,
            isProUnlocked = isProUnlocked,
            openKeyboardPkg = openKeyboardPkg,
            statusMsg = statusMsg,
            onDismissStatus = { statusMsg = null },
            onBack = { viewingPack = null },
            onAddWhatsApp = { waDialogPack = openPack },
            onAddTelegram = {
                openPack.telegramUrl?.let { url ->
                    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                        .onFailure { statusMsg = "Couldn't open Telegram link." }
                }
            },
            onOpenKeyboard = {
                if (openKeyboardPkg != null) {
                    val launch = ctx.packageManager.getLaunchIntentForPackage(openKeyboardPkg)
                    if (launch != null) ctx.startActivity(launch)
                } else {
                    runCatching {
                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/jrod-86/open-keyboard")))
                    }
                }
            },
            onOpenProTab = {
                viewingPack = null
                navTab = 2
            },
        )
        return
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Open Hub", fontWeight = FontWeight.ExtraBold)
                        val freeCount = catalog?.packs?.filter { !it.isPro }?.sumOf { it.count } ?: 0
                        if (freeCount > 0) {
                            Text(
                                "$freeCount FREE",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.secondaryContainer)
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                },
                actions = {
                    if (isProUnlocked) {
                        Text(
                            "PRO ✓",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(end = 16.dp),
                        )
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = navTab == 0,
                    onClick = { navTab = 0 },
                    icon = { Icon(Icons.Rounded.EmojiEmotions, contentDescription = "Stickers") },
                    label = { Text("Stickers") },
                )
                NavigationBarItem(
                    selected = navTab == 1,
                    onClick = { navTab = 1 },
                    icon = { Icon(Icons.Rounded.Wallpaper, contentDescription = "Wallpapers") },
                    label = { Text("Wallpapers") },
                )
                NavigationBarItem(
                    selected = navTab == 2,
                    onClick = { navTab = 2 },
                    icon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = "Pro") },
                    label = { Text("Pro") },
                )
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            statusMsg?.let { msg ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.secondaryContainer)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(msg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    TextButton(onClick = { statusMsg = null }) { Text("OK") }
                }
            }

            when (navTab) {
                0 -> StickersTab(
                    catalog = catalog,
                    error = error,
                    tierFilter = tierFilter,
                    isProUnlocked = isProUnlocked,
                    onFilterChange = { tierFilter = it },
                    onPackClick = { viewingPack = it },
                    onOpenKeyboardClick = {
                        if (openKeyboardPkg != null) {
                            ctx.packageManager.getLaunchIntentForPackage(openKeyboardPkg)?.let { ctx.startActivity(it) }
                        } else {
                            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/jrod-86/open-keyboard"))) }
                        }
                    },
                )
                1 -> WallpapersTab(catalog?.wallpapers.orEmpty())
                2 -> ProTab(
                    isProUnlocked = isProUnlocked,
                    yearlyPrice = yearlyPrice ?: "$14.99",
                    monthlyPrice = monthlyPrice ?: "$2.99",
                    onStartYearly = { if (activity != null) billing.launchSubscription(activity, yearly = true) },
                    onStartMonthly = { if (activity != null) billing.launchSubscription(activity, yearly = false) },
                    onRestore = { billing.restorePurchases() },
                    onDebugToggle = { billing.setDebugProUnlocked(!isProUnlocked) },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PackDetailScreen(
    pack: HubStickerPack,
    isProUnlocked: Boolean,
    openKeyboardPkg: String?,
    statusMsg: String?,
    onDismissStatus: () -> Unit,
    onBack: () -> Unit,
    onAddWhatsApp: () -> Unit,
    onAddTelegram: () -> Unit,
    onOpenKeyboard: () -> Unit,
    onOpenProTab: () -> Unit,
) {
    val ctx = LocalContext.current
    val locked = pack.isPro && !isProUnlocked
    var stickers by remember(pack.id) { mutableStateOf<List<PackStickerItem>?>(null) }
    var loadError by remember(pack.id) { mutableStateOf<String?>(null) }
    var zoomedItem by remember { mutableStateOf<PackStickerItem?>(null) }

    LaunchedEffect(pack.id) {
        val res = withContext(Dispatchers.IO) { runCatching { CatalogRepository.loadPackStickerItems(ctx, pack) } }
        res.onSuccess { stickers = it }
            .onFailure { loadError = "Couldn't load sticker previews. Check your connection." }
    }

    zoomedItem?.let { item ->
        AlertDialog(
            onDismissRequest = { zoomedItem = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        prettyStickerLabel(item.file),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (item.isProOnly) {
                        Text(
                            "PRO",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFF1E2330)),
                    contentAlignment = Alignment.Center,
                ) {
                    AnimatedStickerFile(
                        file = item.file,
                        modifier = Modifier.fillMaxSize().padding(12.dp),
                        targetPx = 512,
                    )
                }
            },
            confirmButton = {
                if (item.isProOnly) {
                    TextButton(onClick = { zoomedItem = null; onOpenProTab() }) { Text("Unlock Pro") }
                } else {
                    TextButton(onClick = { zoomedItem = null }) { Text("Close") }
                }
            },
            dismissButton = if (item.isProOnly) {
                { TextButton(onClick = { zoomedItem = null }) { Text("Close") } }
            } else null,
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                pack.name,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            val detailBadge = when {
                                pack.isMergedPro -> "PRO ✓"
                                pack.hasProBonus -> "50 FREE + PRO"
                                pack.isPro -> "PRO"
                                else -> "FREE"
                            }
                            val isProPill = pack.isPro || pack.isMergedPro
                            Text(
                                detailBadge,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                                color = if (isProPill) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (isProPill) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer)
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                        val detailSub = when {
                            pack.isMergedPro -> "${pack.count} stickers (${pack.freeCount} Free + ${pack.proCount} Pro)"
                            pack.hasProBonus -> "${pack.freeCount} Free · +${pack.proCount} with Pro"
                            else -> "${pack.count} animated stickers · Tap any to zoom"
                        }
                        Text(
                            detailSub,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            statusMsg?.let { msg ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.secondaryContainer)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(msg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    TextButton(onClick = onDismissStatus) { Text("OK") }
                }
            }

            // Action strip at top so user can install on WhatsApp, Telegram, or Open Keyboard in 1 tap
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (locked) {
                        Text(
                            "Preview all ${pack.count} Pro stickers below! Unlock with Open Hub Pro (28-day free trial).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(modifier = Modifier.fillMaxWidth(), onClick = onOpenProTab) {
                            Text("Unlock with Open Hub Pro")
                        }
                    } else {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (pack.whatsappUrl != null) {
                                Button(modifier = Modifier.weight(1f), onClick = onAddWhatsApp) {
                                    Text("WhatsApp", maxLines = 1)
                                }
                            }
                            if (pack.telegramUrl != null) {
                                FilledTonalButton(modifier = Modifier.weight(1f), onClick = onAddTelegram) {
                                    Text("Telegram", maxLines = 1)
                                }
                            }
                        }
                        OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = onOpenKeyboard) {
                            Text(
                                if (openKeyboardPkg != null)
                                    "Open in Open Keyboard (Messenger / SMS)"
                                else
                                    "Get Open Keyboard (Messenger / SMS)"
                            )
                        }
                        if (pack.hasProBonus && !isProUnlocked) {
                            FilledTonalButton(modifier = Modifier.fillMaxWidth(), onClick = onOpenProTab) {
                                Text("Unlock +${pack.proCount} Pro Stickers (${pack.totalCount} total)")
                            }
                        }
                    }
                }
            }

            // Full 3-column animated sticker grid
            when {
                loadError != null -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(loadError!!, color = MaterialTheme.colorScheme.error)
                }
                stickers == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator()
                        Text("Loading all ${pack.totalCount} animated stickers…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        contentPadding = PaddingValues(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(stickers!!, key = { it.file.name }) { item ->
                            Box(
                                modifier = Modifier
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0xFF181C26))
                                    .clickable { zoomedItem = item }
                                    .padding(6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                AnimatedStickerFile(
                                    file = item.file,
                                    modifier = Modifier.fillMaxSize(),
                                    targetPx = 220,
                                )
                                if (item.isProOnly) {
                                    Text(
                                        "PRO",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(MaterialTheme.colorScheme.primaryContainer)
                                            .padding(horizontal = 5.dp, vertical = 1.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StickersTab(
    catalog: HubCatalog?,
    error: String?,
    tierFilter: Int,
    isProUnlocked: Boolean,
    onFilterChange: (Int) -> Unit,
    onPackClick: (HubStickerPack) -> Unit,
    onOpenKeyboardClick: () -> Unit,
) {
    when {
        error != null -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(error, color = MaterialTheme.colorScheme.error)
        }
        catalog == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        else -> {
            val displayPacks = remember(catalog.packs, isProUnlocked) {
                CatalogRepository.displayPacks(catalog.packs, isProUnlocked)
            }
            val filtered = when (tierFilter) {
                1 -> displayPacks.filter { !it.isPro || it.isMergedPro }
                2 -> displayPacks.filter { it.isPro || it.hasProBonus }
                else -> displayPacks
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(span = { GridItemSpan(2) }) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("All Packs", "Free", "Pro").forEachIndexed { idx, label ->
                            FilterChip(
                                selected = tierFilter == idx,
                                onClick = { onFilterChange(idx) },
                                label = { Text(label) },
                            )
                        }
                    }
                }
                items(filtered, key = { it.id }) { pack ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPackClick(pack) },
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(Modifier.fillMaxWidth()) {
                                Box(Modifier.align(Alignment.Center)) {
                                    AnimatedPackCover(pack, 118)
                                }
                                val badgeText = when {
                                    pack.isMergedPro -> "PRO ✓"
                                    pack.hasProBonus -> "50 FREE + PRO"
                                    !pack.isPro -> "FREE"
                                    isProUnlocked -> "PRO ✓"
                                    else -> "PRO"
                                }
                                val isProPill = pack.isPro || pack.isMergedPro
                                val badgeBg = if (isProPill) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer
                                val badgeFg = if (isProPill) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer
                                Text(
                                    badgeText,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                    color = badgeFg,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(badgeBg)
                                        .padding(horizontal = 7.dp, vertical = 2.dp),
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(
                                pack.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val cardSub = when {
                                pack.isMergedPro -> "${pack.count} (${pack.freeCount} Free + ${pack.proCount} Pro)"
                                pack.hasProBonus -> "${pack.freeCount} Free · +${pack.proCount} Pro"
                                else -> "${pack.count} animated · Free"
                            }
                            Text(
                                cardSub,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                item(span = { GridItemSpan(2) }) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    ) {
                        Row(
                            Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Want these in Messenger, SMS & Discord?", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                                Spacer(Modifier.height(4.dp))
                                Text("Get Open Keyboard to send every Open Hub animated sticker from any chat app.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Spacer(Modifier.width(12.dp))
                            FilledTonalButton(onClick = onOpenKeyboardClick) { Text("Explore") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WallpapersTab(wallpapers: List<HubWallpaperItem>) {
    LazyColumn(
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("LIVE WALLPAPERS · COMING SOON", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Text("Animated Character Wallpapers", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
                    Text(
                        "Matching 4K static & smooth looping live wallpapers for your Home and Lock screen — Fennec Fox, Axolotl, Green Goblin, and more — dropping right into this tab automatically with no app update needed.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (wallpapers.isNotEmpty()) {
            item {
                Text("${wallpapers.size} wallpapers available", style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}

@Composable
private fun ProTab(
    isProUnlocked: Boolean,
    yearlyPrice: String,
    monthlyPrice: String,
    onStartYearly: () -> Unit,
    onStartMonthly: () -> Unit,
    onRestore: () -> Unit,
    onDebugToggle: () -> Unit,
) {
    LazyColumn(
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        if (isProUnlocked) "OPEN HUB PRO · ACTIVE ✓" else "OPEN HUB PRO · COMING SOON",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text("Always Generous Free Tier. Optional Pro Upgrade.", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
                    Text(
                        "• First 500 animated stickers (Packs 1–5) are 100% Free forever\n" +
                            "• 50% of every new character pack is Free forever\n" +
                            "• Open Hub Pro unlocks every Pro pack (Cheeky Couples, Holidays, Overeating & Top Meme Gags) plus upcoming Live Wallpapers & Sounds",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    if (!isProUnlocked) {
                        Button(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = onStartYearly,
                        ) {
                            Text("Start 28-day free trial · $yearlyPrice/yr (Save 58%)")
                        }
                        OutlinedButton(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = onStartMonthly,
                        ) {
                            Text("Monthly · $monthlyPrice/mo")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = onRestore) { Text("Restore subscription") }
                        if (BuildConfig.DEBUG) {
                            TextButton(onClick = onDebugToggle) {
                                Text(if (isProUnlocked) "Lock (Debug)" else "Test Unlock (Debug)")
                            }
                        }
                    }
                }
            }
        }
    }
}
