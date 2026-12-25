package com.luobi.app.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import com.luobi.app.ui.motion.luobiSafeNavBarPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.luobi.app.data.local.LocalPhotoManager
import com.luobi.app.ui.theme.LuoBiColors
import com.luobi.app.ui.theme.tabular

/**
 * 全屏本地照片查看器：
 * - 支持双指缩放（1x–4x）、双击放大/还原、放大后拖拽平移
 * - 支持 HorizontalPager 左右滑切多图（1x 下不拦截水平翻页手势）
 * - 支持删除单张照片（带二次确认）
 */
@Composable
fun PhotoFullscreenViewerDialog(
    photoPaths: List<String>,
    initialIndex: Int,
    onDismiss: () -> Unit,
    onDeletePhoto: ((String) -> Unit)? = null,
) {
    if (photoPaths.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }

    val safeInitial = initialIndex.coerceIn(0, photoPaths.lastIndex)
    val pagerState = rememberPagerState(initialPage = safeInitial, pageCount = { photoPaths.size })
    var confirmDeletePath by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF161310)),
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                key = { idx -> photoPaths.getOrElse(idx) { idx.toString() } },
            ) { page ->
                val relPath = photoPaths.getOrNull(page) ?: return@HorizontalPager
                ZoomableLocalPhotoPage(relativePath = relPath)
            }

            // 顶部控制栏
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .align(Alignment.TopCenter),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.45f),
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "关闭大图",
                            tint = Color(0xFFF7F3EB),
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color.Black.copy(alpha = 0.45f),
                ) {
                    Text(
                        text = "${pagerState.currentPage + 1} / ${photoPaths.size}",
                        style = MaterialTheme.typography.labelLarge.tabular(),
                        color = Color(0xFFF7F3EB),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }

                if (onDeletePhoto != null) {
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.45f),
                    ) {
                        IconButton(
                            onClick = {
                                val current = photoPaths.getOrNull(pagerState.currentPage)
                                if (current != null) confirmDeletePath = current
                            },
                            modifier = Modifier.size(40.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = "删除照片",
                                tint = Color(0xFFF5CFC6),
                            )
                        }
                    }
                } else {
                    Spacer(modifier = Modifier.width(40.dp))
                }
            }

            // 底部轻量操作提示
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color.Black.copy(alpha = 0.42f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .luobiSafeNavBarPadding()
                    .padding(bottom = 22.dp),
            ) {
                Text(
                    text = if (photoPaths.size > 1) {
                        "双击或双指缩放 · 左右滑切"
                    } else {
                        "双击或双指缩放查看细节"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFE5DDD1),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }
        }
    }

    confirmDeletePath?.let { pathToDelete ->
        AlertDialog(
            onDismissRequest = { confirmDeletePath = null },
            containerColor = LuoBiColors.CardIvory,
            title = { Text("删除这张照片？", color = LuoBiColors.InkPrimary) },
            text = {
                Text(
                    text = "删除后会同步从本地私有存储清理该图片文件。",
                    color = LuoBiColors.InkSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDeletePath = null
                        onDeletePhoto?.invoke(pathToDelete)
                    },
                ) {
                    Text("确认删除", color = LuoBiColors.StampVermilion, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeletePath = null }) {
                    Text("取消", color = LuoBiColors.InkSecondary)
                }
            },
        )
    }
}

@Composable
private fun ZoomableLocalPhotoPage(relativePath: String) {
    val context = LocalContext.current
    val file = remember(relativePath) { LocalPhotoManager.resolveFile(context, relativePath) }

    var scale by remember(relativePath) { mutableFloatStateOf(1f) }
    var offset by remember(relativePath) { mutableStateOf(Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it }
            .pointerInput(relativePath) {
                detectTapGestures(
                    onDoubleTap = {
                        if (scale > 1.05f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                        }
                    },
                )
            }
            .pointerInput(relativePath) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pointerCount = event.changes.count { it.pressed }
                        val zoomChange = event.calculateZoom()
                        val panChange = event.calculatePan()

                        if (pointerCount >= 2 || scale > 1.01f) {
                            val newScale = (scale * zoomChange).coerceIn(1f, 4f)
                            scale = newScale
                            var consumedPan = pointerCount >= 2 || zoomChange != 1f
                            if (newScale <= 1.01f) {
                                offset = Offset.Zero
                            } else {
                                val maxX = (containerSize.width * (newScale - 1f)) / 2f
                                val maxY = (containerSize.height * (newScale - 1f)) / 2f
                                val prevX = offset.x
                                val nextX = (offset.x + panChange.x).coerceIn(-maxX, maxX)
                                val nextY = (offset.y + panChange.y).coerceIn(-maxY, maxY)
                                offset = Offset(x = nextX, y = nextY)
                                // 边缘未消耗横向位移时放行给 HorizontalPager 翻页，其余情况拦截防抖
                                val movedHorizontally = kotlin.math.abs(nextX - prevX) > 0.5f
                                val verticalDominant = kotlin.math.abs(panChange.y) > kotlin.math.abs(panChange.x)
                                if (movedHorizontally || verticalDominant) {
                                    consumedPan = true
                                }
                            }
                            if (consumedPan) {
                                event.changes.forEach { it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = file,
            contentDescription = "照片大图",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
        )
    }
}
