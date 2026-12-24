package com.luobi.app.ui.resources

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.luobi.app.data.local.LocalResourceManager
import com.luobi.app.data.local.ResourceFolderEntity
import com.luobi.app.data.local.ResourceItemEntity
import com.luobi.app.data.local.SubjectEntity
import com.luobi.app.security.ClipboardHelper
import com.luobi.app.ui.components.subjectColorOptionOf
import com.luobi.app.ui.motion.luobiPressFeedback
import com.luobi.app.ui.motion.rememberLuoBiHaptic
import com.luobi.app.ui.theme.LuoBiColors
import kotlinx.coroutines.delay

/**
 * 专注页「关联资料速查抽屉」（阶段 4 正式接入）：
 * - 默认优先展示当前专注科目的绑定资料，支持切换查看全部资料
 * - 学习中不退出计时器即可速查 PDF / Word / 纯文字 / 网址 / 密码卡片
 * - 未解锁私密项一律仅展示标题与锁标志，隐藏正文（「私密内容，验证后查看」）
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FocusResourcesDrawerSheet(
    currentSubject: SubjectEntity?,
    allSubjectsMap: Map<Long, SubjectEntity>,
    folders: List<ResourceFolderEntity>,
    allResources: List<ResourceItemEntity>,
    isVaultUnlocked: Boolean,
    hapticsEnabled: Boolean,
    onDismiss: () -> Unit,
    onOpenResource: (ResourceItemEntity) -> Unit,
) {
    val context = LocalContext.current
    val haptic = rememberLuoBiHaptic(enabled = hapticsEnabled)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val folderMap = remember(folders) { folders.associateBy { it.id } }

    val subjectBoundResources = remember(allResources, currentSubject?.id) {
        if (currentSubject == null) emptyList()
        else allResources.filter { it.subjectId == currentSubject.id }
    }
    var showAllMode by remember(currentSubject?.id) {
        mutableStateOf(currentSubject == null)
    }
    var inlineToast by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(inlineToast) {
        if (inlineToast != null) {
            delay(1700L)
            inlineToast = null
        }
    }

    val displayList = if (showAllMode) allResources else subjectBoundResources

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = LuoBiColors.PaperBackground,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.FolderOpen,
                        contentDescription = null,
                        tint = LuoBiColors.AccentPine,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "关联资料速查",
                            style = MaterialTheme.typography.titleLarge,
                            color = LuoBiColors.InkPrimary,
                        )
                        Text(
                            text = "查看资料期间，专注计时器在后台继续走时",
                            style = MaterialTheme.typography.labelSmall,
                            color = LuoBiColors.InkSecondary,
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "关闭", tint = LuoBiColors.InkSecondary)
                }
            }

            if (inlineToast != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = LuoBiColors.AccentPineSoft,
                ) {
                    Text(
                        text = inlineToast!!,
                        style = MaterialTheme.typography.labelMedium,
                        color = LuoBiColors.AccentPine,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 切换胶囊：当前科目绑定资料 vs 全部资料
            if (currentSubject != null) {
                val subjColor = subjectColorOptionOf(currentSubject.colorId).color
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        modifier = Modifier.luobiPressFeedback {
                            haptic.confirm()
                            showAllMode = false
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = if (!showAllMode) LuoBiColors.AccentPine else LuoBiColors.CardIvory,
                        border = BorderStroke(
                            1.dp,
                            if (!showAllMode) LuoBiColors.AccentPine else LuoBiColors.DividerStroke,
                        ),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (!showAllMode) LuoBiColors.CardIvory else subjColor),
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "${currentSubject.name} (${subjectBoundResources.size})",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (!showAllMode) LuoBiColors.CardIvory else LuoBiColors.InkSecondary,
                                fontWeight = if (!showAllMode) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }

                    Surface(
                        modifier = Modifier.luobiPressFeedback {
                            haptic.confirm()
                            showAllMode = true
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = if (showAllMode) LuoBiColors.AccentPine else LuoBiColors.CardIvory,
                        border = BorderStroke(
                            1.dp,
                            if (showAllMode) LuoBiColors.AccentPine else LuoBiColors.DividerStroke,
                        ),
                    ) {
                        Text(
                            text = "全部资料 (${allResources.size})",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (showAllMode) LuoBiColors.CardIvory else LuoBiColors.InkSecondary,
                            fontWeight = if (showAllMode) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            if (displayList.isEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = LuoBiColors.CardIvory,
                    border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = if (!showAllMode && currentSubject != null) {
                                "「${currentSubject.name}」暂未绑定资料"
                            } else {
                                "资料库暂无内容"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = LuoBiColors.InkPrimary,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "在底部「资料」页导入 PDF / Word 或新建笔记时绑定对应科目，专注中即可在此一键速查。",
                            style = MaterialTheme.typography.labelMedium,
                            color = LuoBiColors.InkMuted,
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 440.dp),
                    contentPadding = PaddingValues(bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    items(displayList, key = { it.id }) { item ->
                        ResourceItemCard(
                            item = item,
                            subject = item.subjectId?.let { allSubjectsMap[it] },
                            folderName = item.folderId?.let { folderMap[it]?.name },
                            isVaultUnlocked = isVaultUnlocked,
                            onClick = {
                                onDismiss()
                                onOpenResource(item)
                            },
                            onOpenLink = { url ->
                                haptic.confirm()
                                if (!LocalResourceManager.openUrlInBrowser(context, url)) {
                                    inlineToast = "未找到可用浏览器"
                                }
                            },
                            onCopyLink = { url ->
                                haptic.confirm()
                                ClipboardHelper.copyText(context, "网址链接", url, isSensitive = false)
                                inlineToast = "已复制链接"
                            },
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}
