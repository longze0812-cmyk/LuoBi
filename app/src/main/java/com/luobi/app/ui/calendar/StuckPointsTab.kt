package com.luobi.app.ui.calendar

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import com.luobi.app.ui.motion.luobiSafeNavBarPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.luobi.app.data.local.LocalPhotoManager
import com.luobi.app.data.local.PhotoAttachmentEntity
import com.luobi.app.data.local.StuckPointEntity
import com.luobi.app.data.local.SubjectEntity
import com.luobi.app.ui.components.EmptyIllustrationKind
import com.luobi.app.ui.components.LuoBiEmptyIllustration
import com.luobi.app.ui.components.formatShortChineseDate
import com.luobi.app.ui.components.subjectColorOptionOf
import com.luobi.app.ui.motion.luobiPressFeedback
import com.luobi.app.ui.motion.rememberLuoBiHaptic
import com.luobi.app.ui.theme.LuoBiColors
import com.luobi.app.ui.theme.luobiOutlinedTextFieldColors
import com.luobi.app.ui.theme.tabular
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
fun StuckPointsTab(
    activeSubjects: List<SubjectEntity>,
    allSubjectsMap: Map<Long, SubjectEntity>,
    allStuckPoints: List<StuckPointEntity>,
    allPhotos: List<PhotoAttachmentEntity>,
    hapticsEnabled: Boolean,
    onImportPhotos: suspend (List<Uri>) -> List<String>,
    onSaveStuckPoint: (
        existing: StuckPointEntity?,
        content: String,
        subjectId: Long?,
        detailNote: String,
        causeAndSolution: String,
        isResolved: Boolean,
        keptPhotoPaths: List<String>,
        removedPhotoPaths: List<String>,
    ) -> Unit,
    onResolveWithUndo: (StuckPointEntity) -> Unit,
    onReopenStuckPoint: (StuckPointEntity) -> Unit,
    onDeleteStuckPoint: (StuckPointEntity) -> Unit,
    onJumpToSourceDate: (LocalDate) -> Unit,
    onOpenPhotoViewer: (List<String>, Int, ((String) -> Unit)?) -> Unit,
) {
    val haptic = rememberLuoBiHaptic(enabled = hapticsEnabled)
    var selectedSubjectFilter by remember { mutableStateOf<Long?>(null) }
    var resolvedExpanded by remember { mutableStateOf(false) }

    // null = closed; Pair(true, itemOrNull) = open editor
    var editingTarget by remember { mutableStateOf<Pair<Boolean, StuckPointEntity?>>(false to null) }

    val photosByTodoId = remember(allPhotos) {
        allPhotos.filter { it.todoId != null }.groupBy { it.todoId!! }
    }
    val photosByStuckId = remember(allPhotos) {
        allPhotos.filter { it.stuckPointId != null }.groupBy { it.stuckPointId!! }
    }

    // 预构建卡点 -> 合并去重照片列表 Map，消除滚动/重组期每卡重复 2 次拼接去重
    val combinedPhotosByStuckId = remember(allStuckPoints, photosByTodoId, photosByStuckId) {
        buildMap(allStuckPoints.size) {
            for (item in allStuckPoints) {
                val fromTodo = item.sourceTodoId?.let { photosByTodoId[it] }.orEmpty().map { it.relativePath }
                val fromSelf = photosByStuckId[item.id].orEmpty().map { it.relativePath }
                put(item.id, (fromTodo + fromSelf).distinct())
            }
        }
    }

    val filterSubjects = remember(activeSubjects, allStuckPoints, allSubjectsMap) {
        val ids = linkedSetOf<Long>()
        activeSubjects.forEach { ids += it.id }
        allStuckPoints.mapNotNull { it.subjectId }.forEach { ids += it }
        ids.mapNotNull { allSubjectsMap[it] }
    }

    val filtered = remember(allStuckPoints, selectedSubjectFilter) {
        if (selectedSubjectFilter == null) allStuckPoints
        else allStuckPoints.filter { it.subjectId == selectedSubjectFilter }
    }
    val unresolvedList = remember(filtered) { filtered.filter { !it.isResolved } }
    val resolvedList = remember(filtered) { filtered.filter { it.isResolved } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 30.dp),
    ) {
        item(key = "stuck_top_header", contentType = "header") {
            // 顶部科目筛选 + 新建卡点按钮
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "待解卡点 · ${unresolvedList.size}",
                    style = MaterialTheme.typography.titleMedium.tabular(),
                    color = LuoBiColors.InkPrimary,
                )
                Surface(
                    modifier = Modifier.luobiPressFeedback { editingTarget = true to null },
                    shape = RoundedCornerShape(999.dp),
                    color = LuoBiColors.StampVermilionSoft,
                    border = BorderStroke(1.dp, LuoBiColors.StampVermilion.copy(alpha = 0.35f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = null,
                            tint = LuoBiColors.StampVermilion,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = "记卡点",
                            style = MaterialTheme.typography.labelMedium,
                            color = LuoBiColors.StampVermilion,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }

            if (filterSubjects.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    item(key = "all") {
                        val active = selectedSubjectFilter == null
                        Surface(
                            modifier = Modifier.luobiPressFeedback {
                                haptic.confirm()
                                selectedSubjectFilter = null
                            },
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
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                            )
                        }
                    }
                    items(filterSubjects, key = { it.id }) { subject ->
                        val active = selectedSubjectFilter == subject.id
                        val opt = subjectColorOptionOf(subject.colorId)
                        Surface(
                            modifier = Modifier.luobiPressFeedback {
                                haptic.confirm()
                                selectedSubjectFilter = if (active) null else subject.id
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
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }

        if (allStuckPoints.isEmpty()) {
            item(key = "stuck_empty_all", contentType = "empty") {
                Box(modifier = Modifier.padding(horizontal = 20.dp)) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = LuoBiColors.CardIvory,
                        border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 22.dp, vertical = 22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            LuoBiEmptyIllustration(
                                kind = EmptyIllustrationKind.BLOCKER_LIGHT,
                                modifier = Modifier.size(76.dp),
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "卡点池干干净净",
                                style = MaterialTheme.typography.titleLarge,
                                color = LuoBiColors.InkPrimary,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "把错题难点与易混概念收拢到这里，\n逐一攻克并沉淀成自己的解法心得。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = LuoBiColors.InkSecondary,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp)
                                    .luobiPressFeedback { editingTarget = true to null },
                                shape = RoundedCornerShape(13.dp),
                                color = LuoBiColors.AccentPine,
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "记下第一个待解卡点",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = LuoBiColors.CardIvory,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            if (unresolvedList.isEmpty()) {
                item(key = "stuck_empty_unresolved", contentType = "empty") {
                    Box(modifier = Modifier.padding(horizontal = 20.dp)) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = LuoBiColors.CardIvory,
                            border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 18.dp, vertical = 20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    text = "当前筛选下的待解卡点已全部清零",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = LuoBiColors.AccentPine,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "可在下方折叠栏回看已解决卡点与历史解法心得。",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = LuoBiColors.InkSecondary,
                                )
                            }
                        }
                    }
                }
            } else {
                items(
                    items = unresolvedList,
                    key = { "unresolved_${it.id}" },
                    contentType = { "stuck_card" },
                ) { item ->
                    val photos = combinedPhotosByStuckId[item.id].orEmpty()
                    Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                        StuckPointCard(
                            item = item,
                            subject = item.subjectId?.let { allSubjectsMap[it] },
                            photoPaths = photos,
                            onOpenDetail = { editingTarget = true to item },
                            onJumpToDate = { d ->
                                haptic.confirm()
                                onJumpToSourceDate(d)
                            },
                            onPrimaryAction = {
                                haptic.confirm()
                                onResolveWithUndo(item)
                            },
                            onClickPhoto = { idx ->
                                onOpenPhotoViewer(photos, idx, null)
                            },
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                }
            }

            // 已解决折叠栏（保留历史记录不丢失）
            if (resolvedList.isNotEmpty()) {
                item(key = "resolved_toggle", contentType = "resolved_header") {
                    Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .luobiPressFeedback { resolvedExpanded = !resolvedExpanded },
                            shape = RoundedCornerShape(16.dp),
                            color = LuoBiColors.SecondaryFill.copy(alpha = 0.72f),
                            border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column {
                                    Text(
                                        text = "已解决卡点 (${resolvedList.size})",
                                        style = MaterialTheme.typography.titleMedium.tabular(),
                                        color = LuoBiColors.InkSecondary,
                                    )
                                    Text(
                                        text = "完整保留解法心得与错题图，随时可回看复盘",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LuoBiColors.InkMuted,
                                    )
                                }
                                Icon(
                                    imageVector = if (resolvedExpanded) {
                                        Icons.Outlined.ExpandLess
                                    } else {
                                        Icons.Outlined.ExpandMore
                                    },
                                    contentDescription = if (resolvedExpanded) "收起" else "展开",
                                    tint = LuoBiColors.InkSecondary,
                                )
                            }
                        }
                        if (resolvedExpanded) {
                            Spacer(modifier = Modifier.height(10.dp))
                        }
                    }
                }

                if (resolvedExpanded) {
                    items(
                        items = resolvedList,
                        key = { "resolved_${it.id}" },
                        contentType = { "stuck_card" },
                    ) { item ->
                        val photos = combinedPhotosByStuckId[item.id].orEmpty()
                        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                            StuckPointCard(
                                item = item,
                                subject = item.subjectId?.let { allSubjectsMap[it] },
                                photoPaths = photos,
                                onOpenDetail = { editingTarget = true to item },
                                onJumpToDate = { d ->
                                    haptic.confirm()
                                    onJumpToSourceDate(d)
                                },
                                onPrimaryAction = {
                                    haptic.confirm()
                                    onReopenStuckPoint(item)
                                },
                                onClickPhoto = { idx ->
                                    onOpenPhotoViewer(photos, idx, null)
                                },
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                        }
                    }
                }
            }
        }
    }

    if (editingTarget.first) {
        val target = editingTarget.second
        StuckPointEditorBottomSheet(
            editingItem = target,
            initialPhotoPaths = target?.let { combinedPhotosByStuckId[it.id].orEmpty() } ?: emptyList(),
            activeSubjects = activeSubjects,
            hapticsEnabled = hapticsEnabled,
            onDismiss = { editingTarget = false to null },
            onImportPhotos = onImportPhotos,
            onSave = { existing, content, subjectId, note, solution, resolved, kept, removed ->
                onSaveStuckPoint(existing, content, subjectId, note, solution, resolved, kept, removed)
                editingTarget = false to null
            },
            onDelete = target?.let { item ->
                {
                    onDeleteStuckPoint(item)
                    editingTarget = false to null
                }
            },
            onOpenPhotoViewer = onOpenPhotoViewer,
        )
    }
}

