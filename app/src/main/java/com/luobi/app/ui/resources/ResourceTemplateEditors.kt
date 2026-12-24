package com.luobi.app.ui.resources

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.HorizontalRule
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luobi.app.data.local.ImportedResourceFile
import com.luobi.app.data.local.LocalResourceManager
import com.luobi.app.data.local.ResourceFolderEntity
import com.luobi.app.data.local.ResourceItemEntity
import com.luobi.app.data.local.SubjectEntity
import com.luobi.app.security.ClipboardHelper
import com.luobi.app.security.SecretAccountPayload
import com.luobi.app.security.SecureScreenEffect
import com.luobi.app.ui.components.formatTimeHm
import com.luobi.app.ui.components.subjectColorOptionOf
import com.luobi.app.ui.motion.LuoBiMotion
import com.luobi.app.ui.motion.luobiPressFeedback
import com.luobi.app.ui.motion.rememberLuoBiHaptic
import com.luobi.app.ui.motion.rememberReduceMotion
import com.luobi.app.ui.theme.LuoBiColors
import com.luobi.app.ui.theme.tabular
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate

private val URL_REGEX = Regex("""(?i)\b((?:https?://|www\.)[^\s<>()\[\]{}"'，。；！？、]+)""")

fun extractDetectedUrls(text: String): List<String> {
    return URL_REGEX.findAll(text).map { it.value }.distinct().toList()
}

/**
 * 纯文字文档全屏页面：
 * - 支持标题、正文、自动保存、字数统计、一键插入当前日期、一键插入分隔线
 * - 正文中的 http:// / https:// / www. 网址自动识别高亮可点击呼起浏览器，保留正常复制
 * - 支持手动开启/关闭「私密锁」；已加锁文档动态开启 FLAG_SECURE 防截屏
 */
