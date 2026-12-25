package com.luobi.app.ui.resources

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.luobi.app.data.local.LocalResourceManager
import com.luobi.app.data.local.ResourceFolderEntity
import com.luobi.app.data.local.ResourceItemEntity
import com.luobi.app.data.local.ResourceTypes
import com.luobi.app.data.local.SubjectEntity
import com.luobi.app.security.ClipboardHelper
import com.luobi.app.ui.components.EmptyIllustrationKind
import com.luobi.app.ui.components.LuoBiEmptyIllustration
import com.luobi.app.ui.components.formatDateTimeShort
import com.luobi.app.ui.components.subjectColorOptionOf
import com.luobi.app.ui.motion.LuoBiMotion
import com.luobi.app.ui.motion.luobiPressFeedback
import com.luobi.app.ui.motion.luobiSafeNavBarPadding
import com.luobi.app.ui.motion.rememberLuoBiHaptic
import com.luobi.app.ui.motion.rememberReduceMotion
import com.luobi.app.ui.theme.LuoBiColors
import com.luobi.app.ui.theme.luobiOutlinedTextFieldColors
import com.luobi.app.ui.theme.tabular
import kotlinx.coroutines.launch

private val DIVIDER_RUN_REGEX = Regex("""[─━—–\-_=*~]{2,}""")
private val MULTI_SPACE_REGEX = Regex("""\s+""")
private val MULTI_DOT_REGEX = Regex("""(\s*·\s*){2,}""")

/**
 * 清理纯文字文档在列表卡片中的摘要：
 * - 自动过滤/折叠连续分隔线（─、━、-、_、=、* 等），替换为空格或 `·`
 * - 合并多余换行与空白，使摘要干净易读
 */
fun sanitizeResourcePreviewSnippet(raw: String): String {
    if (raw.isBlank()) return ""
    val cleanedLines = raw
        .replace("\r\n", "\n")
        .split("\n")
        .map { line ->
            DIVIDER_RUN_REGEX.replace(line, " ")
                .replace(MULTI_SPACE_REGEX, " ")
                .trim()
        }
        .filter { it.isNotEmpty() }
    if (cleanedLines.isEmpty()) return ""
    return cleanedLines
        .joinToString(" · ")
        .replace(MULTI_DOT_REGEX, " · ")
        .trim(' ', '·')
}

