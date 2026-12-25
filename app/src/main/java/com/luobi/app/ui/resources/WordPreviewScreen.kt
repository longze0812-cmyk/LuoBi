package com.luobi.app.ui.resources

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import com.luobi.app.ui.motion.luobiSafeNavBarPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luobi.app.data.local.DocxPreviewResult
import com.luobi.app.data.local.LocalResourceManager
import com.luobi.app.data.local.ResourceItemEntity
import com.luobi.app.security.ClipboardHelper
import com.luobi.app.ui.motion.luobiPressFeedback
import com.luobi.app.ui.motion.rememberLuoBiHaptic
import com.luobi.app.ui.theme.LuoBiColors
import com.luobi.app.ui.theme.tabular
import kotlinx.coroutines.launch

/**
 * Word 文档（.docx / .doc）预览页：
 * - .docx 做轻量纯本地正文提取预览，支持自由选择与一键复制正文
 * - .docx 与 .doc 均提供醒目一键「用外部软件打开」（FileProvider + Intent 唤起 WPS / Word 等）
 */
@Composable
fun WordPreviewScreen(
    item: ResourceItemEntity,
    hapticsEnabled: Boolean,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = rememberLuoBiHaptic(enabled = hapticsEnabled)
    val snackbarHostState = remember { SnackbarHostState() }

    var previewResult by remember(item.localRelativePath) { mutableStateOf<DocxPreviewResult?>(null) }
    var isLoading by remember(item.localRelativePath) { mutableStateOf(true) }

    LaunchedEffect(item.localRelativePath) {
        isLoading = true
        previewResult = LocalResourceManager.extractDocxPreview(context, item.localRelativePath)
        isLoading = false
    }

    fun launchExternal() {
        haptic.confirm()
        val ok = LocalResourceManager.openWithExternalApp(
            context = context,
            relativePath = item.localRelativePath,
            type = item.type,
            chooserTitle = "用外部软件打开 Word 文档",
        )
        if (!ok) {
            scope.launch {
                snackbarHostState.showSnackbar("手机暂未安装 WPS / Word 等外部阅读软件，可先看上方轻量预览，或安装 WPS Office / Microsoft Word 后重试")
            }
        }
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
                        val meta = buildString {
                            append(if (item.localRelativePath.lowercase().endsWith(".doc")) "Word (.doc)" else "Word (.docx) 轻量预览")
                            if (item.fileSizeBytes > 0L) {
                                append(" · ")
                                append(LocalResourceManager.formatFileSize(item.fileSizeBytes))
                            }
                        }
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = LuoBiColors.InkSecondary,
                        )
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                Surface(
                    modifier = Modifier.luobiPressFeedback { launchExternal() },
                    shape = RoundedCornerShape(999.dp),
                    color = LuoBiColors.AccentPine,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                            contentDescription = null,
                            tint = LuoBiColors.CardIvory,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "外部软件打开",
                            style = MaterialTheme.typography.labelMedium,
                            color = LuoBiColors.CardIvory,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }

            HorizontalDivider(color = LuoBiColors.DividerStroke)

            // 主内容区（LazyColumn 虚拟化分段渲染，长 Word 文档首帧顺滑零卡顿）
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp),
            ) {
                item(key = "word_banner", contentType = "banner") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFFF3EFE6),
                        border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Description,
                                    contentDescription = null,
                                    tint = Color(0xFF3E5673),
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.originalFileName.ifBlank { item.title },
                                        style = MaterialTheme.typography.labelLarge,
                                        color = LuoBiColors.InkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "如需完整公式、表格或排版编辑，请用 WPS / Word 打开",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LuoBiColors.InkSecondary,
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                }

                when {
                    isLoading -> {
                        item(key = "word_loading", contentType = "state") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 48.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(color = LuoBiColors.AccentPine)
                            }
                        }
                    }

                    previewResult?.isLegacyDoc == true -> {
                        item(key = "word_legacy", contentType = "state") {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(18.dp),
                                color = LuoBiColors.CardIvory,
                                border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 22.dp, vertical = 28.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(
                                        text = "旧版 Word（.doc）格式",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = LuoBiColors.InkPrimary,
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "文件已安全存入本地资料库，因 .doc 为二进制旧格式暂不做内置正文提取，点击下方按钮即可直接唤起 WPS 或 Word 完整阅览。",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = LuoBiColors.InkSecondary,
                                        textAlign = TextAlign.Center,
                                    )
                                    Spacer(modifier = Modifier.height(18.dp))
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(46.dp)
                                            .luobiPressFeedback { launchExternal() },
                                        shape = RoundedCornerShape(13.dp),
                                        color = LuoBiColors.AccentPine,
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxSize(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center,
                                        ) {
                                            Icon(
                                                Icons.AutoMirrored.Outlined.OpenInNew,
                                                contentDescription = null,
                                                tint = LuoBiColors.CardIvory,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "用外部软件打开",
                                                style = MaterialTheme.typography.titleMedium,
                                                color = LuoBiColors.CardIvory,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    previewResult?.errorMessage != null -> {
                        item(key = "word_error", contentType = "state") {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(18.dp),
                                color = LuoBiColors.CardIvory,
                                border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                            ) {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(
                                        text = previewResult!!.errorMessage!!,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = LuoBiColors.InkSecondary,
                                        textAlign = TextAlign.Center,
                                    )
                                    Spacer(modifier = Modifier.height(14.dp))
                                    Surface(
                                        modifier = Modifier.luobiPressFeedback { launchExternal() },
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
                        }
                    }

                    else -> {
                        val paras = previewResult?.paragraphs.orEmpty()
                        item(key = "word_body_header", contentType = "body_header") {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = if (paras.isEmpty()) RoundedCornerShape(18.dp) else RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
                                color = LuoBiColors.CardIvory,
                                border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = "纯本地提取正文 · ${previewResult?.charCount ?: 0} 字",
                                            style = MaterialTheme.typography.labelSmall.tabular(),
                                            color = LuoBiColors.AccentPine,
                                        )
                                        if (paras.isNotEmpty()) {
                                            Surface(
                                                modifier = Modifier.luobiPressFeedback {
                                                    haptic.confirm()
                                                    val full = paras.joinToString("\n\n") { it.text }
                                                    ClipboardHelper.copyText(context, item.title, full, isSensitive = false)
                                                    scope.launch { snackbarHostState.showSnackbar("已复制提取正文") }
                                                },
                                                shape = RoundedCornerShape(8.dp),
                                                color = LuoBiColors.SecondaryFill,
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Icon(
                                                        Icons.Outlined.ContentCopy,
                                                        contentDescription = null,
                                                        tint = LuoBiColors.InkSecondary,
                                                        modifier = Modifier.size(13.dp),
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text(
                                                        text = "复制正文",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = LuoBiColors.InkSecondary,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    if (paras.isEmpty()) {
                                        Spacer(modifier = Modifier.height(10.dp))
                                        HorizontalDivider(color = LuoBiColors.DividerStroke.copy(alpha = 0.6f))
                                        Spacer(modifier = Modifier.height(12.dp))
                                        Text(
                                            text = "未提取到纯文字段落（文档可能以图片或表格为主），请用外部软件打开查看。",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = LuoBiColors.InkMuted,
                                        )
                                    }
                                }
                            }
                        }

                        if (paras.isNotEmpty()) {
                            itemsIndexed(
                                items = paras,
                                key = { idx, _ -> "para_$idx" },
                                contentType = { _, para -> if (para.isHeading) "heading" else "paragraph" },
                            ) { idx, para ->
                                val isLast = idx == paras.lastIndex && previewResult?.isTruncated != true
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = if (isLast) RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp) else RoundedCornerShape(0.dp),
                                    color = LuoBiColors.CardIvory,
                                    border = BorderStroke(0.5.dp, LuoBiColors.DividerStroke.copy(alpha = 0.45f)),
                                ) {
                                    SelectionContainer {
                                        Text(
                                            text = para.text,
                                            style = if (para.isHeading) {
                                                MaterialTheme.typography.titleMedium.copy(
                                                    fontWeight = FontWeight.SemiBold,
                                                    lineHeight = 25.sp,
                                                )
                                            } else {
                                                MaterialTheme.typography.bodyLarge.copy(lineHeight = 26.sp)
                                            },
                                            color = if (para.isHeading) LuoBiColors.AccentPine else LuoBiColors.InkPrimary,
                                            modifier = Modifier.padding(
                                                start = 18.dp,
                                                end = 18.dp,
                                                top = if (idx == 0) 12.dp else 5.dp,
                                                bottom = if (isLast) 18.dp else 5.dp,
                                            ),
                                        )
                                    }
                                }
                            }
                        }

                        if (previewResult?.isTruncated == true) {
                            item(key = "word_truncated", contentType = "footer") {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp),
                                    color = LuoBiColors.CardIvory,
                                    border = BorderStroke(0.5.dp, LuoBiColors.DividerStroke.copy(alpha = 0.6f)),
                                ) {
                                    Text(
                                        text = "文档较长，已截断轻量预览；请用外部软件打开查看全文。",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LuoBiColors.InkMuted,
                                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                                    )
                                }
                            }
                        }

                        item(key = "word_open_external", contentType = "action") {
                            Spacer(modifier = Modifier.height(14.dp))
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .luobiPressFeedback { launchExternal() },
                                shape = RoundedCornerShape(14.dp),
                                color = LuoBiColors.AccentPineSoft,
                                border = BorderStroke(1.dp, LuoBiColors.AccentPine.copy(alpha = 0.45f)),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                        contentDescription = null,
                                        tint = LuoBiColors.AccentPine,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "用外部软件打开（WPS / Word）",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = LuoBiColors.AccentPine,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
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
                .padding(16.dp),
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
}
