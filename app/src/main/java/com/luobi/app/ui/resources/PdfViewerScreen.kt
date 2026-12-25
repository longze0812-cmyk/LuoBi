package com.luobi.app.ui.resources

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import com.luobi.app.ui.motion.luobiSafeNavBarPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.luobi.app.LuoBiApplication
import com.luobi.app.data.local.LocalResourceManager
import com.luobi.app.data.local.ResourceItemEntity
import com.luobi.app.ui.motion.luobiPressFeedback
import com.luobi.app.ui.motion.rememberLuoBiHaptic
import com.luobi.app.ui.theme.LuoBiColors
import com.luobi.app.ui.theme.luobiOutlinedTextFieldColors
import com.luobi.app.ui.theme.tabular
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * 内置 PdfRenderer 顺滑阅览器：
 * - 上下滚动翻页 + 双指缩放（1.0x ~ 3.5x）与双击缩放/复位
 * - 页码跳转弹窗与前后页切换
 * - LruCache 位图缓存（约 18MB 上限）自动淘汰防 OOM，关闭即刻释放 PdfRenderer 与 ParcelFileDescriptor
 * - 顶部醒目「用外部软件打开」通过 FileProvider 唤起系统应用
 */
@Composable
fun PdfViewerScreen(
    item: ResourceItemEntity,
    hapticsEnabled: Boolean,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = rememberLuoBiHaptic(enabled = hapticsEnabled)
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()

    val density = LocalDensity.current
    val screenWidthPx = with(density) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
        .roundToInt()
        .coerceIn(720, 1440)

    var pfd by remember(item.localRelativePath) { mutableStateOf<ParcelFileDescriptor?>(null) }
    var renderer by remember(item.localRelativePath) { mutableStateOf<PdfRenderer?>(null) }
    var pageCount by remember(item.localRelativePath) { mutableIntStateOf(0) }
    var loadError by remember(item.localRelativePath) { mutableStateOf<String?>(null) }
    var isLoading by remember(item.localRelativePath) { mutableStateOf(true) }

    val renderMutex = remember(item.localRelativePath) { Mutex() }
    val isRendererClosed = remember(item.localRelativePath) { AtomicBoolean(false) }
    val bitmapCache = remember(item.localRelativePath) {
        // 根据进程可用堆动态计算位图缓存上限（8MB ~ 20MB），超大 PDF 翻页自动淘汰防 OOM
        val maxKb = ((Runtime.getRuntime().maxMemory() / 1024L) / 14L)
            .toInt()
            .coerceIn(8 * 1024, 20 * 1024)
        object : LruCache<Int, Bitmap>(maxKb) {
            override fun sizeOf(key: Int, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
        }
    }

    // 缩放和平移状态（1f 时正常上下滚页；>1f 时支持平滑拖拽查看细节）
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var showJumpDialog by remember { mutableStateOf(false) }

    fun clampPan(raw: Offset, scale: Float): Offset {
        if (scale <= 1.01f || viewportSize.width <= 0 || viewportSize.height <= 0) return Offset.Zero
        val maxX = (viewportSize.width * (scale - 1f)) / 2f
        val maxY = (viewportSize.height * (scale - 1f)) / 2f
        return Offset(
            x = raw.x.coerceIn(-maxX, maxX),
            y = raw.y.coerceIn(-maxY, maxY),
        )
    }

    fun openExternalPdfWithFeedback() {
        haptic.confirm()
        if (!LocalResourceManager.openWithExternalApp(context, item.localRelativePath, item.type)) {
            scope.launch {
                snackbarHostState.showSnackbar("手机暂未安装外部 PDF 软件，可继续使用内置阅览器，或安装 WPS / PDF 阅读器后重试")
            }
        }
    }

    LaunchedEffect(item.localRelativePath) {
        isLoading = true
        loadError = null
        withContext(Dispatchers.IO) {
            var openedFd: ParcelFileDescriptor? = null
            var openedPdf: PdfRenderer? = null
            try {
                val file = LocalResourceManager.resolveFile(context, item.localRelativePath)
                if (!file.exists()) {
                    loadError = "未找到本地 PDF 文件，请重新导入。"
                } else {
                    val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                    openedFd = fd
                    val pdf = PdfRenderer(fd)
                    openedPdf = pdf
                    val attached = renderMutex.withLock {
                        if (isRendererClosed.get()) {
                            false
                        } else {
                            pfd = fd
                            renderer = pdf
                            pageCount = pdf.pageCount
                            true
                        }
                    }
                    if (!attached) {
                        runCatching { pdf.close() }
                        runCatching { fd.close() }
                    }
                }
            } catch (_: Exception) {
                runCatching { openedPdf?.close() }
                runCatching { openedFd?.close() }
                loadError = "无法解析此 PDF 文件（可能已加密或损坏），请尝试用外部软件打开。"
            } finally {
                isLoading = false
            }
        }
    }

    DisposableEffect(item.localRelativePath) {
        onDispose {
            isRendererClosed.set(true)
            bitmapCache.evictAll()
            val closingRenderer = renderer
            val closingPfd = pfd
            renderer = null
            pfd = null
            val cleanupScope = (context.applicationContext as? LuoBiApplication)?.applicationScope
            if (cleanupScope != null) {
                cleanupScope.launch(Dispatchers.IO) {
                    renderMutex.withLock {
                        runCatching { closingRenderer?.close() }
                        runCatching { closingPfd?.close() }
                    }
                }
            } else {
                runCatching { closingRenderer?.close() }
                runCatching { closingPfd?.close() }
            }
        }
    }

    val currentPageIndex by remember {
        derivedStateOf { listState.firstVisibleItemIndex.coerceIn(0, (pageCount - 1).coerceAtLeast(0)) }
    }
    val isScrollEnabled by remember {
        derivedStateOf { zoomScale <= 1.05f }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LuoBiColors.PaperBackground)
            .statusBarsPadding()
            .luobiSafeNavBarPadding(),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 顶部栏
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(LuoBiColors.CardIvory)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回",
                            tint = LuoBiColors.InkPrimary,
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = LuoBiColors.InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val infoText = buildString {
                            if (pageCount > 0) append("共 $pageCount 页")
                            if (item.fileSizeBytes > 0L) {
                                if (isNotEmpty()) append(" · ")
                                append(LocalResourceManager.formatFileSize(item.fileSizeBytes))
                            }
                            if (zoomScale > 1.02f) {
                                if (isNotEmpty()) append(" · ")
                                append("${(zoomScale * 100).roundToInt()}%")
                            }
                        }
                        if (infoText.isNotEmpty()) {
                            Text(
                                text = infoText,
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = LuoBiColors.InkSecondary,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                Surface(
                    modifier = Modifier.luobiPressFeedback { openExternalPdfWithFeedback() },
                    shape = RoundedCornerShape(999.dp),
                    color = LuoBiColors.AccentPineSoft,
                    border = BorderStroke(1.dp, LuoBiColors.AccentPine.copy(alpha = 0.4f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                            contentDescription = null,
                            tint = LuoBiColors.AccentPine,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "外部打开",
                            style = MaterialTheme.typography.labelMedium,
                            color = LuoBiColors.AccentPine,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }

            HorizontalDivider(color = LuoBiColors.DividerStroke)

            // 主阅览画布（1.0x 下把单指上下滑动完整交给 LazyColumn，双指缩放与放大平移互不打架）
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds()
                    .onSizeChanged { viewportSize = it }
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (zoomScale > 1.1f) {
                                    zoomScale = 1f
                                    panOffset = Offset.Zero
                                } else {
                                    zoomScale = 2.0f
                                    panOffset = clampPan(panOffset, 2.0f)
                                }
                            },
                        )
                    }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            do {
                                val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                                val pressedCount = event.changes.count { it.pressed }
                                if (pressedCount >= 2 || zoomScale > 1.01f) {
                                    val zoomChange = event.calculateZoom()
                                    val panChange = event.calculatePan()
                                    val nextScale = (zoomScale * zoomChange).coerceIn(1f, 3.5f)
                                    zoomScale = nextScale
                                    panOffset = clampPan(panOffset + panChange, nextScale)
                                    if (pressedCount >= 2 || (zoomScale > 1.01f && panChange != Offset.Zero)) {
                                        event.changes.forEach { it.consume() }
                                    }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    },
            ) {
                when {
                    isLoading -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = LuoBiColors.AccentPine)
                        }
                    }

                    loadError != null -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                text = loadError!!,
                                style = MaterialTheme.typography.bodyMedium,
                                color = LuoBiColors.InkSecondary,
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Surface(
                                modifier = Modifier.luobiPressFeedback { openExternalPdfWithFeedback() },
                                shape = RoundedCornerShape(12.dp),
                                color = LuoBiColors.AccentPine,
                            ) {
                                Text(
                                    text = "用外部软件打开",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = LuoBiColors.CardIvory,
                                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                                )
                            }
                        }
                    }

                    renderer != null && pageCount > 0 -> {
                        LazyColumn(
                            state = listState,
                            userScrollEnabled = isScrollEnabled,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = zoomScale
                                    scaleY = zoomScale
                                    translationX = panOffset.x
                                    translationY = panOffset.y
                                },
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(pageCount, key = { it }) { pageIdx ->
                                PdfPageTile(
                                    pageIndex = pageIdx,
                                    totalPages = pageCount,
                                    renderer = renderer!!,
                                    renderMutex = renderMutex,
                                    isRendererClosed = isRendererClosed,
                                    cache = bitmapCache,
                                    targetWidthPx = screenWidthPx,
                                )
                            }
                        }
                    }
                }
            }

            // 底部控制条：页码跳转 + 缩放微调（充足热区与底部手势区安全间距）
            if (pageCount > 0 && loadError == null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = LuoBiColors.CardIvory,
                    border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                enabled = currentPageIndex > 0,
                                onClick = {
                                    haptic.confirm()
                                    zoomScale = 1f
                                    panOffset = Offset.Zero
                                    scope.launch { listState.animateScrollToItem((currentPageIndex - 1).coerceAtLeast(0)) }
                                },
                                modifier = Modifier.size(44.dp),
                            ) {
                                Icon(
                                    Icons.Outlined.ChevronLeft,
                                    contentDescription = "上一页",
                                    tint = if (currentPageIndex > 0) LuoBiColors.InkPrimary else LuoBiColors.DividerStroke,
                                )
                            }

                            Surface(
                                modifier = Modifier
                                    .heightIn(min = 40.dp)
                                    .luobiPressFeedback { showJumpDialog = true },
                                shape = RoundedCornerShape(10.dp),
                                color = LuoBiColors.SecondaryFill,
                                border = BorderStroke(0.8.dp, LuoBiColors.DividerStroke),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                                ) {
                                    Text(
                                        text = "第 ${currentPageIndex + 1} / $pageCount 页 · 跳转",
                                        style = MaterialTheme.typography.labelMedium.tabular(),
                                        color = LuoBiColors.InkPrimary,
                                    )
                                }
                            }

                            IconButton(
                                enabled = currentPageIndex < pageCount - 1,
                                onClick = {
                                    haptic.confirm()
                                    zoomScale = 1f
                                    panOffset = Offset.Zero
                                    scope.launch { listState.animateScrollToItem((currentPageIndex + 1).coerceAtMost(pageCount - 1)) }
                                },
                                modifier = Modifier.size(44.dp),
                            ) {
                                Icon(
                                    Icons.Outlined.ChevronRight,
                                    contentDescription = "下一页",
                                    tint = if (currentPageIndex < pageCount - 1) LuoBiColors.InkPrimary else LuoBiColors.DividerStroke,
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                enabled = zoomScale > 1.01f,
                                onClick = {
                                    val next = (zoomScale - 0.5f).coerceAtLeast(1f)
                                    zoomScale = next
                                    panOffset = clampPan(panOffset, next)
                                },
                                modifier = Modifier.size(42.dp),
                            ) {
                                Icon(
                                    Icons.Outlined.ZoomOut,
                                    contentDescription = "缩小",
                                    tint = if (zoomScale > 1.01f) LuoBiColors.InkPrimary else LuoBiColors.DividerStroke,
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                            Text(
                                text = "${(zoomScale * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = LuoBiColors.InkSecondary,
                            )
                            IconButton(
                                enabled = zoomScale < 3.45f,
                                onClick = {
                                    zoomScale = (zoomScale + 0.5f).coerceAtMost(3.5f)
                                },
                                modifier = Modifier.size(42.dp),
                            ) {
                                Icon(
                                    Icons.Outlined.ZoomIn,
                                    contentDescription = "放大",
                                    tint = if (zoomScale < 3.45f) LuoBiColors.InkPrimary else LuoBiColors.DividerStroke,
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 60.dp, start = 16.dp, end = 16.dp),
        ) { data ->
            Snackbar(
                containerColor = LuoBiColors.InkPrimary,
                contentColor = LuoBiColors.CardIvory,
                shape = RoundedCornerShape(12.dp),
            ) {
                Text(data.visuals.message, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }

    if (showJumpDialog && pageCount > 0) {
        var pageInput by remember { mutableStateOf((currentPageIndex + 1).toString()) }
        val parsed = pageInput.toIntOrNull()
        AlertDialog(
            onDismissRequest = { showJumpDialog = false },
            containerColor = LuoBiColors.CardIvory,
            title = { Text("跳转到指定页", color = LuoBiColors.InkPrimary) },
            text = {
                OutlinedTextField(
                    value = pageInput,
                    onValueChange = { s -> pageInput = s.filter { it.isDigit() }.take(4) },
                    label = { Text("页码（1 – $pageCount）") },
                    singleLine = true,
                    colors = luobiOutlinedTextFieldColors(),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = parsed != null && parsed in 1..pageCount,
                    onClick = {
                        val targetIdx = (parsed!! - 1).coerceIn(0, pageCount - 1)
                        showJumpDialog = false
                        zoomScale = 1f
                        panOffset = Offset.Zero
                        scope.launch { listState.scrollToItem(targetIdx) }
                    },
                ) {
                    Text("跳转", color = LuoBiColors.AccentPine, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showJumpDialog = false }) {
                    Text("取消", color = LuoBiColors.InkSecondary)
                }
            },
        )
    }
}

@Composable
private fun PdfPageTile(
    pageIndex: Int,
    totalPages: Int,
    renderer: PdfRenderer,
    renderMutex: Mutex,
    isRendererClosed: AtomicBoolean,
    cache: LruCache<Int, Bitmap>,
    targetWidthPx: Int,
) {
    var bitmap by remember(pageIndex) { mutableStateOf(cache.get(pageIndex)) }
    var aspectRatio by remember(pageIndex) { mutableFloatStateOf(0.707f) }

    LaunchedEffect(pageIndex, renderer) {
        val cached = cache.get(pageIndex)
        if (cached != null && !cached.isRecycled) {
            bitmap = cached
            aspectRatio = cached.width.toFloat() / cached.height.coerceAtLeast(1).toFloat()
            return@LaunchedEffect
        }
        val rendered = withContext(Dispatchers.IO) {
            renderMutex.withLock {
                if (isRendererClosed.get()) return@withLock null
                try {
                    renderer.openPage(pageIndex).use { page ->
                        val ratio = (page.width.toFloat() / page.height.coerceAtLeast(1).toFloat())
                            .coerceIn(0.35f, 2.8f)
                        var w = targetWidthPx.coerceAtMost(1320)
                        var h = (w / ratio).roundToInt().coerceIn(200, 2000)
                        // 单页像素封顶（约 160 万像素 ≈ 6MB ARGB），防止超大/超长海报页触发 OOM
                        val maxPixels = 1_600_000.0
                        val pixels = w.toDouble() * h.toDouble()
                        if (pixels > maxPixels) {
                            val scale = sqrt(maxPixels / pixels)
                            w = (w * scale).roundToInt().coerceAtLeast(240)
                            h = (h * scale).roundToInt().coerceAtLeast(200)
                        }
                        val bmp = try {
                            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        } catch (_: OutOfMemoryError) {
                            cache.evictAll()
                            // PdfRenderer.Page.render 仅支持 ARGB_8888，OOM 时必须缩小尺寸而非改用 RGB_565
                            Bitmap.createBitmap(
                                (w * 0.55f).roundToInt().coerceAtLeast(240),
                                (h * 0.55f).roundToInt().coerceAtLeast(200),
                                Bitmap.Config.ARGB_8888,
                            )
                        }
                        bmp.eraseColor(AndroidColor.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        cache.put(pageIndex, bmp)
                        bmp to ratio
                    }
                } catch (_: Throwable) {
                    null
                }
            }
        }
        if (rendered != null) {
            bitmap = rendered.first
            aspectRatio = rendered.second
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = LuoBiColors.CardIvory,
        border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
        shadowElevation = 1.dp,
    ) {
        Column {
            val bmp = bitmap
            if (bmp != null && !bmp.isRecycled) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "第 ${pageIndex + 1} 页",
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(aspectRatio.coerceIn(0.4f, 2.5f))
                        .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)),
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(0.707f),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 2.dp,
                        color = LuoBiColors.AccentPine,
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(LuoBiColors.PaperBackground.copy(alpha = 0.7f))
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                Text(
                    text = "P.${pageIndex + 1} / $totalPages",
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = LuoBiColors.InkMuted,
                )
            }
        }
    }
}