/**
 * 资料库首页（「资料」Tab）：
 * - 多级分类文件夹与面包屑导航
 * - 置顶常用、最近打开、科目筛选
 * - 关键词搜索（匹配标题、文件夹名、未加锁纯文字正文与网址；严格跳过所有私密密文）
 * - 未解锁私密项统一隐藏正文（显示「私密内容，验证后查看」）
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResourcesScreen(
    folders: List<ResourceFolderEntity>,
    items: List<ResourceItemEntity>,
    activeSubjects: List<SubjectEntity>,
    allSubjectsMap: Map<Long, SubjectEntity>,
    hasVaultPassphrase: Boolean,
    isVaultUnlocked: Boolean,
    isTabActiveProvider: () -> Boolean = { true },
    hapticsEnabled: Boolean,
    externalToastMessage: String?,
    onConsumeExternalToast: () -> Unit,
    onLockVaultNow: () -> Unit,
    onRequestVaultSetupOrUnlock: (onUnlocked: () -> Unit) -> Unit,
    onCreateFolder: (parentId: Long?, name: String) -> Unit,
    onRenameFolder: (ResourceFolderEntity, String) -> Unit,
    onDeleteFolder: (ResourceFolderEntity) -> Unit,
    onOpenNote: (item: ResourceItemEntity?, currentFolderId: Long?, subjectId: Long?) -> Unit,
    onCreateOrEditLink: (item: ResourceItemEntity?, currentFolderId: Long?, subjectId: Long?) -> Unit,
    onOpenSecretAccount: (item: ResourceItemEntity?, currentFolderId: Long?, subjectId: Long?) -> Unit,
    onImportPdf: (currentFolderId: Long?, subjectId: Long?) -> Unit,
    onImportWord: (currentFolderId: Long?, subjectId: Long?) -> Unit,
    onOpenPdf: (ResourceItemEntity) -> Unit,
    onOpenWord: (ResourceItemEntity) -> Unit,
    onTogglePin: (ResourceItemEntity) -> Unit,
    onDeleteItem: (ResourceItemEntity) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = rememberLuoBiHaptic(enabled = hapticsEnabled)
    val reduceMotion = rememberReduceMotion()
    val snackbarHostState = remember { SnackbarHostState() }

    var currentFolderId by rememberSaveable { mutableStateOf<Long?>(null) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedSubjectFilterId by rememberSaveable { mutableStateOf<Long?>(null) }
    var pinnedExpanded by rememberSaveable { mutableStateOf(false) }

    var showCreateMenuSheet by remember { mutableStateOf(false) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var renamingFolder by remember { mutableStateOf<ResourceFolderEntity?>(null) }
    var deletingFolder by remember { mutableStateOf<ResourceFolderEntity?>(null) }
    var deletingItem by remember { mutableStateOf<ResourceItemEntity?>(null) }

    val folderMap = remember(folders) { folders.associateBy { it.id } }

    // 隔离到独立子 Composable 中监听可见态，切走/切回底部 Tab 时不触发整个 ResourcesScreen 重组
    ResourcesTabActiveEffects(
        isTabActiveProvider = isTabActiveProvider,
        externalToastMessage = externalToastMessage,
        snackbarHostState = snackbarHostState,
        onConsumeExternalToast = onConsumeExternalToast,
        canHandleBack = searchQuery.isNotEmpty() || currentFolderId != null,
        onHandleBack = {
            when {
                searchQuery.isNotEmpty() -> searchQuery = ""
                currentFolderId != null -> currentFolderId = folderMap[currentFolderId]?.parentId
            }
        },
    )

    // 面包屑路径（根 -> ... -> 当前文件夹）
    val breadcrumbs = remember(currentFolderId, folderMap) {
        val path = mutableListOf<ResourceFolderEntity>()
        var cursor = currentFolderId
        var guard = 0
        while (cursor != null && guard < 16) {
            val f = folderMap[cursor] ?: break
            path.add(0, f)
            cursor = f.parentId
            guard++
        }
        path
    }

    val trimmedQuery = searchQuery.trim()
    val isSearching = trimmedQuery.isNotEmpty()
    val isFilteringBySubject = selectedSubjectFilterId != null

    // 严格遵守安全红线：关键词搜索绝不扫描 isLocked 项的 content 密文！
    val matchedFolders = remember(folders, trimmedQuery) {
        if (!isSearching) emptyList()
        else folders.filter { it.name.contains(trimmedQuery, ignoreCase = true) }
    }
    val matchedItems = remember(items, trimmedQuery, selectedSubjectFilterId) {
        items.filter { item ->
            val subjectOk = selectedSubjectFilterId == null || item.subjectId == selectedSubjectFilterId
            if (!subjectOk) return@filter false
            if (!isSearching) return@filter true
            val titleMatch = item.title.contains(trimmedQuery, ignoreCase = true)
            if (item.isLocked) {
                // 私密项只允许匹配公开标题，绝不触碰或扫描密文
                titleMatch
            } else {
                val contentMatch = (item.type == ResourceTypes.NOTE || item.type == ResourceTypes.LINK) &&
                    item.content.contains(trimmedQuery, ignoreCase = true)
                val urlMatch = item.type == ResourceTypes.LINK &&
                    item.url.contains(trimmedQuery, ignoreCase = true)
                val fileMatch = item.originalFileName.contains(trimmedQuery, ignoreCase = true)
                titleMatch || contentMatch || urlMatch || fileMatch
            }
        }
    }

    val pinnedItems = remember(items) { items.filter { it.isPinned } }
    val recentItems = remember(items) {
        items.filter { it.lastOpenedMillis > 0L }
            .sortedByDescending { it.lastOpenedMillis }
            .take(6)
    }
    val childFoldersInCurrent = remember(folders, currentFolderId) {
        folders.filter { it.parentId == currentFolderId }
    }
    val itemsInCurrent = remember(items, currentFolderId) {
        items.filter { it.folderId == currentFolderId }
    }

    // O(F + I) 统计各文件夹下的直属条目数，避免嵌套遍历
    val itemCountByFolder = remember(items, folders) {
        val childFolderCounts = folders.mapNotNull { it.parentId }.groupingBy { it }.eachCount()
        val itemCounts = items.mapNotNull { it.folderId }.groupingBy { it }.eachCount()
        buildMap(folders.size) {
            for (folder in folders) {
                put(folder.id, (childFolderCounts[folder.id] ?: 0) + (itemCounts[folder.id] ?: 0))
            }
        }
    }

    val isEntireLibraryEmpty = folders.isEmpty() && items.isEmpty()

    fun openItem(item: ResourceItemEntity) {
        haptic.confirm()
        when (item.type) {
            ResourceTypes.PDF -> onOpenPdf(item)
            ResourceTypes.WORD -> onOpenWord(item)
            ResourceTypes.LINK -> onCreateOrEditLink(item, item.folderId, item.subjectId)
            ResourceTypes.NOTE -> {
                if (item.isLocked) {
                    onRequestVaultSetupOrUnlock {
                        onOpenNote(item, item.folderId, item.subjectId)
                    }
                } else {
                    onOpenNote(item, item.folderId, item.subjectId)
                }
            }
            ResourceTypes.SECRET_ACCOUNT -> {
                onRequestVaultSetupOrUnlock {
                    onOpenSecretAccount(item, item.folderId, item.subjectId)
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LuoBiColors.PaperBackground),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 1. 顶部栏：标题 + 私密锁状态胶囊 + 「+ 新建」按钮
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = "资料",
                        style = MaterialTheme.typography.headlineMedium,
                        color = LuoBiColors.InkPrimary,
                    )
                    Text(
                        text = "多级分类 · 本地离线 · 私密独立加密",
                        style = MaterialTheme.typography.labelSmall,
                        color = LuoBiColors.InkSecondary,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // 私密锁状态胶囊
                    Surface(
                        modifier = Modifier.luobiPressFeedback {
                            haptic.confirm()
                            if (isVaultUnlocked) {
                                onLockVaultNow()
                                scope.launch { snackbarHostState.showSnackbar("私密锁已立即上锁") }
                            } else {
                                onRequestVaultSetupOrUnlock {
                                    scope.launch { snackbarHostState.showSnackbar("私密锁已解锁") }
                                }
                            }
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = when {
                            isVaultUnlocked -> LuoBiColors.AccentPineSoft
                            hasVaultPassphrase -> LuoBiColors.CardIvory
                            else -> LuoBiColors.CardIvory
                        },
                        border = BorderStroke(
                            1.dp,
                            if (isVaultUnlocked) LuoBiColors.AccentPine.copy(alpha = 0.45f) else LuoBiColors.DividerStroke,
                        ),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (isVaultUnlocked) Icons.Outlined.LockOpen else Icons.Outlined.Lock,
                                contentDescription = "私密锁",
                                tint = if (isVaultUnlocked) LuoBiColors.AccentPine else LuoBiColors.InkSecondary,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = when {
                                    isVaultUnlocked -> "已解锁"
                                    hasVaultPassphrase -> "已上锁"
                                    else -> "私密锁"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isVaultUnlocked) LuoBiColors.AccentPine else LuoBiColors.InkSecondary,
                            )
                        }
                    }

                    // 「+ 新建」按钮
                    Surface(
                        modifier = Modifier.luobiPressFeedback {
                            haptic.confirm()
                            showCreateMenuSheet = true
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = LuoBiColors.AccentPine,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Add,
                                contentDescription = "新建资料",
                                tint = LuoBiColors.CardIvory,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "新建",
                                style = MaterialTheme.typography.labelLarge,
                                color = LuoBiColors.CardIvory,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }

            if (isEntireLibraryEmpty) {
                // 温和空状态页
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp),
                        color = LuoBiColors.CardIvory,
                        border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 22.dp, vertical = 26.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            LuoBiEmptyIllustration(
                                kind = EmptyIllustrationKind.RESOURCE_SHELF,
                                modifier = Modifier.size(86.dp),
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "书房资料架还是空的",
                                style = MaterialTheme.typography.titleLarge,
                                color = LuoBiColors.InkPrimary,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "可建立多级文件夹收纳讲义 PDF、Word 提纲，\n也可保存纯文字笔记、学习网址与私密密码卡。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = LuoBiColors.InkSecondary,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(modifier = Modifier.height(18.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(44.dp)
                                        .luobiPressFeedback {
                                            haptic.confirm()
                                            onOpenNote(null, null, null)
                                        },
                                    shape = RoundedCornerShape(13.dp),
                                    color = LuoBiColors.AccentPine,
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "写纯文字笔记",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = LuoBiColors.CardIvory,
                                        )
                                    }
                                }
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(44.dp)
                                        .luobiPressFeedback {
                                            haptic.confirm()
                                            showCreateMenuSheet = true
                                        },
                                    shape = RoundedCornerShape(13.dp),
                                    color = LuoBiColors.AccentPineSoft,
                                    border = BorderStroke(1.dp, LuoBiColors.AccentPine.copy(alpha = 0.35f)),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "导入 PDF / Word",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = LuoBiColors.AccentPine,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // 2. 关键词搜索框
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    placeholder = {
                        Text(
                            "搜索标题、文件夹或公开笔记",
                            style = MaterialTheme.typography.bodyMedium.copy(color = Color.Unspecified),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = null,
                            tint = LuoBiColors.InkMuted,
                            modifier = Modifier.size(19.dp),
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "清空搜索",
                                    tint = LuoBiColors.InkMuted,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    },
                    colors = luobiOutlinedTextFieldColors(containerColor = LuoBiColors.CardIvory),
                )

                // 3. 科目筛选胶囊条
                if (activeSubjects.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        item {
                            SubjectFilterPill(
                                label = "全部科目",
                                selected = selectedSubjectFilterId == null,
                                dotColor = null,
                                onClick = { selectedSubjectFilterId = null },
                            )
                        }
                        items(activeSubjects, key = { it.id }) { subj ->
                            val opt = subjectColorOptionOf(subj.colorId)
                            SubjectFilterPill(
                                label = subj.name,
                                selected = selectedSubjectFilterId == subj.id,
                                dotColor = opt.color,
                                onClick = {
                                    selectedSubjectFilterId =
                                        if (selectedSubjectFilterId == subj.id) null else subj.id
                                },
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // 4. 内容主体（搜索 / 科目筛选态 vs 多级目录浏览态）
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    if (isSearching || isFilteringBySubject) {
                        // 搜索或按科目筛选视图
                        if (isSearching && matchedFolders.isNotEmpty() && !isFilteringBySubject) {
                            item {
                                SectionHeaderLabel("匹配文件夹 (${matchedFolders.size})")
                            }
                            items(matchedFolders, key = { "sf_${it.id}" }) { folder ->
                                FolderCardRow(
                                    folder = folder,
                                    childCount = itemCountByFolder[folder.id] ?: 0,
                                    onOpen = {
                                        searchQuery = ""
                                        currentFolderId = folder.id
                                    },
                                    onRename = { renamingFolder = folder },
                                    onDelete = { deletingFolder = folder },
                                )
                            }
                        }

                        item {
                            val titleLabel = when {
                                isSearching && isFilteringBySubject -> "筛选结果 (${matchedItems.size})"
                                isSearching -> "匹配资料 (${matchedItems.size})"
                                else -> "${allSubjectsMap[selectedSubjectFilterId]?.name ?: "科目"} · 绑定资料 (${matchedItems.size})"
                            }
                            SectionHeaderLabel(titleLabel)
                        }

                        if (matchedItems.isEmpty()) {
                            item {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(16.dp),
                                    color = LuoBiColors.CardIvory,
                                    border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                                ) {
                                    Text(
                                        text = if (isSearching) {
                                            "未找到相关资料（私密资料正文不会参与关键词扫描）。"
                                        } else {
                                            "该科目下暂未绑定资料，可在新建或导入时绑定科目。"
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = LuoBiColors.InkMuted,
                                        modifier = Modifier.padding(18.dp),
                                    )
                                }
                            }
                        } else {
                            items(matchedItems, key = { "mi_${it.id}" }) { item ->
                                ResourceItemCard(
                                    item = item,
                                    subject = item.subjectId?.let { allSubjectsMap[it] },
                                    folderName = item.folderId?.let { folderMap[it]?.name },
                                    isVaultUnlocked = isVaultUnlocked,
                                    onClick = { openItem(item) },
                                    onOpenLink = { url ->
                                        haptic.confirm()
                                        if (!LocalResourceManager.openUrlInBrowser(context, url)) {
                                            scope.launch { snackbarHostState.showSnackbar("未找到可用浏览器") }
                                        }
                                    },
                                    onCopyLink = { url ->
                                        haptic.confirm()
                                        ClipboardHelper.copyText(context, "网址链接", url, isSensitive = false)
                                        scope.launch { snackbarHostState.showSnackbar("已复制链接") }
                                    },
                                    onTogglePin = {
                                        haptic.confirm()
                                        onTogglePin(item)
                                    },
                                    onDelete = { deletingItem = item },
                                )
                            }
                        }
                    } else {
                        // 正常多级目录浏览视图
                        // 仅根目录展示「置顶常用」（默认紧凑展示前 2 项，可折叠展开，确保下方文件夹首屏可见）与「最近打开」
                        if (currentFolderId == null) {
                            if (pinnedItems.isNotEmpty()) {
                                val displayedPinned = if (pinnedExpanded || pinnedItems.size <= 2) {
                                    pinnedItems
                                } else {
                                    pinnedItems.take(2)
                                }
                                item(key = "pinned_header") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .animateContentSize(LuoBiMotion.pageSpec(reduceMotion = reduceMotion)),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        SectionHeaderLabel("置顶常用 (${pinnedItems.size})")
                                        if (pinnedItems.size > 2) {
                                            Surface(
                                                modifier = Modifier.luobiPressFeedback {
                                                    haptic.confirm()
                                                    pinnedExpanded = !pinnedExpanded
                                                },
                                                shape = RoundedCornerShape(999.dp),
                                                color = LuoBiColors.SecondaryFill,
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Text(
                                                        text = if (pinnedExpanded) "收起" else "展开全部",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = LuoBiColors.AccentPine,
                                                        fontWeight = FontWeight.Medium,
                                                    )
                                                    Spacer(modifier = Modifier.width(2.dp))
                                                    Icon(
                                                        imageVector = if (pinnedExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                                        contentDescription = null,
                                                        tint = LuoBiColors.AccentPine,
                                                        modifier = Modifier.size(14.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                items(displayedPinned, key = { "pin_${it.id}" }) { item ->
                                    ResourceItemCard(
                                        item = item,
                                        subject = item.subjectId?.let { allSubjectsMap[it] },
                                        folderName = item.folderId?.let { folderMap[it]?.name },
                                        isVaultUnlocked = isVaultUnlocked,
                                        compact = true,
                                        onClick = { openItem(item) },
                                        onOpenLink = { url ->
                                            haptic.confirm()
                                            if (!LocalResourceManager.openUrlInBrowser(context, url)) {
                                                scope.launch { snackbarHostState.showSnackbar("未找到可用浏览器") }
                                            }
                                        },
                                        onCopyLink = { url ->
                                            haptic.confirm()
                                            ClipboardHelper.copyText(context, "网址链接", url, isSensitive = false)
                                            scope.launch { snackbarHostState.showSnackbar("已复制链接") }
                                        },
                                        onTogglePin = {
                                            haptic.confirm()
                                            onTogglePin(item)
                                        },
                                        onDelete = { deletingItem = item },
                                    )
                                }
                            }

                            if (recentItems.isNotEmpty()) {
                                item {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    SectionHeaderLabel("最近打开")
                                    Spacer(modifier = Modifier.height(6.dp))
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                        items(recentItems, key = { "rec_${it.id}" }) { item ->
                                            RecentResourceMiniCard(
                                                item = item,
                                                subject = item.subjectId?.let { allSubjectsMap[it] },
                                                onClick = { openItem(item) },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // 目录标题行（「建文件夹」独立安放于此行右侧）+ 独立全宽横向可滚动路径面包屑行（绝不裁切长路径）
                        item(key = "breadcrumb_section") {
                            val breadcrumbListState = rememberLazyListState()
                            LaunchedEffect(breadcrumbs.size, currentFolderId) {
                                val targetIdx = breadcrumbs.size // item 0 = 全部资料, items 1..size = breadcrumbs
                                if (targetIdx > 0) {
                                    breadcrumbListState.animateScrollToItem(targetIdx)
                                }
                            }

                            Spacer(modifier = Modifier.height(2.dp))
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    SectionHeaderLabel(
                                        if (currentFolderId == null) "目录与资料" else "当前目录路径",
                                    )
                                    Surface(
                                        modifier = Modifier.luobiPressFeedback {
                                            haptic.confirm()
                                            showCreateFolderDialog = true
                                        },
                                        shape = RoundedCornerShape(9.dp),
                                        color = LuoBiColors.CardIvory,
                                        border = BorderStroke(0.9.dp, LuoBiColors.DividerStroke),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.CreateNewFolder,
                                                contentDescription = "新建文件夹",
                                                tint = LuoBiColors.AccentPine,
                                                modifier = Modifier.size(14.dp),
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = "建文件夹",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = LuoBiColors.AccentPine,
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(6.dp))

                                // 独立全宽横向可滚动路径面包屑（无右侧按钮遮挡，完整显示每一级长文件夹名）
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(11.dp),
                                    color = LuoBiColors.CardIvory,
                                    border = BorderStroke(0.9.dp, LuoBiColors.DividerStroke),
                                ) {
                                    LazyRow(
                                        state = breadcrumbListState,
                                        modifier = Modifier.fillMaxWidth(),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        item(key = "bc_root") {
                                            Text(
                                                text = "全部资料",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = if (currentFolderId == null) LuoBiColors.InkPrimary else LuoBiColors.AccentPine,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                softWrap = false,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .luobiPressFeedback { currentFolderId = null }
                                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                                            )
                                        }
                                        items(breadcrumbs, key = { "bc_${it.id}" }) { bc ->
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(
                                                    imageVector = Icons.Outlined.ChevronRight,
                                                    contentDescription = null,
                                                    tint = LuoBiColors.InkMuted,
                                                    modifier = Modifier.size(15.dp),
                                                )
                                                val isCurrent = bc.id == currentFolderId
                                                Text(
                                                    text = bc.name,
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = if (isCurrent) LuoBiColors.InkPrimary else LuoBiColors.AccentPine,
                                                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(6.dp))
                                                        .luobiPressFeedback { currentFolderId = bc.id }
                                                        .padding(horizontal = 4.dp, vertical = 2.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // 子文件夹列表
                        items(childFoldersInCurrent, key = { "dir_${it.id}" }) { folder ->
                            FolderCardRow(
                                folder = folder,
                                childCount = itemCountByFolder[folder.id] ?: 0,
                                onOpen = {
                                    haptic.confirm()
                                    currentFolderId = folder.id
                                },
                                onRename = { renamingFolder = folder },
                                onDelete = { deletingFolder = folder },
                            )
                        }

                        // 当前目录的资料列表
                        items(itemsInCurrent, key = { "it_${it.id}" }) { item ->
                            ResourceItemCard(
                                item = item,
                                subject = item.subjectId?.let { allSubjectsMap[it] },
                                folderName = null,
                                isVaultUnlocked = isVaultUnlocked,
                                onClick = { openItem(item) },
                                onOpenLink = { url ->
                                    haptic.confirm()
                                    if (!LocalResourceManager.openUrlInBrowser(context, url)) {
                                        scope.launch { snackbarHostState.showSnackbar("未找到可用浏览器") }
                                    }
                                },
                                onCopyLink = { url ->
                                    haptic.confirm()
                                    ClipboardHelper.copyText(context, "网址链接", url, isSensitive = false)
                                    scope.launch { snackbarHostState.showSnackbar("已复制链接") }
                                },
                                onTogglePin = {
                                    haptic.confirm()
                                    onTogglePin(item)
                                },
                                onDelete = { deletingItem = item },
                            )
                        }

                        if (childFoldersInCurrent.isEmpty() && itemsInCurrent.isEmpty() && currentFolderId != null) {
                            item {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(16.dp),
                                    color = LuoBiColors.CardIvory,
                                    border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(22.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Text(
                                            text = "此文件夹暂为空",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = LuoBiColors.InkPrimary,
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "点右上角「+ 新建」可在此目录创建笔记、卡片或导入 PDF / Word。",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = LuoBiColors.InkMuted,
                                            textAlign = TextAlign.Center,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 暖纸风轻提示
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp, vertical = 12.dp),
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

    // 「+ 新建」动作面板：3 种轻模板 + 2 类文档导入 + 新建文件夹
    if (showCreateMenuSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showCreateMenuSheet = false },
            sheetState = sheetState,
            containerColor = LuoBiColors.PaperBackground,
            dragHandle = null,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .luobiSafeNavBarPadding()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
            ) {
                Text(
                    text = "新建或导入资料",
                    style = MaterialTheme.typography.titleLarge,
                    color = LuoBiColors.InkPrimary,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (currentFolderId != null) {
                        "将存入当前目录「${folderMap[currentFolderId]?.name ?: ""}」"
                    } else {
                        "所有资料与文档纯本地离线存储，可随 .zip 完整备份"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = LuoBiColors.InkSecondary,
                )
                Spacer(modifier = Modifier.height(14.dp))

                CreateActionRow(
                    icon = Icons.AutoMirrored.Outlined.NoteAdd,
                    iconTint = LuoBiColors.AccentPine,
                    title = "纯文字文档",
                    subtitle = "自动保存、字数统计、插入日期/分隔线、网址高亮、可选私密锁",
                    onClick = {
                        showCreateMenuSheet = false
                        onOpenNote(null, currentFolderId, selectedSubjectFilterId)
                    },
                )
                Spacer(modifier = Modifier.height(8.dp))
                CreateActionRow(
                    icon = Icons.Outlined.Link,
                    iconTint = Color(0xFF3E5673),
                    title = "网址收藏卡片",
                    subtitle = "结构化记录名称、网址与备注，列表一键打开或复制链接",
                    onClick = {
                        showCreateMenuSheet = false
                        onCreateOrEditLink(null, currentFolderId, selectedSubjectFilterId)
                    },
                )
                Spacer(modifier = Modifier.height(8.dp))
                CreateActionRow(
                    icon = Icons.Outlined.Key,
                    iconTint = LuoBiColors.StampVermilion,
                    title = "账号密码卡片（默认开启私密锁）",
                    subtitle = "AES-256-GCM 独立加密，密码遮挡防截屏，一键复制账号密码",
                    onClick = {
                        showCreateMenuSheet = false
                        onRequestVaultSetupOrUnlock {
                            // 账号密码卡片默认不绑具体科目，避免官方报名/公共平台账号误归入单科
                            onOpenSecretAccount(null, currentFolderId, null)
                        }
                    },
                )
                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = LuoBiColors.DividerStroke.copy(alpha = 0.7f))
                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .luobiPressFeedback {
                                showCreateMenuSheet = false
                                onImportPdf(currentFolderId, selectedSubjectFilterId)
                            },
                        shape = RoundedCornerShape(14.dp),
                        color = LuoBiColors.CardIvory,
                        border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Icon(
                                imageVector = Icons.Outlined.PictureAsPdf,
                                contentDescription = null,
                                tint = LuoBiColors.StampVermilion,
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text("导入 PDF", style = MaterialTheme.typography.titleSmall, color = LuoBiColors.InkPrimary)
                            Text("内置缩放阅览", style = MaterialTheme.typography.labelSmall, color = LuoBiColors.InkMuted)
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .luobiPressFeedback {
                                showCreateMenuSheet = false
                                onImportWord(currentFolderId, selectedSubjectFilterId)
                            },
                        shape = RoundedCornerShape(14.dp),
                        color = LuoBiColors.CardIvory,
                        border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Icon(
                                imageVector = Icons.Outlined.Description,
                                contentDescription = null,
                                tint = Color(0xFF3E5673),
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text("导入 Word", style = MaterialTheme.typography.titleSmall, color = LuoBiColors.InkPrimary)
                            Text(".docx 预览", style = MaterialTheme.typography.labelSmall, color = LuoBiColors.InkMuted)
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .luobiPressFeedback {
                                showCreateMenuSheet = false
                                showCreateFolderDialog = true
                            },
                        shape = RoundedCornerShape(14.dp),
                        color = LuoBiColors.CardIvory,
                        border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Icon(
                                imageVector = Icons.Outlined.CreateNewFolder,
                                contentDescription = null,
                                tint = LuoBiColors.AccentPine,
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text("新建文件夹", style = MaterialTheme.typography.titleSmall, color = LuoBiColors.InkPrimary)
                            Text("多级分类目录", style = MaterialTheme.typography.labelSmall, color = LuoBiColors.InkMuted)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }

    if (showCreateFolderDialog) {
        FolderNameDialog(
            title = "新建分类文件夹",
            initialName = "",
            confirmLabel = "创建",
            onDismiss = { showCreateFolderDialog = false },
            onConfirm = { name ->
                onCreateFolder(currentFolderId, name)
                showCreateFolderDialog = false
            },
        )
    }

    renamingFolder?.let { target ->
        FolderNameDialog(
            title = "重命名文件夹",
            initialName = target.name,
            confirmLabel = "保存",
            onDismiss = { renamingFolder = null },
            onConfirm = { newName ->
                onRenameFolder(target, newName)
                renamingFolder = null
            },
        )
    }

    deletingFolder?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingFolder = null },
            containerColor = LuoBiColors.CardIvory,
            title = { Text("删除文件夹「${target.name}」？", color = LuoBiColors.InkPrimary) },
            text = {
                Text(
                    "文件夹内的子文件夹与资料不会被删除，将自动移至上一级目录。",
                    color = LuoBiColors.InkSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (currentFolderId == target.id) currentFolderId = target.parentId
                        onDeleteFolder(target)
                        deletingFolder = null
                    },
                ) {
                    Text("确认删除", color = LuoBiColors.StampVermilion, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingFolder = null }) {
                    Text("取消", color = LuoBiColors.InkSecondary)
                }
            },
        )
    }

    deletingItem?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingItem = null },
            containerColor = LuoBiColors.CardIvory,
            title = { Text("删除资料「${target.title}」？", color = LuoBiColors.InkPrimary) },
            text = {
                Text(
                    "删除后不可恢复，若是已导入的本地文档也会同步清理副本。",
                    color = LuoBiColors.InkSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteItem(target)
                        deletingItem = null
                    },
                ) {
                    Text("确认删除", color = LuoBiColors.StampVermilion, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingItem = null }) {
                    Text("取消", color = LuoBiColors.InkSecondary)
                }
            },
        )
    }
}

@Composable
private fun SectionHeaderLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = LuoBiColors.InkSecondary,
        fontWeight = FontWeight.Medium,
    )
}

@Composable
private fun SubjectFilterPill(
    label: String,
    selected: Boolean,
    dotColor: Color?,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier.luobiPressFeedback(onClick = onClick),
        shape = RoundedCornerShape(999.dp),
        color = if (selected) LuoBiColors.AccentPine else LuoBiColors.CardIvory,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) LuoBiColors.AccentPine else LuoBiColors.DividerStroke,
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (dotColor != null) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (selected) LuoBiColors.CardIvory else dotColor),
                )
                Spacer(modifier = Modifier.width(5.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) LuoBiColors.CardIvory else LuoBiColors.InkSecondary,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
        }
    }
}

@Composable
private fun FolderCardRow(
    folder: ResourceFolderEntity,
    childCount: Int,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .luobiPressFeedback(onClick = onOpen),
        shape = RoundedCornerShape(16.dp),
        color = LuoBiColors.CardIvory,
        border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 11.dp, bottom = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(LuoBiColors.AccentPineSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Folder,
                    contentDescription = null,
                    tint = LuoBiColors.AccentPine,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(modifier = Modifier.width(11.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = folder.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = LuoBiColors.InkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (childCount > 0) "$childCount 项" else "空文件夹",
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = LuoBiColors.InkMuted,
                )
            }
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.MoreVert,
                        contentDescription = "文件夹菜单",
                        tint = LuoBiColors.InkMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = LuoBiColors.CardIvory,
                ) {
                    DropdownMenuItem(
                        text = { Text("重命名", color = LuoBiColors.InkPrimary) },
                        leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        onClick = {
                            menuExpanded = false
                            onRename()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("删除文件夹", color = LuoBiColors.StampVermilion) },
                        leadingIcon = {
                            Icon(
                                Icons.Outlined.DeleteOutline,
                                contentDescription = null,
                                tint = LuoBiColors.StampVermilion,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        },
                    )
                }
            }
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = LuoBiColors.InkMuted,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
        }
    }
}

@Composable
private fun RecentResourceMiniCard(
    item: ResourceItemEntity,
    subject: SubjectEntity?,
    onClick: () -> Unit,
) {
    val (icon, tint, bg) = resourceVisualSpec(item)
    Surface(
        modifier = Modifier
            .width(156.dp)
            .luobiPressFeedback(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = LuoBiColors.CardIvory,
        border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
    ) {
        Column(modifier = Modifier.padding(11.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(bg),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(15.dp),
                    )
                }
                if (item.isLocked) {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = "私密",
                        tint = LuoBiColors.StampVermilion,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(7.dp))
            Text(
                text = item.title,
                style = MaterialTheme.typography.labelLarge,
                color = LuoBiColors.InkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = if (item.isLocked) {
                    "私密内容，验证后查看"
                } else {
                    subject?.name ?: resourceTypeLabel(item.type)
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (item.isLocked) LuoBiColors.StampVermilion else LuoBiColors.InkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun ResourceItemCard(
    item: ResourceItemEntity,
    subject: SubjectEntity?,
    folderName: String?,
    isVaultUnlocked: Boolean,
    compact: Boolean = false,
    onClick: () -> Unit,
    onOpenLink: (String) -> Unit,
    onCopyLink: (String) -> Unit,
    onTogglePin: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
) {
    val (icon, tint, bg) = resourceVisualSpec(item)
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .luobiPressFeedback(onClick = onClick),
        shape = RoundedCornerShape(if (compact) 14.dp else 16.dp),
        color = LuoBiColors.CardIvory,
        border = BorderStroke(
            width = 1.dp,
            color = if (item.isLocked) LuoBiColors.StampVermilion.copy(alpha = 0.28f) else LuoBiColors.DividerStroke,
        ),
    ) {
        Column(
            modifier = Modifier.padding(
                start = 14.dp,
                end = 10.dp,
                top = if (compact) 9.dp else 12.dp,
                bottom = if (compact) 9.dp else 12.dp,
            ),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(if (compact) 32.dp else 36.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(bg),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(if (compact) 17.dp else 19.dp),
                    )
                }

                Spacer(modifier = Modifier.width(11.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = item.title,
                            style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                            color = LuoBiColors.InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (item.isPinned) {
                            Spacer(modifier = Modifier.width(5.dp))
                            Icon(
                                imageVector = Icons.Filled.PushPin,
                                contentDescription = "已置顶",
                                tint = LuoBiColors.AccentPine,
                                modifier = Modifier
                                    .size(14.dp)
                                    .rotate(45f),
                            )
                        }
                        if (item.isLocked) {
                            Spacer(modifier = Modifier.width(5.dp))
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = LuoBiColors.StampVermilionSoft,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = if (isVaultUnlocked) Icons.Outlined.LockOpen else Icons.Outlined.Lock,
                                        contentDescription = null,
                                        tint = LuoBiColors.StampVermilion,
                                        modifier = Modifier.size(11.dp),
                                    )
                                    Spacer(modifier = Modifier.width(2.dp))
                                    Text(
                                        text = "私密",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LuoBiColors.StampVermilion,
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(if (compact) 2.dp else 3.dp))

                    // 严格防泄露：列表页绝不展示任何加锁私密项正文，同时 remember 缓存正则摘要避免滑动重复计算
                    val subtitleText = remember(
                        item.id,
                        item.type,
                        item.isLocked,
                        item.fileSizeBytes,
                        item.localRelativePath,
                        item.url,
                        item.content,
                    ) {
                        when {
                            item.isLocked -> "私密内容，验证后查看"
                            item.type == ResourceTypes.PDF -> {
                                val sizeStr = if (item.fileSizeBytes > 0) " · ${LocalResourceManager.formatFileSize(item.fileSizeBytes)}" else ""
                                "PDF 文档$sizeStr"
                            }
                            item.type == ResourceTypes.WORD -> {
                                val ext = if (item.localRelativePath.lowercase().endsWith(".doc")) "Word (.doc)" else "Word (.docx)"
                                val sizeStr = if (item.fileSizeBytes > 0) " · ${LocalResourceManager.formatFileSize(item.fileSizeBytes)}" else ""
                                "$ext$sizeStr"
                            }
                            item.type == ResourceTypes.LINK -> {
                                val host = LocalResourceManager.extractHostDisplay(item.url)
                                val cleanNote = sanitizeResourcePreviewSnippet(item.content)
                                if (cleanNote.isNotBlank()) "$host · $cleanNote" else host
                            }
                            else -> sanitizeResourcePreviewSnippet(item.content).ifBlank { "空白纯文字文档" }
                        }
                    }
                    Text(
                        text = subtitleText,
                        style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodyMedium,
                        color = if (item.isLocked) LuoBiColors.StampVermilion.copy(alpha = 0.85f) else LuoBiColors.InkSecondary,
                        maxLines = if (compact) 1 else 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Spacer(modifier = Modifier.height(if (compact) 4.dp else 6.dp))

                    // 元数据行：绑定科目 + 所属目录 + 时间（全部单行紧凑防换行）
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        subject?.let { subj ->
                            val opt = subjectColorOptionOf(subj.colorId)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f, fill = false),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(opt.color),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = subj.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LuoBiColors.InkMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (!folderName.isNullOrBlank()) {
                            Text(
                                text = "· $folderName",
                                style = MaterialTheme.typography.labelSmall,
                                color = LuoBiColors.InkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                        val ts = item.updatedAtMillis.takeIf { it > 0L } ?: item.createdAtMillis
                        if (ts > 0L) {
                            Text(
                                text = formatDateTimeShort(ts),
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = LuoBiColors.InkMuted,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }

                if (onTogglePin != null || onDelete != null) {
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.size(30.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.MoreVert,
                                contentDescription = "更多",
                                tint = LuoBiColors.InkMuted,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                            containerColor = LuoBiColors.CardIvory,
                        ) {
                            onTogglePin?.let { pinCb ->
                                DropdownMenuItem(
                                    text = { Text(if (item.isPinned) "取消置顶" else "置顶到常用", color = LuoBiColors.InkPrimary) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (item.isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                                            contentDescription = null,
                                            modifier = Modifier
                                                .size(17.dp)
                                                .rotate(45f),
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        pinCb()
                                    },
                                )
                            }
                            onDelete?.let { delCb ->
                                DropdownMenuItem(
                                    text = { Text("删除资料", color = LuoBiColors.StampVermilion) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Outlined.DeleteOutline,
                                            contentDescription = null,
                                            tint = LuoBiColors.StampVermilion,
                                            modifier = Modifier.size(17.dp),
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        delCb()
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // 网址收藏卡片：直接带「打开」与「复制链接」快捷按钮
            if (item.type == ResourceTypes.LINK && item.url.isNotBlank()) {
                Spacer(modifier = Modifier.height(if (compact) 7.dp else 9.dp))
                Row(
                    modifier = Modifier.padding(start = if (compact) 43.dp else 47.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        modifier = Modifier.luobiPressFeedback { onOpenLink(item.url) },
                        shape = RoundedCornerShape(9.dp),
                        color = LuoBiColors.AccentPineSoft,
                        border = BorderStroke(0.8.dp, LuoBiColors.AccentPine.copy(alpha = 0.4f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.OpenInBrowser,
                                contentDescription = null,
                                tint = LuoBiColors.AccentPine,
                                modifier = Modifier.size(13.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "打开",
                                style = MaterialTheme.typography.labelSmall,
                                color = LuoBiColors.AccentPine,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }

                    Surface(
                        modifier = Modifier.luobiPressFeedback { onCopyLink(item.url) },
                        shape = RoundedCornerShape(9.dp),
                        color = LuoBiColors.SecondaryFill,
                        border = BorderStroke(0.8.dp, LuoBiColors.DividerStroke),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = null,
                                tint = LuoBiColors.InkSecondary,
                                modifier = Modifier.size(13.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "复制链接",
                                style = MaterialTheme.typography.labelSmall,
                                color = LuoBiColors.InkSecondary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CreateActionRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .luobiPressFeedback(onClick = onClick),
        shape = RoundedCornerShape(15.dp),
        color = LuoBiColors.CardIvory,
        border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(iconTint.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = LuoBiColors.InkPrimary,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = LuoBiColors.InkSecondary,
                )
            }
        }
    }
}

@Composable
private fun FolderNameDialog(
    title: String,
    initialName: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LuoBiColors.CardIvory,
        title = { Text(title, color = LuoBiColors.InkPrimary) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("文件夹名称") },
                singleLine = true,
                colors = luobiOutlinedTextFieldColors(),
            )
        },
        confirmButton = {
            TextButton(
                enabled = name.trim().isNotEmpty(),
                onClick = { onConfirm(name.trim()) },
            ) {
                Text(confirmLabel, color = LuoBiColors.AccentPine, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = LuoBiColors.InkSecondary)
            }
        },
    )
}

@Composable
private fun ResourcesTabActiveEffects(
    isTabActiveProvider: () -> Boolean,
    externalToastMessage: String?,
    snackbarHostState: SnackbarHostState,
    onConsumeExternalToast: () -> Unit,
    canHandleBack: Boolean,
    onHandleBack: () -> Unit,
) {
    val isTabActive by remember { derivedStateOf { isTabActiveProvider() } }
    if (externalToastMessage != null && isTabActive) {
        LaunchedEffect(externalToastMessage, isTabActive) {
            snackbarHostState.showSnackbar(externalToastMessage)
            onConsumeExternalToast()
        }
    }
    BackHandler(enabled = isTabActive && canHandleBack, onBack = onHandleBack)
}

fun resourceVisualSpec(item: ResourceItemEntity): Triple<ImageVector, Color, Color> {
    return when (item.type) {
        ResourceTypes.PDF -> Triple(Icons.Outlined.PictureAsPdf, LuoBiColors.StampVermilion, LuoBiColors.StampVermilionSoft)
        ResourceTypes.WORD -> Triple(Icons.Outlined.Description, Color(0xFF3E5673), Color(0xFFE6ECF2))
        ResourceTypes.LINK -> Triple(Icons.Outlined.Link, Color(0xFF4F785B), Color(0xFFE7F0E9))
        ResourceTypes.SECRET_ACCOUNT -> Triple(Icons.Outlined.Key, LuoBiColors.StampVermilion, LuoBiColors.StampVermilionSoft)
        else -> Triple(Icons.AutoMirrored.Outlined.NoteAdd, LuoBiColors.AccentPine, LuoBiColors.AccentPineSoft)
    }
}

fun resourceTypeLabel(type: String): String = when (type) {
    ResourceTypes.PDF -> "PDF 文档"
    ResourceTypes.WORD -> "Word 文档"
    ResourceTypes.LINK -> "网址收藏"
    ResourceTypes.SECRET_ACCOUNT -> "账号密码"
    else -> "纯文字文档"
}
