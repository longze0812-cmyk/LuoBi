package com.luobi.app.ui.calendar

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.PhotoLibrary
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
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.luobi.app.data.local.LocalPhotoManager
import com.luobi.app.data.local.PhotoAttachmentEntity
import com.luobi.app.data.local.SubjectEntity
import com.luobi.app.data.local.TodoEntity
import com.luobi.app.data.repository.DeletedTodoSnapshot
import com.luobi.app.ui.components.EmptyIllustrationKind
import com.luobi.app.ui.components.LocalTodayDate
import com.luobi.app.ui.components.LuoBiEmptyIllustration
import com.luobi.app.ui.components.formatDateTimeShort
import com.luobi.app.ui.components.formatShortChineseDate
import com.luobi.app.ui.components.subjectColorOptionOf
import com.luobi.app.ui.motion.luobiPressFeedback
import com.luobi.app.ui.motion.rememberLuoBiHaptic
import com.luobi.app.ui.theme.LuoBiColors
import com.luobi.app.ui.theme.tabular
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate

/**
 * 可复用的本地照片网格 + Android 15 Photo Picker + FileProvider 拍照组件
 * （待办编辑抽屉与待解卡点抽屉共用，确保权限、压缩与旋转校正逻辑完全一致）。
 */
@Composable
fun PhotoAttachmentPickerSection(
    photoPaths: List<String>,
    onImportPhotos: suspend (List<Uri>) -> List<String>,
    onPhotosAdded: (List<String>) -> Unit,
    onRemovePhoto: (String) -> Unit,
    onOpenFullscreen: (Int) -> Unit,
    maxPhotos: Int = 9,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var cameraHint by remember { mutableStateOf<String?>(null) }
    var isImporting by remember { mutableStateOf(false) }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    // Android 15 系统 Photo Picker（免多余相册存储权限）
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 6),
    ) { uris ->
        if (uris.isNotEmpty()) {
            val remaining = (maxPhotos - photoPaths.size).coerceAtLeast(0)
            if (remaining <= 0) return@rememberLauncherForActivityResult
            scope.launch {
                isImporting = true
                val imported = onImportPhotos(uris.take(remaining))
                isImporting = false
                if (imported.isNotEmpty()) {
                    cameraHint = null
                    onPhotosAdded(imported)
                }
            }
        }
    }

    // FileProvider 拍照回传
    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        val file = pendingCameraFile
        val uri = pendingCameraUri
        pendingCameraFile = null
        pendingCameraUri = null
        if (success && uri != null) {
            scope.launch {
                isImporting = true
                val imported = onImportPhotos(listOf(uri))
                LocalPhotoManager.deleteTempCameraFile(file)
                isImporting = false
                if (imported.isNotEmpty()) {
                    cameraHint = null
                    onPhotosAdded(imported)
                }
            }
        } else {
            LocalPhotoManager.deleteTempCameraFile(file)
        }
    }

    fun launchCameraSafely() {
        try {
            val (tmpFile, uri) = LocalPhotoManager.createTempCameraCapture(context)
            pendingCameraFile = tmpFile
            pendingCameraUri = uri
            takePictureLauncher.launch(uri)
        } catch (_: Exception) {
            cameraHint = "无法唤起系统相机，你可以直接使用「相册选图」。"
        }
    }

    // 按需请求相机权限，拒绝时温和提示不崩溃
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            cameraHint = null
            launchCameraSafely()
        } else {
            cameraHint = "未开启相机权限，你仍可直接点击「相册选图」添加错题或笔记照片。"
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "本地照片附件（${photoPaths.size}/$maxPhotos）",
                style = MaterialTheme.typography.labelLarge.tabular(),
                color = LuoBiColors.InkSecondary,
            )
            if (isImporting) {
                Text(
                    text = "压缩保存中…",
                    style = MaterialTheme.typography.labelSmall,
                    color = LuoBiColors.AccentPine,
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // 相册选图 + 拍照按钮
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val canAddMore = photoPaths.size < maxPhotos && !isImporting
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .luobiPressFeedback(enabled = canAddMore) {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    },
                shape = RoundedCornerShape(12.dp),
                color = LuoBiColors.CardIvory,
                border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
            ) {
                Row(
                    modifier = Modifier.padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PhotoLibrary,
                        contentDescription = null,
                        tint = if (canAddMore) LuoBiColors.AccentPine else LuoBiColors.InkMuted,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "相册选图",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (canAddMore) LuoBiColors.InkPrimary else LuoBiColors.InkMuted,
                    )
                }
            }

            Surface(
                modifier = Modifier
                    .weight(1f)
                    .luobiPressFeedback(enabled = canAddMore) {
                        val granted = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.CAMERA,
                        ) == PackageManager.PERMISSION_GRANTED
                        if (granted) {
                            launchCameraSafely()
                        } else {
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        }
                    },
                shape = RoundedCornerShape(12.dp),
                color = LuoBiColors.CardIvory,
                border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
            ) {
                Row(
                    modifier = Modifier.padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AddAPhoto,
                        contentDescription = null,
                        tint = if (canAddMore) LuoBiColors.AccentPine else LuoBiColors.InkMuted,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "拍照记录",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (canAddMore) LuoBiColors.InkPrimary else LuoBiColors.InkMuted,
                    )
                }
            }
        }

        if (!cameraHint.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = cameraHint!!,
                style = MaterialTheme.typography.labelSmall,
                color = LuoBiColors.StampVermilion,
            )
        }

        // 3 列照片缩略图网格
        if (photoPaths.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            photoPaths.chunked(3).forEachIndexed { rowIdx, rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rowItems.forEachIndexed { colIdx, relPath ->
                        val flatIndex = rowIdx * 3 + colIdx
                        val file = remember(relPath) { LocalPhotoManager.resolveFile(context, relPath) }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(LuoBiColors.SecondaryFill)
                                .border(1.dp, LuoBiColors.DividerStroke, RoundedCornerShape(12.dp))
                                .luobiPressFeedback { onOpenFullscreen(flatIndex) },
                        ) {
                            AsyncImage(
                                model = file,
                                contentDescription = "照片缩略图",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(5.dp)
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.56f))
                                    .luobiPressFeedback { onRemovePhoto(relPath) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "删除照片",
                                    tint = Color.White,
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                        }
                    }
                    repeat(3 - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
                if (rowIdx < (photoPaths.size - 1) / 3) {
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "图片已自动压缩存入本地私有目录；点缩略图可全屏缩放查看。",
                style = MaterialTheme.typography.labelSmall,
                color = LuoBiColors.InkMuted,
            )
        }
    }
}