@Composable
fun NoteResourceScreen(
    existingItem: ResourceItemEntity?,
    initialPlainBody: String,
    initialFolderId: Long?,
    initialSubjectId: Long?,
    folders: List<ResourceFolderEntity>,
    activeSubjects: List<SubjectEntity>,
    isVaultUnlocked: Boolean,
    hapticsEnabled: Boolean,
    onRequestVaultUnlock: (onUnlocked: () -> Unit) -> Unit,
    onBack: () -> Unit,
    onSave: suspend (
        currentItem: ResourceItemEntity?,
        title: String,
        plainBody: String,
        folderId: Long?,
        subjectId: Long?,
        isPinned: Boolean,
        isLocked: Boolean,
    ) -> ResourceItemEntity?,
    onDelete: (ResourceItemEntity) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = rememberLuoBiHaptic(enabled = hapticsEnabled)
    val reduceMotion = rememberReduceMotion()
    val snackbarHostState = remember { SnackbarHostState() }

    var savedItem by remember(existingItem?.id) { mutableStateOf(existingItem) }
    var title by remember(existingItem?.id) { mutableStateOf(existingItem?.title ?: "") }
    var body by remember(existingItem?.id) { mutableStateOf(initialPlainBody) }
    var folderId by remember(existingItem?.id) { mutableStateOf(existingItem?.folderId ?: initialFolderId) }
    var subjectId by remember(existingItem?.id) { mutableStateOf(existingItem?.subjectId ?: initialSubjectId) }
    var isPinned by remember(existingItem?.id) { mutableStateOf(existingItem?.isPinned ?: false) }
    var isLocked by remember(existingItem?.id) { mutableStateOf(existingItem?.isLocked ?: false) }

    // 已有非空文档默认进入「阅览态」（网址自动高亮直接可点+长按可复制）；新建文档直接进入「编辑态」
    var isEditing by remember(existingItem?.id) { mutableStateOf(existingItem == null) }
    var isDirty by remember(existingItem?.id) { mutableStateOf(false) }
    var lastSavedMillis by remember(existingItem?.id) {
        mutableStateOf(existingItem?.updatedAtMillis ?: existingItem?.createdAtMillis ?: 0L)
    }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    // 动态防截屏：加锁私密纯文字文档开启 FLAG_SECURE，退出后自动关闭
    SecureScreenEffect(enabled = isLocked)

    // 如果后台切回触发自动上锁且本页是加锁文档，立即安全退出
    LaunchedEffect(isLocked, isVaultUnlocked) {
        if (isLocked && !isVaultUnlocked) {
            onBack()
        }
    }

    suspend fun performSave(forceEvenIfEmpty: Boolean = false) {
        if (!forceEvenIfEmpty && title.isBlank() && body.isBlank() && savedItem == null) return
        val updated = onSave(
            savedItem,
            title.ifBlank { "无标题笔记" },
            body,
            folderId,
            subjectId,
            isPinned,
            isLocked,
        )
        if (updated != null) {
            savedItem = updated
            lastSavedMillis = System.currentTimeMillis()
            isDirty = false
        }
    }

    // 700ms 防抖自动保存
    LaunchedEffect(title, body, folderId, subjectId, isPinned, isLocked, isDirty) {
        if (isDirty) {
            delay(700L)
            performSave()
        }
    }

    // 系统返回键优先刷盘未保存修改再退出，杜绝最后 700ms 输入丢失
    BackHandler {
        scope.launch {
            if (isDirty) performSave()
            onBack()
        }
    }

    // 切后台（ON_PAUSE）前立即刷盘未保存内容，防止后台自动上锁前丢字
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE && isDirty) {
                scope.launch { performSave() }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val wordCount = remember(body) { body.count { !it.isWhitespace() } }
    val detectedUrls = remember(body) { extractDetectedUrls(body) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LuoBiColors.PaperBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 顶部栏
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            scope.launch {
                                if (isDirty) performSave()
                                onBack()
                            }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回",
                            tint = LuoBiColors.InkPrimary,
                        )
                    }
                    Column {
                        Text(
                            text = if (isLocked) "私密纯文字文档" else "纯文字文档",
                            style = MaterialTheme.typography.titleMedium,
                            color = LuoBiColors.InkPrimary,
                        )
                        val statusText = when {
                            isDirty -> "自动保存中…"
                            lastSavedMillis > 0L -> "已自动保存 ${formatTimeHm(lastSavedMillis)}"
                            else -> "输入内容后自动保存"
                        }
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = if (isDirty) LuoBiColors.InkMuted else LuoBiColors.AccentPine,
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    // 置顶切换（清晰的 45° 斜向图钉）
                    IconButton(
                        onClick = {
                            haptic.confirm()
                            isPinned = !isPinned
                            isDirty = true
                        },
                    ) {
                        Icon(
                            imageVector = if (isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                            contentDescription = if (isPinned) "取消置顶" else "置顶",
                            tint = if (isPinned) LuoBiColors.AccentPine else LuoBiColors.InkMuted,
                            modifier = Modifier
                                .size(20.dp)
                                .rotate(45f),
                        )
                    }
                    // 私密锁切换
                    Surface(
                        modifier = Modifier.luobiPressFeedback {
                            haptic.confirm()
                            if (!isLocked) {
                                onRequestVaultUnlock {
                                    isLocked = true
                                    isDirty = true
                                    scope.launch {
                                        performSave(forceEvenIfEmpty = true)
                                        snackbarHostState.showSnackbar("已开启私密锁并加密保存")
                                    }
                                }
                            } else {
                                isLocked = false
                                isDirty = true
                                scope.launch {
                                    performSave(forceEvenIfEmpty = true)
                                    snackbarHostState.showSnackbar("已关闭私密锁")
                                }
                            }
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = if (isLocked) LuoBiColors.StampVermilionSoft else LuoBiColors.SecondaryFill,
                        border = BorderStroke(
                            1.dp,
                            if (isLocked) LuoBiColors.StampVermilion.copy(alpha = 0.45f) else LuoBiColors.DividerStroke,
                        ),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (isLocked) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                                contentDescription = "私密锁",
                                tint = if (isLocked) LuoBiColors.StampVermilion else LuoBiColors.InkSecondary,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = if (isLocked) "私密中" else "加锁",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isLocked) LuoBiColors.StampVermilion else LuoBiColors.InkSecondary,
                            )
                        }
                    }

                    // 阅览 / 编辑模式切换
                    Surface(
                        modifier = Modifier.luobiPressFeedback {
                            haptic.confirm()
                            if (isEditing && isDirty) {
                                scope.launch { performSave() }
                            }
                            isEditing = !isEditing
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = if (isEditing) LuoBiColors.AccentPine else LuoBiColors.AccentPineSoft,
                    ) {
                        Text(
                            text = if (isEditing) "完成" else "编辑",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isEditing) LuoBiColors.CardIvory else LuoBiColors.AccentPine,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                        )
                    }
                }
            }

            HorizontalDivider(color = LuoBiColors.DividerStroke.copy(alpha = 0.7f))

            // 正文主体（滚动区）
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 14.dp),
            ) {
                // 阅览态收折为一行紧凑标签（如「高数讲义与错题 · 高等数学」），编辑态再展开完整选择器
                AnimatedContent(
                    targetState = isEditing,
                    transitionSpec = {
                        fadeIn(LuoBiMotion.pageSpec(reduceMotion = reduceMotion)) togetherWith
                            fadeOut(LuoBiMotion.pageSpec(reduceMotion = reduceMotion))
                    },
                    label = "note_meta_mode",
                ) { editingMode ->
                    if (editingMode) {
                        ResourceMetaPickersRow(
                            folders = folders,
                            activeSubjects = activeSubjects,
                            selectedFolderId = folderId,
                            selectedSubjectId = subjectId,
                            onSelectFolder = {
                                folderId = it
                                isDirty = true
                            },
                            onSelectSubject = {
                                subjectId = it
                                isDirty = true
                            },
                        )
                    } else {
                        val folderLabel = folders.firstOrNull { it.id == folderId }?.name ?: "根目录"
                        val boundSubject = activeSubjects.firstOrNull { it.id == subjectId }
                        Surface(
                            modifier = Modifier.luobiPressFeedback {
                                haptic.confirm()
                                isEditing = true
                            },
                            shape = RoundedCornerShape(999.dp),
                            color = LuoBiColors.CardIvory,
                            border = BorderStroke(0.9.dp, LuoBiColors.DividerStroke),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Folder,
                                    contentDescription = null,
                                    tint = LuoBiColors.InkMuted,
                                    modifier = Modifier.size(13.dp),
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = folderLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LuoBiColors.InkSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (boundSubject != null) {
                                    val opt = subjectColorOptionOf(boundSubject.colorId)
                                    Text(
                                        text = " · ",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LuoBiColors.InkMuted,
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(opt.color),
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = boundSubject.name,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LuoBiColors.InkPrimary,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (isEditing) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = {
                            title = it
                            isDirty = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("输入文档标题…") },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = LuoBiColors.AccentPine,
                            unfocusedBorderColor = LuoBiColors.DividerStroke,
                            focusedContainerColor = LuoBiColors.CardIvory,
                            unfocusedContainerColor = LuoBiColors.CardIvory,
                        ),
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = body,
                        onValueChange = {
                            body = it
                            isDirty = true
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(340.dp),
                        placeholder = {
                            Text("在这里记录讲义摘录、解题思路或参考网址（含 http:// / https:// / www. 会自动识别高亮可点击）…")
                        },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(lineHeight = 25.sp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = LuoBiColors.AccentPine,
                            unfocusedBorderColor = LuoBiColors.DividerStroke,
                            focusedContainerColor = LuoBiColors.CardIvory,
                            unfocusedContainerColor = LuoBiColors.CardIvory,
                        ),
                    )

                    // 编辑态中自动识别的网址快捷打开条
                    if (detectedUrls.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = LuoBiColors.CardIvory,
                            border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = "已识别正文中的网址（点此直达浏览器，点「完成」可在正文内直接点击高亮链接）",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LuoBiColors.InkSecondary,
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(detectedUrls) { url ->
                                        Surface(
                                            modifier = Modifier.luobiPressFeedback {
                                                haptic.confirm()
                                                if (!LocalResourceManager.openUrlInBrowser(context, url)) {
                                                    scope.launch { snackbarHostState.showSnackbar("未找到可用浏览器") }
                                                }
                                            },
                                            shape = RoundedCornerShape(999.dp),
                                            color = LuoBiColors.AccentPineSoft,
                                            border = BorderStroke(1.dp, LuoBiColors.AccentPine.copy(alpha = 0.35f)),
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.OpenInBrowser,
                                                    contentDescription = null,
                                                    tint = LuoBiColors.AccentPine,
                                                    modifier = Modifier.size(14.dp),
                                                )
                                                Spacer(modifier = Modifier.width(5.dp))
                                                Text(
                                                    text = LocalResourceManager.extractHostDisplay(url),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = LuoBiColors.AccentPine,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // 阅览态：支持长按自由复制（SelectionContainer）+ 正文网址自动高亮点击呼起浏览器
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = LuoBiColors.CardIvory,
                        border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                    ) {
                        SelectionContainer {
                            Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 18.dp)) {
                                Text(
                                    text = title.ifBlank { "无标题笔记" },
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = LuoBiColors.InkPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                HorizontalDivider(color = LuoBiColors.DividerStroke.copy(alpha = 0.6f))
                                Spacer(modifier = Modifier.height(12.dp))

                                val linkedAnnotated = remember(body) {
                                    buildAnnotatedString {
                                        append(body.ifBlank { "（空白文档，点右上角「编辑」开始书写）" })
                                        URL_REGEX.findAll(body).forEach { match ->
                                            val rawUrl = match.value
                                            addLink(
                                                clickable = LinkAnnotation.Clickable(
                                                    tag = "URL",
                                                    styles = TextLinkStyles(
                                                        style = SpanStyle(
                                                            color = LuoBiColors.AccentPine,
                                                            textDecoration = TextDecoration.Underline,
                                                            fontWeight = FontWeight.Medium,
                                                        ),
                                                    ),
                                                    linkInteractionListener = {
                                                        haptic.confirm()
                                                        if (!LocalResourceManager.openUrlInBrowser(context, rawUrl)) {
                                                            scope.launch {
                                                                snackbarHostState.showSnackbar("未能打开链接")
                                                            }
                                                        }
                                                    },
                                                ),
                                                start = match.range.first,
                                                end = match.range.last + 1,
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = linkedAnnotated,
                                    style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 26.sp),
                                    color = LuoBiColors.InkPrimary,
                                )
                            }
                        }
                    }
                }

                // 底部防误触删除按钮（仅已有文档）
                if (savedItem != null) {
                    Spacer(modifier = Modifier.height(20.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Start,
                    ) {
                        TextButton(onClick = { showDeleteConfirm = true }) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = null,
                                tint = LuoBiColors.StampVermilion,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "删除此文档",
                                style = MaterialTheme.typography.labelMedium,
                                color = LuoBiColors.StampVermilion,
                            )
                        }
                    }
                }
            }

            // 底部工具栏：字数统计 + 一键插入日期 + 一键插入分隔线 + 一键复制全文（预留充足触控热区避免贴近手势条）
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = LuoBiColors.CardIvory,
                border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "$wordCount 字",
                        style = MaterialTheme.typography.labelMedium.tabular(),
                        color = LuoBiColors.InkSecondary,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (isEditing) {
                            NoteToolbarChip(
                                icon = Icons.Outlined.CalendarToday,
                                label = "插日期",
                                onClick = {
                                    haptic.confirm()
                                    val today = LocalDate.now()
                                    val dateStr = "${today.year}年${today.monthValue}月${today.dayOfMonth}日"
                                    body = if (body.isEmpty() || body.endsWith("\n")) {
                                        "$body$dateStr\n"
                                    } else {
                                        "$body\n$dateStr\n"
                                    }
                                    isDirty = true
                                },
                            )
                            NoteToolbarChip(
                                icon = Icons.Outlined.HorizontalRule,
                                label = "分隔线",
                                onClick = {
                                    haptic.confirm()
                                    body = if (body.isEmpty() || body.endsWith("\n")) {
                                        "${body}──────────\n"
                                    } else {
                                        "$body\n──────────\n"
                                    }
                                    isDirty = true
                                },
                            )
                        }
                        NoteToolbarChip(
                            icon = Icons.Outlined.ContentCopy,
                            label = "复制全文",
                            onClick = {
                                haptic.confirm()
                                val textToCopy = buildString {
                                    if (title.isNotBlank()) appendLine(title.trim())
                                    append(body)
                                }.trim()
                                ClipboardHelper.copyText(
                                    context = context,
                                    label = "落笔笔记",
                                    text = textToCopy,
                                    isSensitive = isLocked,
                                )
                                scope.launch {
                                    snackbarHostState.showSnackbar("已复制文档内容")
                                }
                            },
                        )
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 58.dp, start = 16.dp, end = 16.dp),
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

    if (showDeleteConfirm && savedItem != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = LuoBiColors.CardIvory,
            title = { Text("删除这份纯文字文档？", color = LuoBiColors.InkPrimary) },
            text = { Text("删除后将无法直接恢复，确认继续吗？", color = LuoBiColors.InkSecondary) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete(savedItem!!)
                        onBack()
                    },
                ) {
                    Text("确认删除", color = LuoBiColors.StampVermilion, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("取消", color = LuoBiColors.InkSecondary)
                }
            },
        )
    }
}

@Composable
private fun NoteToolbarChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .heightIn(min = 38.dp)
            .luobiPressFeedback(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = LuoBiColors.SecondaryFill,
        border = BorderStroke(0.8.dp, LuoBiColors.DividerStroke),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = LuoBiColors.AccentPine,
                modifier = Modifier.size(14.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = LuoBiColors.InkPrimary,
            )
        }
    }
}