@Composable
private fun StuckPointCard(
    item: StuckPointEntity,
    subject: SubjectEntity?,
    photoPaths: List<String>,
    onOpenDetail: () -> Unit,
    onJumpToDate: (LocalDate) -> Unit,
    onPrimaryAction: () -> Unit,
    onClickPhoto: (Int) -> Unit,
) {
    val context = LocalContext.current
    val subjectOpt = subject?.colorId?.let { subjectColorOptionOf(it) }
    val sourceDate = remember(item.sourceDateEpochDay) { LocalDate.ofEpochDay(item.sourceDateEpochDay) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .luobiPressFeedback(onClick = onOpenDetail),
        shape = RoundedCornerShape(18.dp),
        color = if (item.isResolved) LuoBiColors.CardIvory.copy(alpha = 0.82f) else LuoBiColors.CardIvory,
        border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
    ) {
        Column(modifier = Modifier.padding(horizontal = 15.dp, vertical = 13.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (subject != null && subjectOpt != null) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(subjectOpt.softBackground)
                                .padding(horizontal = 7.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(subjectOpt.color),
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = subject.name,
                                style = MaterialTheme.typography.labelSmall,
                                color = subjectOpt.color,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    // 来源日期支持点击跳回当天日程/复盘
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .luobiPressFeedback { onJumpToDate(sourceDate) }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = formatShortChineseDate(sourceDate),
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = LuoBiColors.InkSecondary,
                        )
                        Icon(
                            imageVector = Icons.Outlined.ChevronRight,
                            contentDescription = "查看当天日程",
                            tint = LuoBiColors.InkMuted,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                    if (item.isResolved && item.resolvedDateEpochDay != null) {
                        Text(
                            text = "· ${formatShortChineseDate(LocalDate.ofEpochDay(item.resolvedDateEpochDay))}已解",
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = LuoBiColors.AccentPine,
                        )
                    }
                }

                // 标记已解决 / 恢复待解快捷胶囊（与详情页文案统一）
                Surface(
                    modifier = Modifier.luobiPressFeedback(onClick = onPrimaryAction),
                    shape = RoundedCornerShape(999.dp),
                    color = if (item.isResolved) LuoBiColors.SecondaryFill else LuoBiColors.AccentPineSoft,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (item.isResolved) Icons.Outlined.Refresh else Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = if (item.isResolved) LuoBiColors.InkSecondary else LuoBiColors.AccentPine,
                            modifier = Modifier.size(13.dp),
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = if (item.isResolved) "恢复待解" else "标记已解决",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (item.isResolved) LuoBiColors.InkSecondary else LuoBiColors.AccentPine,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = item.content,
                style = MaterialTheme.typography.bodyLarge,
                color = if (item.isResolved) LuoBiColors.InkSecondary else LuoBiColors.InkPrimary,
                fontWeight = FontWeight.Medium,
            )

            if (item.detailNote.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = item.detailNote,
                    style = MaterialTheme.typography.bodyMedium,
                    color = LuoBiColors.InkSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (item.causeAndSolution.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                // 保持温暖宣纸次级底色（#F4EFE5），不偏冷灰
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFFF4EFE5),
                    border = BorderStroke(0.8.dp, LuoBiColors.DividerStroke.copy(alpha = 0.7f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lightbulb,
                            contentDescription = null,
                            tint = LuoBiColors.AccentPine,
                            modifier = Modifier
                                .padding(top = 1.dp)
                                .size(14.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = item.causeAndSolution,
                            style = MaterialTheme.typography.labelMedium,
                            color = LuoBiColors.InkPrimary,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (photoPaths.isNotEmpty()) {
                Spacer(modifier = Modifier.height(9.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(photoPaths, key = { _, p -> p }) { idx, path ->
                        val file = remember(path) { LocalPhotoManager.resolveFile(context, path) }
                        AsyncImage(
                            model = file,
                            contentDescription = "卡点错题图",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .border(1.dp, LuoBiColors.DividerStroke, RoundedCornerShape(10.dp))
                                .luobiPressFeedback { onClickPhoto(idx) },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StuckPointEditorBottomSheet(
    editingItem: StuckPointEntity?,
    initialPhotoPaths: List<String>,
    activeSubjects: List<SubjectEntity>,
    hapticsEnabled: Boolean,
    onDismiss: () -> Unit,
    onImportPhotos: suspend (List<Uri>) -> List<String>,
    onSave: (
        existing: StuckPointEntity?,
        content: String,
        subjectId: Long?,
        detailNote: String,
        causeAndSolution: String,
        isResolved: Boolean,
        keptPhotoPaths: List<String>,
        removedPhotoPaths: List<String>,
    ) -> Unit,
    onDelete: (() -> Unit)?,
    onOpenPhotoViewer: (List<String>, Int, ((String) -> Unit)?) -> Unit,
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val haptic = rememberLuoBiHaptic(enabled = hapticsEnabled)

    var content by remember(editingItem?.id) { mutableStateOf(editingItem?.content ?: "") }
    var selectedSubjectId by remember(editingItem?.id) { mutableStateOf(editingItem?.subjectId) }
    var detailNote by remember(editingItem?.id) { mutableStateOf(editingItem?.detailNote ?: "") }
    var causeAndSolution by remember(editingItem?.id) { mutableStateOf(editingItem?.causeAndSolution ?: "") }
    var isResolved by remember(editingItem?.id) { mutableStateOf(editingItem?.isResolved ?: false) }

    var currentPhotos by remember(editingItem?.id, initialPhotoPaths) { mutableStateOf(initialPhotoPaths) }
    var newlyAddedPhotos by remember(editingItem?.id) { mutableStateOf(emptyList<String>()) }
    var removedInitialPhotos by remember(editingItem?.id) { mutableStateOf(emptyList<String>()) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    fun dismissAndCleanDraft() {
        val uncommitted = newlyAddedPhotos.filter { it !in initialPhotoPaths }
        if (uncommitted.isNotEmpty()) {
            scope.launch(Dispatchers.IO) {
                uncommitted.forEach { LocalPhotoManager.deleteFileQuietly(context, it) }
            }
        }
        onDismiss()
    }

    fun removeDraftPhoto(path: String) {
        currentPhotos = currentPhotos.filterNot { it == path }
        if (path in initialPhotoPaths) {
            removedInitialPhotos = (removedInitialPhotos + path).distinct()
        } else {
            newlyAddedPhotos = newlyAddedPhotos.filterNot { it == path }
            scope.launch(Dispatchers.IO) {
                LocalPhotoManager.deleteFileQuietly(context, path)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = { dismissAndCleanDraft() },
        sheetState = sheetState,
        modifier = Modifier.statusBarsPadding(),
        containerColor = LuoBiColors.PaperBackground,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .luobiSafeNavBarPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = if (editingItem == null) "记一条待解卡点" else "卡点详情与解法心得",
                    style = MaterialTheme.typography.titleLarge,
                    color = LuoBiColors.InkPrimary,
                )
                IconButton(onClick = { dismissAndCleanDraft() }) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "关闭",
                        tint = LuoBiColors.InkSecondary,
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = content,
                onValueChange = { content = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("卡点描述") },
                placeholder = { Text("例如：二重积分极坐标换元偏心圆上下限易错") },
                maxLines = 3,
                colors = luobiOutlinedTextFieldColors(containerColor = LuoBiColors.CardIvory),
            )

            if (activeSubjects.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "关联科目",
                    style = MaterialTheme.typography.labelLarge,
                    color = LuoBiColors.InkSecondary,
                )
                Spacer(modifier = Modifier.height(7.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    item(key = "none") {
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
                                text = "未分类",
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
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = detailNote,
                onValueChange = { detailNote = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("错题背景 / 备注（选填）") },
                placeholder = { Text("出自哪道真题、卡在具体哪一步？") },
                minLines = 2,
                maxLines = 4,
                colors = luobiOutlinedTextFieldColors(containerColor = LuoBiColors.CardIvory),
            )

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = causeAndSolution,
                onValueChange = { causeAndSolution = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("卡点原因 / 后续解法心得") },
                placeholder = { Text("复盘错因、核心突破口或通用解题模板…") },
                minLines = 3,
                maxLines = 6,
                colors = luobiOutlinedTextFieldColors(containerColor = LuoBiColors.CardIvory),
            )

            Spacer(modifier = Modifier.height(14.dp))

            PhotoAttachmentPickerSection(
                photoPaths = currentPhotos,
                onImportPhotos = onImportPhotos,
                onPhotosAdded = { added ->
                    currentPhotos = currentPhotos + added
                    newlyAddedPhotos = newlyAddedPhotos + added
                },
                onRemovePhoto = { path -> removeDraftPhoto(path) },
                onOpenFullscreen = { idx ->
                    onOpenPhotoViewer(currentPhotos, idx) { pathToDelete ->
                        removeDraftPhoto(pathToDelete)
                    }
                },
            )

            Spacer(modifier = Modifier.height(16.dp))

            HorizontalDivider(color = LuoBiColors.DividerStroke.copy(alpha = 0.7f))
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (editingItem != null) {
                    Surface(
                        modifier = Modifier
                            .weight(0.95f)
                            .height(48.dp)
                            .luobiPressFeedback {
                                haptic.confirm()
                                val nextResolved = !isResolved
                                onSave(
                                    editingItem,
                                    content.trim().ifBlank { editingItem.content },
                                    selectedSubjectId,
                                    detailNote.trim(),
                                    causeAndSolution.trim(),
                                    nextResolved,
                                    currentPhotos,
                                    removedInitialPhotos,
                                )
                            },
                        shape = RoundedCornerShape(14.dp),
                        color = if (isResolved) LuoBiColors.SecondaryFill else LuoBiColors.AccentPineSoft,
                        border = BorderStroke(
                            1.dp,
                            if (isResolved) LuoBiColors.DividerStroke else LuoBiColors.AccentPine.copy(alpha = 0.45f),
                        ),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = if (isResolved) "恢复为待解" else "标记已解决",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (isResolved) LuoBiColors.InkPrimary else LuoBiColors.AccentPine,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                Surface(
                    modifier = Modifier
                        .weight(1.1f)
                        .height(48.dp)
                        .luobiPressFeedback(enabled = content.isNotBlank()) {
                            haptic.confirm()
                            scope.launch {
                                onSave(
                                    editingItem,
                                    content.trim(),
                                    selectedSubjectId,
                                    detailNote.trim(),
                                    causeAndSolution.trim(),
                                    isResolved,
                                    currentPhotos,
                                    removedInitialPhotos,
                                )
                            }
                        },
                    shape = RoundedCornerShape(14.dp),
                    color = if (content.isNotBlank()) LuoBiColors.AccentPine else LuoBiColors.DividerStroke,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = if (editingItem == null) "加入卡点池" else "保存心得",
                            style = MaterialTheme.typography.titleMedium,
                            color = LuoBiColors.CardIvory,
                        )
                    }
                }
            }

            if (onDelete != null) {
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
                            text = "删除此卡点",
                            style = MaterialTheme.typography.labelMedium,
                            color = LuoBiColors.StampVermilion.copy(alpha = 0.85f),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
        }
    }

    if (showDeleteConfirm && onDelete != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = LuoBiColors.CardIvory,
            title = { Text("删除这条卡点记录？", color = LuoBiColors.InkPrimary) },
            text = {
                Text(
                    text = "删除后将移除该卡点的错题备注、解法心得与专属照片（可从底部撤销栏立即恢复）。",
                    color = LuoBiColors.InkSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        val uncommitted = newlyAddedPhotos.filter { it !in initialPhotoPaths }
                        if (uncommitted.isNotEmpty()) {
                            scope.launch(Dispatchers.IO) {
                                uncommitted.forEach { LocalPhotoManager.deleteFileQuietly(context, it) }
                            }
                        }
                        onDelete()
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