/**
 * 完整待办详情 / 新建 / 编辑抽屉：
 * 标题、日期、科目、完成状态、多行备注、多张本地照片、「坐下第一件事」开关、「待解卡点池」开关、时间信息与删除。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodoEditorBottomSheet(
    editingTodo: TodoEntity?,
    initialDate: LocalDate,
    initialPhotos: List<PhotoAttachmentEntity>,
    activeSubjects: List<SubjectEntity>,
    defaultSubjectId: Long?,
    hapticsEnabled: Boolean,
    onDismiss: () -> Unit,
    onImportPhotos: suspend (List<Uri>) -> List<String>,
    onFinalizeUnusedPhotos: suspend (List<String>) -> Unit,
    onSave: (
        existing: TodoEntity?,
        title: String,
        date: LocalDate,
        subjectId: Long?,
        isDone: Boolean,
        note: String,
        isFirstThing: Boolean,
        isStuckPoint: Boolean,
        keptPhotoPaths: List<String>,
        removedPhotoPaths: List<String>,
    ) -> Unit,
    onDelete: ((TodoEntity) -> Unit)? = null,
    onOpenPhotoViewer: (List<String>, Int, ((String) -> Unit)?) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val haptic = rememberLuoBiHaptic(enabled = hapticsEnabled)
    val today = remember { LocalDate.now() }

    val initialPathList = remember(initialPhotos) { initialPhotos.map { it.relativePath } }
    var title by remember(editingTodo?.id) { mutableStateOf(editingTodo?.title ?: "") }
    var date by remember(editingTodo?.id, initialDate) {
        mutableStateOf(editingTodo?.let { LocalDate.ofEpochDay(it.dateEpochDay) } ?: initialDate)
    }
    var selectedSubjectId by remember(editingTodo?.id) {
        mutableStateOf(if (editingTodo != null) editingTodo.subjectId else defaultSubjectId)
    }
    var isDone by remember(editingTodo?.id) { mutableStateOf(editingTodo?.isDone ?: false) }
    var note by remember(editingTodo?.id) { mutableStateOf(editingTodo?.note ?: "") }
    var isFirstThing by remember(editingTodo?.id) { mutableStateOf(editingTodo?.isFirstThing ?: false) }
    var isStuckPoint by remember(editingTodo?.id) { mutableStateOf(editingTodo?.isStuckPoint ?: false) }

    var currentPhotoPaths by remember(editingTodo?.id, initialPathList) { mutableStateOf(initialPathList) }
    var newlyImportedPaths by remember(editingTodo?.id) { mutableStateOf(emptyList<String>()) }
    var removedInitialPaths by remember(editingTodo?.id) { mutableStateOf(emptyList<String>()) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    fun handleCancelDismiss() {
        // 取消时自动清理本次新导入但未保存落库的临时压缩图，防孤立文件
        val uncommitted = newlyImportedPaths.filter { it !in initialPathList }
        if (uncommitted.isNotEmpty()) {
            scope.launch { onFinalizeUnusedPhotos(uncommitted) }
        }
        onDismiss()
    }

    fun removePhotoInDraft(path: String) {
        currentPhotoPaths = currentPhotoPaths.filterNot { it == path }
        if (path in initialPathList) {
            removedInitialPaths = (removedInitialPaths + path).distinct()
        } else {
            newlyImportedPaths = newlyImportedPaths.filterNot { it == path }
            scope.launch { onFinalizeUnusedPhotos(listOf(path)) }
        }
    }

    ModalBottomSheet(
        onDismissRequest = { handleCancelDismiss() },
        sheetState = sheetState,
        modifier = Modifier.statusBarsPadding(),
        containerColor = LuoBiColors.PaperBackground,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = if (editingTodo == null) "新建待办" else "待办详情与备注",
                    style = MaterialTheme.typography.titleLarge,
                    color = LuoBiColors.InkPrimary,
                )
                IconButton(onClick = { handleCancelDismiss() }) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "关闭",
                        tint = LuoBiColors.InkSecondary,
                    )
                }
            }

            // 创建/完成时间元信息
            if (editingTodo != null && (editingTodo.createdAtMillis > 0L || editingTodo.completedAtMillis != null)) {
                val createdStr = editingTodo.createdAtMillis.takeIf { it > 0L }?.let { "创建于 ${formatDateTimeShort(it)}" }
                val doneStr = editingTodo.completedAtMillis?.let { "完成于 ${formatDateTimeShort(it)}" }
                val meta = listOfNotNull(createdStr, doneStr).joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = LuoBiColors.InkMuted,
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 1. 待办标题
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("待办内容") },
                placeholder = { Text("例如：完成高数二重积分 12 道例题") },
                maxLines = 3,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = LuoBiColors.AccentPine,
                    unfocusedBorderColor = LuoBiColors.DividerStroke,
                    focusedContainerColor = LuoBiColors.CardIvory,
                    unfocusedContainerColor = LuoBiColors.CardIvory,
                ),
            )

            Spacer(modifier = Modifier.height(12.dp))

            // 2. 日期选择（今天 / 明天 / 左右微调）
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "计划日期",
                    style = MaterialTheme.typography.labelLarge,
                    color = LuoBiColors.InkSecondary,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(today to "今天", today.plusDays(1) to "明天").forEach { (d, label) ->
                        val active = date == d
                        Surface(
                            modifier = Modifier.luobiPressFeedback { date = d },
                            shape = RoundedCornerShape(999.dp),
                            color = if (active) LuoBiColors.AccentPineSoft else LuoBiColors.CardIvory,
                            border = BorderStroke(
                                1.dp,
                                if (active) LuoBiColors.AccentPine.copy(alpha = 0.5f) else LuoBiColors.DividerStroke,
                            ),
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) LuoBiColors.AccentPine else LuoBiColors.InkSecondary,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = LuoBiColors.CardIvory,
                        border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { date = date.minusDays(1) },
                                modifier = Modifier.size(28.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ChevronLeft,
                                    contentDescription = "前一天",
                                    tint = LuoBiColors.InkSecondary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            Text(
                                text = formatShortChineseDate(date),
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = LuoBiColors.InkPrimary,
                            )
                            IconButton(
                                onClick = { date = date.plusDays(1) },
                                modifier = Modifier.size(28.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ChevronRight,
                                    contentDescription = "后一天",
                                    tint = LuoBiColors.InkSecondary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 3. 关联科目
            if (activeSubjects.isNotEmpty()) {
                Text(
                    text = "所属科目（可选）",
                    style = MaterialTheme.typography.labelLarge,
                    color = LuoBiColors.InkSecondary,
                )
                Spacer(modifier = Modifier.height(7.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    item(key = "subj_none") {
                        val active = selectedSubjectId == null
                        Surface(
                            modifier = Modifier.luobiPressFeedback { selectedSubjectId = null },
                            shape = RoundedCornerShape(999.dp),
                            color = if (active) LuoBiColors.AccentPineSoft else LuoBiColors.CardIvory,
                            border = BorderStroke(
                                1.dp,
                                if (active) LuoBiColors.AccentPine.copy(alpha = 0.5f) else LuoBiColors.DividerStroke,
                            ),
                        ) {
                            Text(
                                text = "常规",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (active) LuoBiColors.AccentPine else LuoBiColors.InkSecondary,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                            )
                        }
                    }
                    items(activeSubjects, key = { it.id }) { subject ->
                        val active = selectedSubjectId == subject.id
                        val opt = subjectColorOptionOf(subject.colorId)
                        Surface(
                            modifier = Modifier.luobiPressFeedback {
                                selectedSubjectId = if (active) null else subject.id
                            },
                            shape = RoundedCornerShape(999.dp),
                            color = if (active) LuoBiColors.AccentPineSoft else LuoBiColors.CardIvory,
                            border = BorderStroke(
                                1.dp,
                                if (active) LuoBiColors.AccentPine.copy(alpha = 0.5f) else LuoBiColors.DividerStroke,
                            ),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(opt.color),
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = subject.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (active) LuoBiColors.AccentPine else LuoBiColors.InkSecondary,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            // 4. 多行备注
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("多行备注（选填）") },
                placeholder = { Text("记下题号、页码、易错点或复习步骤…") },
                minLines = 2,
                maxLines = 5,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = LuoBiColors.AccentPine,
                    unfocusedBorderColor = LuoBiColors.DividerStroke,
                    focusedContainerColor = LuoBiColors.CardIvory,
                    unfocusedContainerColor = LuoBiColors.CardIvory,
                ),
            )

            Spacer(modifier = Modifier.height(14.dp))

            // 5. 多张本地照片附件网格 + 选图/拍照
            PhotoAttachmentPickerSection(
                photoPaths = currentPhotoPaths,
                onImportPhotos = onImportPhotos,
                onPhotosAdded = { added ->
                    currentPhotoPaths = currentPhotoPaths + added
                    newlyImportedPaths = newlyImportedPaths + added
                },
                onRemovePhoto = { path -> removePhotoInDraft(path) },
                onOpenFullscreen = { index ->
                    onOpenPhotoViewer(currentPhotoPaths, index) { pathToDelete ->
                        removePhotoInDraft(pathToDelete)
                    }
                },
            )

            Spacer(modifier = Modifier.height(14.dp))

            // 6. 标记开关（坐下第一件事 / 待解卡点池 / 已完成状态）
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = LuoBiColors.CardIvory,
                border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "设为当日「坐下第一件事」",
                                style = MaterialTheme.typography.bodyMedium,
                                color = LuoBiColors.InkPrimary,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = "将在当日首页顶部优先突出显示，开启专注零摩擦",
                                style = MaterialTheme.typography.labelSmall,
                                color = LuoBiColors.InkMuted,
                            )
                        }
                        Switch(
                            checked = isFirstThing,
                            onCheckedChange = { isFirstThing = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = LuoBiColors.CardIvory,
                                checkedTrackColor = LuoBiColors.AccentPine,
                                uncheckedTrackColor = LuoBiColors.SecondaryFill,
                            ),
                        )
                    }

                    HorizontalDivider(color = LuoBiColors.DividerStroke.copy(alpha = 0.65f))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "标记入「待解卡点池」",
                                style = MaterialTheme.typography.bodyMedium,
                                color = LuoBiColors.InkPrimary,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = "同步至日历 → 卡点池，方便集中攻克与补充错题解法",
                                style = MaterialTheme.typography.labelSmall,
                                color = LuoBiColors.InkMuted,
                            )
                        }
                        Switch(
                            checked = isStuckPoint,
                            onCheckedChange = { isStuckPoint = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = LuoBiColors.CardIvory,
                                checkedTrackColor = LuoBiColors.StampVermilion,
                                uncheckedTrackColor = LuoBiColors.SecondaryFill,
                            ),
                        )
                    }

                    if (editingTodo != null) {
                        HorizontalDivider(color = LuoBiColors.DividerStroke.copy(alpha = 0.65f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "标记为已完成",
                                style = MaterialTheme.typography.bodyMedium,
                                color = LuoBiColors.InkPrimary,
                                fontWeight = FontWeight.Medium,
                            )
                            Switch(
                                checked = isDone,
                                onCheckedChange = { isDone = it },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = LuoBiColors.CardIvory,
                                    checkedTrackColor = LuoBiColors.AccentPine,
                                    uncheckedTrackColor = LuoBiColors.SecondaryFill,
                                ),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 保存按钮
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .luobiPressFeedback(enabled = title.isNotBlank()) {
                        haptic.confirm()
                        onSave(
                            editingTodo,
                            title.trim(),
                            date,
                            selectedSubjectId,
                            isDone,
                            note.trim(),
                            isFirstThing,
                            isStuckPoint,
                            currentPhotoPaths,
                            removedInitialPaths,
                        )
                        onDismiss()
                    },
                shape = RoundedCornerShape(14.dp),
                color = if (title.isNotBlank()) LuoBiColors.AccentPine else LuoBiColors.DividerStroke,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = if (editingTodo == null) "保存待办" else "保存修改",
                        style = MaterialTheme.typography.titleMedium,
                        color = LuoBiColors.CardIvory,
                    )
                }
            }

            if (editingTodo != null && onDelete != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Start,
                ) {
                    TextButton(onClick = { showDeleteConfirm = true }) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = null,
                            tint = LuoBiColors.StampVermilion.copy(alpha = 0.85f),
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "删除此待办",
                            style = MaterialTheme.typography.labelMedium,
                            color = LuoBiColors.StampVermilion.copy(alpha = 0.85f),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
        }
    }

    if (showDeleteConfirm && editingTodo != null && onDelete != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = LuoBiColors.CardIvory,
            title = { Text("删除这条待办？", color = LuoBiColors.InkPrimary) },
            text = {
                Text(
                    text = "删除后将同步移除该待办的备注与无引用本地照片文件。",
                    color = LuoBiColors.InkSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        val uncommitted = newlyImportedPaths.filter { it !in initialPathList }
                        if (uncommitted.isNotEmpty()) {
                            scope.launch { onFinalizeUnusedPhotos(uncommitted) }
                        }
                        onDelete(editingTodo)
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

private enum class AllTodoStatusFilter(val label: String) {
    UNDONE("未完成"),
    ALL("全部"),
    DONE("已完成"),
}

/**
 * 全部待办页面（由首页「全部」与日历「全部待办」直达）：
 * 支持按状态、按科目筛选，查看备注与缩略图，长按或点菜单一键「移至今天 / 移至明天」顺延与撤销删除。
 */