/**
 * 网址收藏卡片新建 / 编辑抽屉。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LinkCardEditorSheet(
    editingItem: ResourceItemEntity?,
    initialFolderId: Long?,
    initialSubjectId: Long?,
    folders: List<ResourceFolderEntity>,
    activeSubjects: List<SubjectEntity>,
    hapticsEnabled: Boolean,
    onDismiss: () -> Unit,
    onSave: (
        existing: ResourceItemEntity?,
        title: String,
        url: String,
        note: String,
        folderId: Long?,
        subjectId: Long?,
        isPinned: Boolean,
    ) -> Unit,
    onDelete: ((ResourceItemEntity) -> Unit)? = null,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptic = rememberLuoBiHaptic(enabled = hapticsEnabled)

    var title by remember(editingItem?.id) { mutableStateOf(editingItem?.title ?: "") }
    var url by remember(editingItem?.id) { mutableStateOf(editingItem?.url ?: "") }
    var note by remember(editingItem?.id) { mutableStateOf(editingItem?.content ?: "") }
    var folderId by remember(editingItem?.id) { mutableStateOf(editingItem?.folderId ?: initialFolderId) }
    var subjectId by remember(editingItem?.id) { mutableStateOf(editingItem?.subjectId ?: initialSubjectId) }
    var isPinned by remember(editingItem?.id) { mutableStateOf(editingItem?.isPinned ?: false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = LuoBiColors.PaperBackground,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.Link,
                        contentDescription = null,
                        tint = LuoBiColors.AccentPine,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (editingItem == null) "新建网址收藏卡片" else "编辑网址收藏",
                        style = MaterialTheme.typography.titleLarge,
                        color = LuoBiColors.InkPrimary,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "关闭", tint = LuoBiColors.InkSecondary)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("网站名称") },
                placeholder = { Text("如：研招网 / B站高数强化课") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = LuoBiColors.AccentPine,
                    unfocusedBorderColor = LuoBiColors.DividerStroke,
                    focusedContainerColor = LuoBiColors.CardIvory,
                    unfocusedContainerColor = LuoBiColors.CardIvory,
                ),
            )

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("网址（https:// 或 www.）") },
                placeholder = { Text("https://yz.chsi.com.cn") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = LuoBiColors.AccentPine,
                    unfocusedBorderColor = LuoBiColors.DividerStroke,
                    focusedContainerColor = LuoBiColors.CardIvory,
                    unfocusedContainerColor = LuoBiColors.CardIvory,
                ),
            )

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("简短备注（可选）") },
                placeholder = { Text("用途说明、章节进度或下载入口提示…") },
                minLines = 2,
                maxLines = 4,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = LuoBiColors.AccentPine,
                    unfocusedBorderColor = LuoBiColors.DividerStroke,
                    focusedContainerColor = LuoBiColors.CardIvory,
                    unfocusedContainerColor = LuoBiColors.CardIvory,
                ),
            )

            Spacer(modifier = Modifier.height(12.dp))

            ResourceMetaPickersRow(
                folders = folders,
                activeSubjects = activeSubjects,
                selectedFolderId = folderId,
                selectedSubjectId = subjectId,
                onSelectFolder = { folderId = it },
                onSelectSubject = { subjectId = it },
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("置顶到常用区", style = MaterialTheme.typography.bodyMedium, color = LuoBiColors.InkPrimary)
                Switch(
                    checked = isPinned,
                    onCheckedChange = { isPinned = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = LuoBiColors.CardIvory,
                        checkedTrackColor = LuoBiColors.AccentPine,
                        uncheckedTrackColor = LuoBiColors.SecondaryFill,
                    ),
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                if (editingItem != null && onDelete != null) {
                    TextButton(onClick = { showDeleteConfirm = true }) {
                        Text("删除卡片", color = LuoBiColors.StampVermilion)
                    }
                } else {
                    Spacer(modifier = Modifier.width(1.dp))
                }

                Surface(
                    modifier = Modifier.luobiPressFeedback(enabled = url.isNotBlank()) {
                        haptic.confirm()
                        onSave(editingItem, title, url, note, folderId, subjectId, isPinned)
                        onDismiss()
                    },
                    shape = RoundedCornerShape(13.dp),
                    color = if (url.isNotBlank()) LuoBiColors.AccentPine else LuoBiColors.DividerStroke,
                ) {
                    Text(
                        text = "保存网址",
                        style = MaterialTheme.typography.labelLarge,
                        color = LuoBiColors.CardIvory,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 11.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }

    if (showDeleteConfirm && editingItem != null && onDelete != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = LuoBiColors.CardIvory,
            title = { Text("删除网址收藏？", color = LuoBiColors.InkPrimary) },
            text = { Text("确定移除「${editingItem.title}」吗？", color = LuoBiColors.InkSecondary) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete(editingItem)
                        onDismiss()
                    },
                ) {
                    Text("确认删除", color = LuoBiColors.StampVermilion, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("取消", color = LuoBiColors.InkSecondary)
                }
            },
        )
    }
}

/**
 * 账号密码卡片详情与编辑抽屉：
 * - 默认开启私密锁，全程动态启用 FLAG_SECURE 防截屏与多任务缩略图泄露
 * - 密码默认圆点（••••••）遮挡，点小眼睛切换明文
 * - 一键复制账号 / 一键复制密码（标记 EXTRA_IS_SENSITIVE）/ 一键打开网址
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecretAccountEditorSheet(
    editingItem: ResourceItemEntity?,
    initialPayload: SecretAccountPayload,
    initialFolderId: Long?,
    initialSubjectId: Long?,
    folders: List<ResourceFolderEntity>,
    activeSubjects: List<SubjectEntity>,
    hapticsEnabled: Boolean,
    onToast: (String) -> Unit,
    onDismiss: () -> Unit,
    onSave: suspend (
        existing: ResourceItemEntity?,
        platformName: String,
        payload: SecretAccountPayload,
        folderId: Long?,
        subjectId: Long?,
        isPinned: Boolean,
    ) -> Boolean,
    onDelete: ((ResourceItemEntity) -> Unit)? = null,
) {
    // 严守防泄露红线：进入已解锁密码卡片详情页立即开启 FLAG_SECURE，退出后自动移除
    SecureScreenEffect(enabled = true)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptic = rememberLuoBiHaptic(enabled = hapticsEnabled)

    var platformName by remember(editingItem?.id) { mutableStateOf(editingItem?.title ?: "") }
    var url by remember(editingItem?.id) { mutableStateOf(initialPayload.url) }
    var account by remember(editingItem?.id) { mutableStateOf(initialPayload.account) }
    var password by remember(editingItem?.id) { mutableStateOf(initialPayload.password) }
    var note by remember(editingItem?.id) { mutableStateOf(initialPayload.note) }
    var folderId by remember(editingItem?.id) { mutableStateOf(editingItem?.folderId ?: initialFolderId) }
    var subjectId by remember(editingItem?.id) { mutableStateOf(editingItem?.subjectId ?: initialSubjectId) }
    var isPinned by remember(editingItem?.id) { mutableStateOf(editingItem?.isPinned ?: false) }

    var showPasswordPlain by remember { mutableStateOf(false) }
    var isEditing by remember(editingItem?.id) { mutableStateOf(editingItem == null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var localToast by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(localToast) {
        if (localToast != null) {
            delay(1800L)
            localToast = null
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = LuoBiColors.PaperBackground,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(LuoBiColors.StampVermilionSoft),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Key,
                            contentDescription = null,
                            tint = LuoBiColors.StampVermilion,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = if (editingItem == null) "新建账号密码卡片" else platformName.ifBlank { "账号密码卡片" },
                            style = MaterialTheme.typography.titleMedium,
                            color = LuoBiColors.InkPrimary,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "私密锁保护 · 本页已防截屏",
                            style = MaterialTheme.typography.labelSmall,
                            color = LuoBiColors.StampVermilion,
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (editingItem != null && !isEditing) {
                        IconButton(onClick = { isEditing = true }) {
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = "编辑",
                                tint = LuoBiColors.AccentPine,
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, contentDescription = "关闭", tint = LuoBiColors.InkSecondary)
                    }
                }
            }

            if (localToast != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = LuoBiColors.AccentPineSoft,
                    border = BorderStroke(0.8.dp, LuoBiColors.AccentPine.copy(alpha = 0.4f)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = LuoBiColors.AccentPine,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = localToast!!,
                            style = MaterialTheme.typography.labelMedium,
                            color = LuoBiColors.AccentPine,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (!isEditing) {
                // 查看态：清晰字段 + 一键复制账号/密码/打开网址 + 密码圆点遮挡切换小眼睛
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = LuoBiColors.CardIvory,
                    border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        // 账号行
                        Text("账号", style = MaterialTheme.typography.labelSmall, color = LuoBiColors.InkMuted)
                        Spacer(modifier = Modifier.height(3.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = account.ifBlank { "（未填写）" },
                                style = MaterialTheme.typography.bodyLarge,
                                color = LuoBiColors.InkPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            if (account.isNotBlank()) {
                                SecretQuickActionButton(
                                    label = "复制账号",
                                    icon = Icons.Outlined.ContentCopy,
                                    onClick = {
                                        haptic.confirm()
                                        ClipboardHelper.copyText(context, "账号", account, isSensitive = false)
                                        localToast = "已复制账号"
                                        onToast("已复制账号")
                                    },
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(color = LuoBiColors.DividerStroke.copy(alpha = 0.6f))
                        Spacer(modifier = Modifier.height(12.dp))

                        // 密码行（默认圆点遮挡，小眼睛切换明文）
                        Text("密码", style = MaterialTheme.typography.labelSmall, color = LuoBiColors.InkMuted)
                        Spacer(modifier = Modifier.height(3.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = when {
                                    password.isBlank() -> "（未填写）"
                                    showPasswordPlain -> password
                                    else -> "••••••"
                                },
                                style = MaterialTheme.typography.bodyLarge.tabular(),
                                color = LuoBiColors.InkPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (password.isNotBlank()) {
                                    IconButton(
                                        onClick = { showPasswordPlain = !showPasswordPlain },
                                        modifier = Modifier.size(34.dp),
                                    ) {
                                        Icon(
                                            imageVector = if (showPasswordPlain) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                            contentDescription = if (showPasswordPlain) "隐藏密码" else "显示密码",
                                            tint = LuoBiColors.InkSecondary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    SecretQuickActionButton(
                                        label = "复制密码",
                                        icon = Icons.Outlined.ContentCopy,
                                        onClick = {
                                            haptic.confirm()
                                            ClipboardHelper.copyText(context, "密码", password, isSensitive = true)
                                            localToast = "已复制密码（敏感内容已隐藏预览）"
                                            onToast("已复制密码")
                                        },
                                    )
                                }
                            }
                        }

                        if (url.isNotBlank()) {
                            Spacer(modifier = Modifier.height(12.dp))
                            HorizontalDivider(color = LuoBiColors.DividerStroke.copy(alpha = 0.6f))
                            Spacer(modifier = Modifier.height(12.dp))
                            Text("平台网址", style = MaterialTheme.typography.labelSmall, color = LuoBiColors.InkMuted)
                            Spacer(modifier = Modifier.height(3.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = url,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = LuoBiColors.AccentPine,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                SecretQuickActionButton(
                                    label = "打开网址",
                                    icon = Icons.Outlined.OpenInBrowser,
                                    onClick = {
                                        haptic.confirm()
                                        if (!LocalResourceManager.openUrlInBrowser(context, url)) {
                                            localToast = "未找到可用浏览器"
                                        }
                                    },
                                )
                            }
                        }

                        if (note.isNotBlank()) {
                            Spacer(modifier = Modifier.height(12.dp))
                            HorizontalDivider(color = LuoBiColors.DividerStroke.copy(alpha = 0.6f))
                            Spacer(modifier = Modifier.height(12.dp))
                            Text("备注", style = MaterialTheme.typography.labelSmall, color = LuoBiColors.InkMuted)
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = note,
                                style = MaterialTheme.typography.bodyMedium,
                                color = LuoBiColors.InkPrimary,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (editingItem != null && onDelete != null) {
                        TextButton(onClick = { showDeleteConfirm = true }) {
                            Text("删除此卡片", color = LuoBiColors.StampVermilion)
                        }
                    } else {
                        Spacer(modifier = Modifier.width(1.dp))
                    }
                    Surface(
                        modifier = Modifier.luobiPressFeedback { isEditing = true },
                        shape = RoundedCornerShape(12.dp),
                        color = LuoBiColors.AccentPineSoft,
                        border = BorderStroke(1.dp, LuoBiColors.AccentPine.copy(alpha = 0.35f)),
                    ) {
                        Text(
                            text = "编辑内容",
                            style = MaterialTheme.typography.labelLarge,
                            color = LuoBiColors.AccentPine,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp),
                        )
                    }
                }
            } else {
                // 编辑 / 新建态
                OutlinedTextField(
                    value = platformName,
                    onValueChange = { platformName = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("平台名称 *") },
                    placeholder = { Text("如：研招网 / 校园图书馆 VPN / 网课题库") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LuoBiColors.AccentPine,
                        unfocusedBorderColor = LuoBiColors.DividerStroke,
                        focusedContainerColor = LuoBiColors.CardIvory,
                        unfocusedContainerColor = LuoBiColors.CardIvory,
                    ),
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("网址（可选）") },
                    placeholder = { Text("https://…") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LuoBiColors.AccentPine,
                        unfocusedBorderColor = LuoBiColors.DividerStroke,
                        focusedContainerColor = LuoBiColors.CardIvory,
                        unfocusedContainerColor = LuoBiColors.CardIvory,
                    ),
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = account,
                    onValueChange = { account = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("账号") },
                    placeholder = { Text("手机号 / 邮箱 / 学号") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LuoBiColors.AccentPine,
                        unfocusedBorderColor = LuoBiColors.DividerStroke,
                        focusedContainerColor = LuoBiColors.CardIvory,
                        unfocusedContainerColor = LuoBiColors.CardIvory,
                    ),
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("密码") },
                    singleLine = true,
                    visualTransformation = if (showPasswordPlain) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showPasswordPlain = !showPasswordPlain }) {
                            Icon(
                                imageVector = if (showPasswordPlain) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = null,
                                tint = LuoBiColors.InkSecondary,
                            )
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LuoBiColors.AccentPine,
                        unfocusedBorderColor = LuoBiColors.DividerStroke,
                        focusedContainerColor = LuoBiColors.CardIvory,
                        unfocusedContainerColor = LuoBiColors.CardIvory,
                    ),
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("备注（可选）") },
                    placeholder = { Text("密保提示、绑定的手机号等…") },
                    minLines = 2,
                    maxLines = 4,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LuoBiColors.AccentPine,
                        unfocusedBorderColor = LuoBiColors.DividerStroke,
                        focusedContainerColor = LuoBiColors.CardIvory,
                        unfocusedContainerColor = LuoBiColors.CardIvory,
                    ),
                )

                Spacer(modifier = Modifier.height(12.dp))

                ResourceMetaPickersRow(
                    folders = folders,
                    activeSubjects = activeSubjects,
                    selectedFolderId = folderId,
                    selectedSubjectId = subjectId,
                    onSelectFolder = { folderId = it },
                    onSelectSubject = { subjectId = it },
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("置顶到常用区", style = MaterialTheme.typography.bodyMedium, color = LuoBiColors.InkPrimary)
                    Switch(
                        checked = isPinned,
                        onCheckedChange = { isPinned = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = LuoBiColors.CardIvory,
                            checkedTrackColor = LuoBiColors.AccentPine,
                            uncheckedTrackColor = LuoBiColors.SecondaryFill,
                        ),
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (editingItem != null && onDelete != null) {
                        TextButton(onClick = { showDeleteConfirm = true }) {
                            Text("删除此卡片", color = LuoBiColors.StampVermilion)
                        }
                    } else {
                        Spacer(modifier = Modifier.width(1.dp))
                    }

                    Surface(
                        modifier = Modifier.luobiPressFeedback(enabled = platformName.isNotBlank()) {
                            scope.launch {
                                val ok = onSave(
                                    editingItem,
                                    platformName,
                                    SecretAccountPayload(
                                        url = url.trim(),
                                        account = account.trim(),
                                        password = password,
                                        note = note.trim(),
                                    ),
                                    folderId,
                                    subjectId,
                                    isPinned,
                                )
                                if (ok) {
                                    haptic.stamp()
                                    onToast("已加密保存账号密码卡片")
                                    onDismiss()
                                }
                            }
                        },
                        shape = RoundedCornerShape(13.dp),
                        color = if (platformName.isNotBlank()) LuoBiColors.AccentPine else LuoBiColors.DividerStroke,
                    ) {
                        Text(
                            text = "加密保存",
                            style = MaterialTheme.typography.labelLarge,
                            color = LuoBiColors.CardIvory,
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 11.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
        }
    }

    if (showDeleteConfirm && editingItem != null && onDelete != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = LuoBiColors.CardIvory,
            title = { Text("删除账号密码卡片？", color = LuoBiColors.InkPrimary) },
            text = { Text("确定删除「${editingItem.title}」吗？删除后无法恢复。", color = LuoBiColors.InkSecondary) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete(editingItem)
                        onDismiss()
                    },
                ) {
                    Text("确认删除", color = LuoBiColors.StampVermilion, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("取消", color = LuoBiColors.InkSecondary)
                }
            },
        )
    }
}

@Composable
private fun SecretQuickActionButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier.luobiPressFeedback(onClick = onClick),
        shape = RoundedCornerShape(9.dp),
        color = LuoBiColors.AccentPineSoft,
        border = BorderStroke(0.8.dp, LuoBiColors.AccentPine.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = LuoBiColors.AccentPine,
                modifier = Modifier.size(13.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = LuoBiColors.AccentPine,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

/**
 * 导入本地 PDF / Word 文件后的确认命名、选文件夹、绑科目抽屉。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportDocumentConfirmSheet(
    imported: ImportedResourceFile,
    initialFolderId: Long?,
    initialSubjectId: Long?,
    folders: List<ResourceFolderEntity>,
    activeSubjects: List<SubjectEntity>,
    hapticsEnabled: Boolean,
    onDismissAndDiscard: () -> Unit,
    onConfirmSave: (title: String, folderId: Long?, subjectId: Long?, isPinned: Boolean) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptic = rememberLuoBiHaptic(enabled = hapticsEnabled)

    var title by remember(imported) {
        mutableStateOf(imported.originalFileName.substringBeforeLast('.').ifBlank { imported.originalFileName })
    }
    var folderId by remember(imported) { mutableStateOf(initialFolderId) }
    var subjectId by remember(imported) { mutableStateOf(initialSubjectId) }
    var isPinned by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismissAndDiscard,
        sheetState = sheetState,
        containerColor = LuoBiColors.PaperBackground,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Text(
                text = if (imported.resolvedType == "pdf") "导入 PDF 文档" else "导入 Word 文档",
                style = MaterialTheme.typography.titleLarge,
                color = LuoBiColors.InkPrimary,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "${imported.originalFileName} · ${LocalResourceManager.formatFileSize(imported.fileSizeBytes)}",
                style = MaterialTheme.typography.labelMedium.tabular(),
                color = LuoBiColors.InkSecondary,
            )

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("资料显示标题") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = LuoBiColors.AccentPine,
                    unfocusedBorderColor = LuoBiColors.DividerStroke,
                    focusedContainerColor = LuoBiColors.CardIvory,
                    unfocusedContainerColor = LuoBiColors.CardIvory,
                ),
            )

            Spacer(modifier = Modifier.height(12.dp))

            ResourceMetaPickersRow(
                folders = folders,
                activeSubjects = activeSubjects,
                selectedFolderId = folderId,
                selectedSubjectId = subjectId,
                onSelectFolder = { folderId = it },
                onSelectSubject = { subjectId = it },
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("置顶到常用区", style = MaterialTheme.typography.bodyMedium, color = LuoBiColors.InkPrimary)
                Switch(
                    checked = isPinned,
                    onCheckedChange = { isPinned = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = LuoBiColors.CardIvory,
                        checkedTrackColor = LuoBiColors.AccentPine,
                        uncheckedTrackColor = LuoBiColors.SecondaryFill,
                    ),
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDismissAndDiscard) {
                    Text("取消", color = LuoBiColors.InkSecondary)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    modifier = Modifier.luobiPressFeedback {
                        haptic.confirm()
                        onConfirmSave(title.trim(), folderId, subjectId, isPinned)
                    },
                    shape = RoundedCornerShape(12.dp),
                    color = LuoBiColors.AccentPine,
                ) {
                    Text(
                        text = "存入资料库",
                        style = MaterialTheme.typography.labelLarge,
                        color = LuoBiColors.CardIvory,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

/**
 * 通用文件夹与绑定科目快捷选择条（供所有模板与文档导入复用）。
 */