@Composable
fun AllTodosScreen(
    allTodos: List<TodoEntity>,
    allPhotos: List<PhotoAttachmentEntity>,
    activeSubjects: List<SubjectEntity>,
    allSubjectsMap: Map<Long, SubjectEntity>,
    hapticsEnabled: Boolean,
    onBack: () -> Unit,
    onOpenTodoEditor: (TodoEntity?, LocalDate) -> Unit,
    onToggleTodoDone: (TodoEntity) -> Unit,
    onDeferTodo: (TodoEntity, LocalDate) -> Unit,
    onDeleteTodoWithSnapshot: suspend (Long) -> DeletedTodoSnapshot?,
    onRestoreDeletedTodo: suspend (DeletedTodoSnapshot) -> Unit,
    onFinalizeDeletedPhotoFiles: suspend (List<String>) -> Unit,
    onOpenPhotoViewer: (List<String>, Int, ((String) -> Unit)?) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptic = rememberLuoBiHaptic(enabled = hapticsEnabled)
    val today = LocalTodayDate.current
    val snackbarHostState = remember { SnackbarHostState() }

    var statusFilter by remember { mutableStateOf(AllTodoStatusFilter.ALL) }
    var subjectFilterId by remember { mutableStateOf<Long?>(null) }

    val photosByTodoId = remember(allPhotos) {
        allPhotos.filter { it.todoId != null }.groupBy { it.todoId!! }
    }

    val filteredTodos = remember(allTodos, statusFilter, subjectFilterId) {
        allTodos.filter { todo ->
            val matchStatus = when (statusFilter) {
                AllTodoStatusFilter.ALL -> true
                AllTodoStatusFilter.UNDONE -> !todo.isDone
                AllTodoStatusFilter.DONE -> todo.isDone
            }
            val matchSubj = subjectFilterId == null || todo.subjectId == subjectFilterId
            matchStatus && matchSubj
        }
    }

    val todayEpoch = today.toEpochDay()
    val tomorrowEpoch = today.plusDays(1).toEpochDay()

    val sections = remember(filteredTodos, todayEpoch, tomorrowEpoch) {
        val overdue = filteredTodos.filter { !it.isDone && it.dateEpochDay < todayEpoch }
        val todayList = filteredTodos.filter { it.dateEpochDay == todayEpoch }
        val tomorrowList = filteredTodos.filter { it.dateEpochDay == tomorrowEpoch }
        val otherFutureOrPastDone = filteredTodos.filter {
            it !in overdue && it !in todayList && it !in tomorrowList
        }
        buildList {
            if (overdue.isNotEmpty()) add("待顺延 · 往日未完成" to overdue)
            if (todayList.isNotEmpty()) add("今天 · ${formatShortChineseDate(today)}" to todayList)
            if (tomorrowList.isNotEmpty()) add("明天 · ${formatShortChineseDate(today.plusDays(1))}" to tomorrowList)
            if (otherFutureOrPastDone.isNotEmpty()) add("其他日期" to otherFutureOrPastDone)
        }
    }

    fun showToast(msg: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LuoBiColors.PaperBackground)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 顶部栏
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回",
                            tint = LuoBiColors.InkPrimary,
                        )
                    }
                    Column {
                        Text(
                            text = "全部待办",
                            style = MaterialTheme.typography.titleLarge,
                            color = LuoBiColors.InkPrimary,
                        )
                        val undoneCount = allTodos.count { !it.isDone }
                        Text(
                            text = "未完成 $undoneCount 条 · 共 ${allTodos.size} 条",
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = LuoBiColors.InkSecondary,
                        )
                    }
                }

                Surface(
                    modifier = Modifier.luobiPressFeedback { onOpenTodoEditor(null, today) },
                    shape = RoundedCornerShape(999.dp),
                    color = LuoBiColors.AccentPineSoft,
                    border = BorderStroke(1.dp, LuoBiColors.AccentPine.copy(alpha = 0.35f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = null,
                            tint = LuoBiColors.AccentPine,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = "新建待办",
                            style = MaterialTheme.typography.labelMedium,
                            color = LuoBiColors.AccentPine,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }

            // 状态切换胶囊
            Box(modifier = Modifier.padding(horizontal = 20.dp)) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(13.dp),
                    color = LuoBiColors.SecondaryFill,
                    border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                ) {
                    Row(modifier = Modifier.padding(3.dp)) {
                        AllTodoStatusFilter.entries.forEach { f ->
                            val selected = statusFilter == f
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) LuoBiColors.CardIvory else Color.Transparent)
                                    .luobiPressFeedback {
                                        haptic.confirm()
                                        statusFilter = f
                                    }
                                    .padding(vertical = 7.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = f.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) LuoBiColors.AccentPine else LuoBiColors.InkSecondary,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            }
                        }
                    }
                }
            }

            // 科目筛选行
            if (activeSubjects.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    item(key = "all_subj") {
                        val active = subjectFilterId == null
                        Surface(
                            modifier = Modifier.luobiPressFeedback { subjectFilterId = null },
                            shape = RoundedCornerShape(999.dp),
                            color = if (active) LuoBiColors.AccentPineSoft else LuoBiColors.CardIvory,
                            border = BorderStroke(
                                1.dp,
                                if (active) LuoBiColors.AccentPine.copy(alpha = 0.5f) else LuoBiColors.DividerStroke,
                            ),
                        ) {
                            Text(
                                text = "全部科目",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (active) LuoBiColors.AccentPine else LuoBiColors.InkSecondary,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                            )
                        }
                    }
                    items(activeSubjects, key = { it.id }) { subject ->
                        val active = subjectFilterId == subject.id
                        val opt = subjectColorOptionOf(subject.colorId)
                        Surface(
                            modifier = Modifier.luobiPressFeedback {
                                subjectFilterId = if (active) null else subject.id
                            },
                            shape = RoundedCornerShape(999.dp),
                            color = if (active) LuoBiColors.AccentPineSoft else LuoBiColors.CardIvory,
                            border = BorderStroke(
                                1.dp,
                                if (active) LuoBiColors.AccentPine.copy(alpha = 0.5f) else LuoBiColors.DividerStroke,
                            ),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(opt.color),
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = subject.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (active) LuoBiColors.AccentPine else LuoBiColors.InkSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
            ) {
                if (sections.isEmpty()) {
                    Spacer(modifier = Modifier.height(28.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = LuoBiColors.CardIvory,
                        border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 22.dp, vertical = 30.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            LuoBiEmptyIllustration(
                                kind = EmptyIllustrationKind.DESK_NOTEBOOK,
                                modifier = Modifier.size(84.dp),
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "当前筛选下暂无待办",
                                style = MaterialTheme.typography.titleMedium,
                                color = LuoBiColors.InkPrimary,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "点击右上角「新建待办」，可附多行备注与错题照片。",
                                style = MaterialTheme.typography.labelMedium,
                                color = LuoBiColors.InkSecondary,
                            )
                        }
                    }
                } else {
                    sections.forEach { (sectionTitle, list) ->
                        val isOverdueHeader = sectionTitle.startsWith("待顺延")
                        Text(
                            text = sectionTitle,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (isOverdueHeader) LuoBiColors.StampVermilion else LuoBiColors.InkSecondary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(vertical = 6.dp),
                        )
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            color = LuoBiColors.CardIvory,
                            border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                                list.forEachIndexed { idx, todo ->
                                    val photos = photosByTodoId[todo.id].orEmpty()
                                    CalendarTodoItemRow(
                                        todo = todo,
                                        subject = todo.subjectId?.let { allSubjectsMap[it] },
                                        photos = photos,
                                        today = today,
                                        showDateBadge = true,
                                        onToggleDone = {
                                            haptic.confirm()
                                            onToggleTodoDone(todo)
                                        },
                                        onOpenDetail = {
                                            onOpenTodoEditor(todo, LocalDate.ofEpochDay(todo.dateEpochDay))
                                        },
                                        onDeferToToday = {
                                            haptic.confirm()
                                            onDeferTodo(todo, today)
                                            showToast("已顺延至今天")
                                        },
                                        onDeferToTomorrow = {
                                            haptic.confirm()
                                            onDeferTodo(todo, today.plusDays(1))
                                            showToast("已顺延至明天")
                                        },
                                        onDelete = {
                                            scope.launch {
                                                val snap = onDeleteTodoWithSnapshot(todo.id) ?: return@launch
                                                snackbarHostState.currentSnackbarData?.dismiss()
                                                val res = snackbarHostState.showSnackbar(
                                                    message = "已删除待办",
                                                    actionLabel = "撤销",
                                                    duration = SnackbarDuration.Short,
                                                )
                                                if (res == SnackbarResult.ActionPerformed) {
                                                    onRestoreDeletedTodo(snap)
                                                } else {
                                                    onFinalizeDeletedPhotoFiles(snap.photos.map { it.relativePath })
                                                }
                                            }
                                        },
                                        onClickPhoto = { photoIdx ->
                                            onOpenPhotoViewer(photos.map { it.relativePath }, photoIdx, null)
                                        },
                                    )
                                    if (idx < list.lastIndex) {
                                        HorizontalDivider(color = LuoBiColors.DividerStroke.copy(alpha = 0.6f))
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                }
                Spacer(modifier = Modifier.height(26.dp))
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) { data ->
            Snackbar(
                shape = RoundedCornerShape(14.dp),
                containerColor = LuoBiColors.InkPrimary,
                contentColor = LuoBiColors.CardIvory,
                action = {
                    data.visuals.actionLabel?.let { label ->
                        TextButton(onClick = { data.performAction() }) {
                            Text(
                                text = label,
                                color = LuoBiColors.StampVermilionSoft,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                },
            ) {
                Text(data.visuals.message, color = LuoBiColors.CardIvory)
            }
        }
    }
}