@Composable
fun ResourceMetaPickersRow(
    folders: List<ResourceFolderEntity>,
    activeSubjects: List<SubjectEntity>,
    selectedFolderId: Long?,
    selectedSubjectId: Long?,
    onSelectFolder: (Long?) -> Unit,
    onSelectSubject: (Long?) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // 文件夹选择
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Outlined.Folder,
                contentDescription = null,
                tint = LuoBiColors.InkMuted,
                modifier = Modifier.size(14.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text("所属目录", style = MaterialTheme.typography.labelSmall, color = LuoBiColors.InkMuted)
        }
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(end = 4.dp),
        ) {
            item {
                MetaChip(
                    label = "根目录",
                    selected = selectedFolderId == null,
                    onClick = { onSelectFolder(null) },
                )
            }
            items(folders, key = { it.id }) { folder ->
                MetaChip(
                    label = folder.name,
                    selected = selectedFolderId == folder.id,
                    onClick = { onSelectFolder(folder.id) },
                )
            }
        }

        // 绑定科目选择
        Text("绑定科目（将在专注页速查抽屉自动关联）", style = MaterialTheme.typography.labelSmall, color = LuoBiColors.InkMuted)
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(end = 4.dp),
        ) {
            item {
                MetaChip(
                    label = "不绑科目",
                    selected = selectedSubjectId == null,
                    onClick = { onSelectSubject(null) },
                )
            }
            items(activeSubjects, key = { it.id }) { subj ->
                val opt = subjectColorOptionOf(subj.colorId)
                MetaChip(
                    label = subj.name,
                    selected = selectedSubjectId == subj.id,
                    dotColor = opt.color,
                    onClick = { onSelectSubject(subj.id) },
                )
            }
        }
    }
}

@Composable
private fun MetaChip(
    label: String,
    selected: Boolean,
    dotColor: androidx.compose.ui.graphics.Color? = null,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier.luobiPressFeedback(onClick = onClick),
        shape = RoundedCornerShape(999.dp),
        color = if (selected) LuoBiColors.AccentPineSoft else LuoBiColors.CardIvory,
        border = BorderStroke(
            width = if (selected) 1.2.dp else 0.9.dp,
            color = if (selected) LuoBiColors.AccentPine else LuoBiColors.DividerStroke,
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (dotColor != null) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
                Spacer(modifier = Modifier.width(5.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) LuoBiColors.AccentPine else LuoBiColors.InkSecondary,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
