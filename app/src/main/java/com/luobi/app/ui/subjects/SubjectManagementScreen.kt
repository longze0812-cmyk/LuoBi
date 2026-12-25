package com.luobi.app.ui.subjects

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luobi.app.data.local.SubjectEntity
import com.luobi.app.data.local.SubjectGroupEntity
import com.luobi.app.ui.components.EmptyIllustrationKind
import com.luobi.app.ui.components.LuoBiEmptyIllustration
import com.luobi.app.ui.components.subjectColorOptionOf
import com.luobi.app.ui.motion.luobiPressFeedback
import com.luobi.app.ui.motion.rememberLuoBiHaptic
import com.luobi.app.ui.theme.LuoBiColors
import com.luobi.app.ui.theme.LuoBiSubjectPalette
import com.luobi.app.ui.theme.luobiOutlinedTextFieldColors
import kotlinx.coroutines.launch

@Composable
fun SubjectManagementScreen(
    groups: List<SubjectGroupEntity>,
    subjects: List<SubjectEntity>,
    hapticsEnabled: Boolean,
    onBack: () -> Unit,
    onAddStageGroup: (name: String) -> Unit,
    onRenameStageGroup: (SubjectGroupEntity, String) -> Unit,
    onSetGroupArchived: (Long, Boolean) -> Unit,
    onMoveGroupOrder: (List<SubjectGroupEntity>, Int, Int) -> Unit,
    onAddSubject: (
        groupId: Long?,
        name: String,
        colorId: String,
        dailyGoalMinutes: Int,
        weeklyGoalMinutes: Int,
    ) -> Unit,
    onUpdateSubject: (SubjectEntity) -> Unit,
    onSetSubjectArchived: (Long, Boolean) -> Unit,
    onMoveSubjectOrder: (List<SubjectEntity>, Int, Int) -> Unit,
    onCheckSubjectSessionCount: suspend (Long) -> Int,
    onDeleteSubject: (Long) -> Unit,
) {
    val haptic = rememberLuoBiHaptic(enabled = hapticsEnabled)
    val activeGroups = remember(groups) { groups.filter { !it.isArchived }.sortedBy { it.sortOrder } }
    val archivedGroups = remember(groups) { groups.filter { it.isArchived }.sortedBy { it.sortOrder } }
    val subjectsByGroup = remember(subjects) {
        subjects.groupBy { it.groupId }.mapValues { (_, list) ->
            list.sortedWith(compareBy<SubjectEntity> { it.isArchived }.thenBy { it.sortOrder }.thenBy { it.id })
        }
    }

    var isReorderMode by remember { mutableStateOf(false) }
    var archivedExpanded by remember { mutableStateOf(false) }

    var showNewGroupDialog by remember { mutableStateOf(false) }
    var renamingGroup by remember { mutableStateOf<SubjectGroupEntity?>(null) }
    var archivingGroup by remember { mutableStateOf<SubjectGroupEntity?>(null) }

    // Subject Editor state: Pair(existingSubjectOrNull, defaultGroupIdOrNull)
    var subjectEditorTarget by remember { mutableStateOf<Pair<SubjectEntity?, Long?>?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LuoBiColors.PaperBackground)
            .statusBarsPadding()
            .luobiSafeNavBarPadding(),
    ) {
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
                Text(
                    text = "科目与阶段",
                    style = MaterialTheme.typography.titleLarge,
                    color = LuoBiColors.InkPrimary,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (activeGroups.isNotEmpty()) {
                    Surface(
                        modifier = Modifier.luobiPressFeedback {
                            haptic.confirm()
                            isReorderMode = !isReorderMode
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = if (isReorderMode) LuoBiColors.AccentPine else LuoBiColors.CardIvory,
                        border = BorderStroke(
                            1.dp,
                            if (isReorderMode) LuoBiColors.AccentPine else LuoBiColors.DividerStroke,
                        ),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.SwapVert,
                                contentDescription = null,
                                tint = if (isReorderMode) LuoBiColors.CardIvory else LuoBiColors.InkSecondary,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = if (isReorderMode) "完成" else "排序",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isReorderMode) LuoBiColors.CardIvory else LuoBiColors.InkSecondary,
                            )
                        }
                    }
                }
                Surface(
                    modifier = Modifier.luobiPressFeedback { showNewGroupDialog = true },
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
                            text = "新建阶段",
                            style = MaterialTheme.typography.labelMedium,
                            color = LuoBiColors.AccentPine,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            if (groups.isEmpty()) {
                Spacer(modifier = Modifier.height(36.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = LuoBiColors.CardIvory,
                    border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        LuoBiEmptyIllustration(
                            kind = EmptyIllustrationKind.SUBJECT_TAGS,
                            modifier = Modifier.size(92.dp),
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "还没有学习科目",
                            style = MaterialTheme.typography.titleLarge,
                            color = LuoBiColors.InkPrimary,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "可按备考阶段分组（如基础阶段、冲刺阶段），旧阶段可一键归档折叠，历史专注记录完整保留。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = LuoBiColors.InkSecondary,
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .luobiPressFeedback { subjectEditorTarget = null to null },
                            shape = RoundedCornerShape(14.dp),
                            color = LuoBiColors.AccentPine,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "新建第一门科目",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = LuoBiColors.CardIvory,
                                )
                            }
                        }
                    }
                }
            } else {
                Spacer(modifier = Modifier.height(6.dp))

                // 活跃阶段分组
                activeGroups.forEachIndexed { groupIdx, group ->
                    val groupSubjects = subjectsByGroup[group.id].orEmpty()
                    StageGroupCard(
                        group = group,
                        subjects = groupSubjects,
                        isReorderMode = isReorderMode,
                        canMoveGroupUp = groupIdx > 0,
                        canMoveGroupDown = groupIdx < activeGroups.lastIndex,
                        onMoveGroupUp = {
                            haptic.confirm()
                            onMoveGroupOrder(activeGroups, groupIdx, groupIdx - 1)
                        },
                        onMoveGroupDown = {
                            haptic.confirm()
                            onMoveGroupOrder(activeGroups, groupIdx, groupIdx + 1)
                        },
                        onRenameGroup = { renamingGroup = group },
                        onArchiveGroup = { archivingGroup = group },
                        onAddSubject = { subjectEditorTarget = null to group.id },
                        onEditSubject = { subj -> subjectEditorTarget = subj to group.id },
                        onMoveSubject = { from, to ->
                            haptic.confirm()
                            onMoveSubjectOrder(groupSubjects, from, to)
                        },
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                }

                // 已归档阶段折叠区
                if (archivedGroups.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .luobiPressFeedback { archivedExpanded = !archivedExpanded },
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
                                    text = "已归档阶段 (${archivedGroups.size})",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = LuoBiColors.InkSecondary,
                                )
                                Text(
                                    text = "已从首页与计时器折叠隐藏，历史时长统计完整保留",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LuoBiColors.InkMuted,
                                )
                            }
                            Icon(
                                imageVector = if (archivedExpanded) {
                                    Icons.Outlined.ExpandLess
                                } else {
                                    Icons.Outlined.ExpandMore
                                },
                                contentDescription = if (archivedExpanded) "收起" else "展开",
                                tint = LuoBiColors.InkSecondary,
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = archivedExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut(),
                    ) {
                        Column(modifier = Modifier.padding(top = 10.dp)) {
                            archivedGroups.forEach { group ->
                                val groupSubjects = subjectsByGroup[group.id].orEmpty()
                                ArchivedStageCard(
                                    group = group,
                                    subjects = groupSubjects,
                                    onRestoreGroup = {
                                        haptic.confirm()
                                        onSetGroupArchived(group.id, false)
                                    },
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(32.dp))
        }
    }

    if (showNewGroupDialog) {
        StageGroupNameDialog(
            title = "新建学习阶段",
            initialName = "",
            confirmLabel = "创建",
            onDismiss = { showNewGroupDialog = false },
            onConfirm = { name ->
                onAddStageGroup(name)
                showNewGroupDialog = false
            },
        )
    }

    renamingGroup?.let { group ->
        StageGroupNameDialog(
            title = "重命名阶段",
            initialName = group.name,
            confirmLabel = "保存",
            onDismiss = { renamingGroup = null },
            onConfirm = { name ->
                onRenameStageGroup(group, name)
                renamingGroup = null
            },
        )
    }

    archivingGroup?.let { group ->
        AlertDialog(
            onDismissRequest = { archivingGroup = null },
            containerColor = LuoBiColors.CardIvory,
            title = { Text("归档阶段「${group.name}」？", color = LuoBiColors.InkPrimary) },
            text = {
                Text(
                    "归档后，该阶段及下属科目将折叠收起，不再出现在首页与计时器中；但所有历史学习时长仍完整保留，随时可在分析页按阶段查看或在此恢复。",
                    color = LuoBiColors.InkSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        haptic.confirm()
                        onSetGroupArchived(group.id, true)
                        archivingGroup = null
                    },
                ) {
                    Text("一键归档", color = LuoBiColors.AccentPine, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { archivingGroup = null }) {
                    Text("取消", color = LuoBiColors.InkSecondary)
                }
            },
        )
    }

    subjectEditorTarget?.let { (editingSubject, defaultGroupId) ->
        SubjectEditorBottomSheet(
            editingSubject = editingSubject,
            allSubjects = subjects,
            activeGroups = activeGroups,
            defaultGroupId = defaultGroupId,
            onDismiss = { subjectEditorTarget = null },
            onCheckSessionCount = onCheckSubjectSessionCount,
            onSaveNew = { groupId, name, colorId, dailyMin, weeklyMin ->
                haptic.confirm()
                onAddSubject(groupId, name, colorId, dailyMin, weeklyMin)
                subjectEditorTarget = null
            },
            onSaveEdit = { updated ->
                haptic.confirm()
                onUpdateSubject(updated)
                subjectEditorTarget = null
            },
            onToggleArchive = { id, archived ->
                haptic.confirm()
                onSetSubjectArchived(id, archived)
                subjectEditorTarget = null
            },
            onDelete = { id ->
                onDeleteSubject(id)
                subjectEditorTarget = null
            },
        )
    }
}

@Composable
private fun StageGroupCard(
    group: SubjectGroupEntity,
    subjects: List<SubjectEntity>,
    isReorderMode: Boolean,
    canMoveGroupUp: Boolean,
    canMoveGroupDown: Boolean,
    onMoveGroupUp: () -> Unit,
    onMoveGroupDown: () -> Unit,
    onRenameGroup: () -> Unit,
    onArchiveGroup: () -> Unit,
    onAddSubject: () -> Unit,
    onEditSubject: (SubjectEntity) -> Unit,
    onMoveSubject: (Int, Int) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = LuoBiColors.CardIvory,
        border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(16.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(LuoBiColors.AccentPine),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = group.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = LuoBiColors.InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "${subjects.size} 科",
                        style = MaterialTheme.typography.labelSmall,
                        color = LuoBiColors.InkMuted,
                    )
                }

                if (isReorderMode) {
                    Row {
                        IconButton(
                            onClick = onMoveGroupUp,
                            enabled = canMoveGroupUp,
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowUp,
                                contentDescription = "阶段上移",
                                tint = if (canMoveGroupUp) LuoBiColors.AccentPine else LuoBiColors.DividerStroke,
                            )
                        }
                        IconButton(
                            onClick = onMoveGroupDown,
                            enabled = canMoveGroupDown,
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "阶段下移",
                                tint = if (canMoveGroupDown) LuoBiColors.AccentPine else LuoBiColors.DividerStroke,
                            )
                        }
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onRenameGroup,
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = "重命名阶段",
                                tint = LuoBiColors.InkSecondary,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                        IconButton(
                            onClick = onArchiveGroup,
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Archive,
                                contentDescription = "归档阶段",
                                tint = LuoBiColors.InkSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(color = LuoBiColors.DividerStroke.copy(alpha = 0.7f))

            if (subjects.isEmpty()) {
                Text(
                    text = "此阶段尚未添加科目",
                    style = MaterialTheme.typography.bodyMedium,
                    color = LuoBiColors.InkMuted,
                    modifier = Modifier.padding(vertical = 14.dp),
                )
            } else {
                subjects.forEachIndexed { idx, subject ->
                    val option = subjectColorOptionOf(subject.colorId)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .luobiPressFeedback(enabled = !isReorderMode) { onEditSubject(subject) }
                            .padding(vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(option.color),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = subject.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (subject.isArchived) LuoBiColors.InkMuted else LuoBiColors.InkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (subject.isArchived) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "已归档",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LuoBiColors.InkMuted,
                                    )
                                }
                            }
                            val goalSummary = buildGoalSummary(subject.dailyGoalMinutes, subject.weeklyGoalMinutes)
                            if (goalSummary != null) {
                                Text(
                                    text = goalSummary,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LuoBiColors.InkSecondary,
                                )
                            }
                        }

                        if (isReorderMode) {
                            Row {
                                IconButton(
                                    onClick = { onMoveSubject(idx, idx - 1) },
                                    enabled = idx > 0,
                                    modifier = Modifier.size(30.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowUp,
                                        contentDescription = "上移",
                                        tint = if (idx > 0) LuoBiColors.AccentPine else LuoBiColors.DividerStroke,
                                    )
                                }
                                IconButton(
                                    onClick = { onMoveSubject(idx, idx + 1) },
                                    enabled = idx < subjects.lastIndex,
                                    modifier = Modifier.size(30.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = "下移",
                                        tint = if (idx < subjects.lastIndex) LuoBiColors.AccentPine else LuoBiColors.DividerStroke,
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = option.name,
                                style = MaterialTheme.typography.labelSmall,
                                color = option.color,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(option.softBackground)
                                    .padding(horizontal = 7.dp, vertical = 3.dp),
                            )
                        }
                    }
                    if (idx < subjects.lastIndex) {
                        HorizontalDivider(color = LuoBiColors.DividerStroke.copy(alpha = 0.55f))
                    }
                }
            }

            if (!isReorderMode) {
                HorizontalDivider(color = LuoBiColors.DividerStroke.copy(alpha = 0.7f))
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .luobiPressFeedback(onClick = onAddSubject)
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = null,
                        tint = LuoBiColors.AccentPine,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "添加科目到此阶段",
                        style = MaterialTheme.typography.labelLarge,
                        color = LuoBiColors.AccentPine,
                    )
                }
            }
        }
    }
}

@Composable
private fun ArchivedStageCard(
    group: SubjectGroupEntity,
    subjects: List<SubjectEntity>,
    onRestoreGroup: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = LuoBiColors.CardIvory.copy(alpha = 0.78f),
        border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
    ) {
        Column(modifier = Modifier.padding(horizontal = 15.dp, vertical = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = group.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = LuoBiColors.InkSecondary,
                    )
                    Text(
                        text = "含 ${subjects.size} 门已归档科目",
                        style = MaterialTheme.typography.labelSmall,
                        color = LuoBiColors.InkMuted,
                    )
                }
                Surface(
                    modifier = Modifier.luobiPressFeedback(onClick = onRestoreGroup),
                    shape = RoundedCornerShape(999.dp),
                    color = LuoBiColors.AccentPineSoft,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Unarchive,
                            contentDescription = null,
                            tint = LuoBiColors.AccentPine,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "恢复阶段",
                            style = MaterialTheme.typography.labelMedium,
                            color = LuoBiColors.AccentPine,
                        )
                    }
                }
            }
            if (subjects.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    subjects.take(4).forEach { subject ->
                        val colorOpt = subjectColorOptionOf(subject.colorId)
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(LuoBiColors.SecondaryFill)
                                .padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(colorOpt.color.copy(alpha = 0.7f)),
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = subject.name,
                                style = MaterialTheme.typography.labelSmall,
                                color = LuoBiColors.InkSecondary,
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SubjectEditorBottomSheet(
    editingSubject: SubjectEntity?,
    allSubjects: List<SubjectEntity>,
    activeGroups: List<SubjectGroupEntity>,
    defaultGroupId: Long?,
    onDismiss: () -> Unit,
    onCheckSessionCount: suspend (Long) -> Int,
    onSaveNew: (groupId: Long?, name: String, colorId: String, dailyMin: Int, weeklyMin: Int) -> Unit,
    onSaveEdit: (SubjectEntity) -> Unit,
    onToggleArchive: (Long, Boolean) -> Unit,
    onDelete: (Long) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    // 计算其他科目已占用的颜色，禁止重复选择导致分析图表混淆；若全部色板均被占用则按「归档科目优先释放 → 全部放开」优雅兜底
    val otherSubjects = remember(allSubjects, editingSubject?.id) {
        allSubjects.filter { it.id != editingSubject?.id }
    }
    val allUsedColorOwners = remember(otherSubjects) {
        otherSubjects
            .sortedBy { it.isArchived } // 优先展示活跃科目名称
            .groupBy { it.colorId }
            .mapValues { (_, list) -> list.first() }
    }
    val activeUsedColorOwners = remember(otherSubjects) {
        otherSubjects
            .filter { !it.isArchived }
            .groupBy { it.colorId }
            .mapValues { (_, list) -> list.first() }
    }
    val hasUnusedAcrossAll = remember(allUsedColorOwners) {
        LuoBiSubjectPalette.any { it.id !in allUsedColorOwners }
    }
    val hasUnusedAcrossActive = remember(activeUsedColorOwners) {
        LuoBiSubjectPalette.any { it.id !in activeUsedColorOwners }
    }
    val lockedColorOwners = remember(allUsedColorOwners, activeUsedColorOwners, hasUnusedAcrossAll, hasUnusedAcrossActive) {
        when {
            hasUnusedAcrossAll -> allUsedColorOwners
            hasUnusedAcrossActive -> activeUsedColorOwners
            else -> emptyMap()
        }
    }
    val firstAvailableColorId = remember(lockedColorOwners) {
        LuoBiSubjectPalette.firstOrNull { it.id !in lockedColorOwners }?.id ?: LuoBiSubjectPalette.first().id
    }

    var name by remember { mutableStateOf(editingSubject?.name ?: "") }
    var selectedColorId by remember(editingSubject?.id, firstAvailableColorId) {
        mutableStateOf(editingSubject?.colorId ?: firstAvailableColorId)
    }
    var colorBlockedHint by remember { mutableStateOf<String?>(null) }
    var selectedGroupId by remember {
        mutableStateOf(editingSubject?.groupId ?: defaultGroupId ?: activeGroups.firstOrNull()?.id)
    }
    var dailyGoalText by remember {
        mutableStateOf(editingSubject?.dailyGoalMinutes?.takeIf { it > 0 }?.toString() ?: "")
    }
    var weeklyGoalHoursText by remember {
        mutableStateOf(
            editingSubject?.weeklyGoalMinutes?.takeIf { it > 0 }?.let { (it / 60).coerceAtLeast(1).toString() } ?: "",
        )
    }

    var sessionCount by remember { mutableStateOf(0) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(editingSubject?.id) {
        if (editingSubject != null) {
            sessionCount = onCheckSessionCount(editingSubject.id)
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
                .luobiSafeNavBarPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            Text(
                text = if (editingSubject == null) "新建科目" else "编辑科目",
                style = MaterialTheme.typography.titleLarge,
                color = LuoBiColors.InkPrimary,
            )

            Spacer(modifier = Modifier.height(14.dp))

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("科目名称") },
                placeholder = { Text("例如：高等数学、英语阅读、数据结构") },
                singleLine = true,
                colors = luobiOutlinedTextFieldColors(containerColor = LuoBiColors.CardIvory),
            )

            if (activeGroups.size > 1) {
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "所属阶段分组",
                    style = MaterialTheme.typography.labelLarge,
                    color = LuoBiColors.InkSecondary,
                )
                Spacer(modifier = Modifier.height(8.dp))
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(activeGroups, key = { it.id }) { group ->
                        val selected = selectedGroupId == group.id
                        Surface(
                            modifier = Modifier.luobiPressFeedback { selectedGroupId = group.id },
                            shape = RoundedCornerShape(999.dp),
                            color = if (selected) LuoBiColors.AccentPineSoft else LuoBiColors.CardIvory,
                            border = BorderStroke(
                                1.dp,
                                if (selected) LuoBiColors.AccentPine else LuoBiColors.DividerStroke,
                            ),
                        ) {
                            Text(
                                text = group.name,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) LuoBiColors.AccentPine else LuoBiColors.InkSecondary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 20 个高区分度手账专属色选择（4 行 × 5 列），已占用颜色不可重选
            val availableCount = LuoBiSubjectPalette.count { it.id !in lockedColorOwners || it.id == selectedColorId }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "手账专属色（${LuoBiSubjectPalette.size} 色）",
                    style = MaterialTheme.typography.labelLarge,
                    color = LuoBiColors.InkSecondary,
                )
                Text(
                    text = if (lockedColorOwners.isEmpty()) {
                        "全部已分配 · 可复用"
                    } else {
                        "不与已有科目重色 · 可选 $availableCount 色"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = LuoBiColors.InkMuted,
                )
            }
            Spacer(modifier = Modifier.height(10.dp))

            val colorRows = remember { LuoBiSubjectPalette.chunked(5) }
            colorRows.forEachIndexed { rowIdx, rowColors ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rowColors.forEach { option ->
                        val isSelected = selectedColorId == option.id
                        val occupiedBy = lockedColorOwners[option.id]
                        val isLocked = occupiedBy != null && !isSelected
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    when {
                                        isSelected -> option.softBackground
                                        isLocked -> LuoBiColors.SecondaryFill.copy(alpha = 0.55f)
                                        else -> LuoBiColors.CardIvory
                                    },
                                )
                                .border(
                                    width = if (isSelected) 1.5.dp else 1.dp,
                                    color = when {
                                        isSelected -> option.color
                                        isLocked -> LuoBiColors.DividerStroke.copy(alpha = 0.65f)
                                        else -> LuoBiColors.DividerStroke
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                )
                                .luobiPressFeedback {
                                    if (occupiedBy != null && !isSelected) {
                                        val archivePrefix = if (occupiedBy.isArchived) "已归档科目" else "科目"
                                        colorBlockedHint = "「${option.name}」已被$archivePrefix「${occupiedBy.name}」使用，请选择其他颜色以便分析区分"
                                    } else {
                                        selectedColorId = option.id
                                        colorBlockedHint = null
                                    }
                                }
                                .padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(if (isLocked) option.color.copy(alpha = 0.34f) else option.color),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = LuoBiColors.CardIvory,
                                        modifier = Modifier.size(14.dp),
                                    )
                                } else if (isLocked) {
                                    Icon(
                                        imageVector = Icons.Outlined.Lock,
                                        contentDescription = "已占用",
                                        tint = LuoBiColors.CardIvory.copy(alpha = 0.92f),
                                        modifier = Modifier.size(12.dp),
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (isLocked) "已用" else option.name,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = if (isLocked) 10.sp else MaterialTheme.typography.labelSmall.fontSize,
                                ),
                                color = when {
                                    isSelected -> option.color
                                    isLocked -> LuoBiColors.InkMuted.copy(alpha = 0.72f)
                                    else -> LuoBiColors.InkSecondary
                                },
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                modifier = Modifier.alpha(if (isLocked) 0.8f else 1f),
                            )
                        }
                    }
                    repeat(5 - rowColors.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
                if (rowIdx < colorRows.lastIndex) Spacer(modifier = Modifier.height(8.dp))
            }

            // 若当前编辑的历史科目与另一科目重色，或用户点击了已占用颜色，展示温和清晰的提示
            val legacyDuplicateOwner = lockedColorOwners[selectedColorId]
            val paletteNotice = colorBlockedHint ?: when {
                legacyDuplicateOwner != null ->
                    "当前颜色与「${legacyDuplicateOwner.name}」重复，建议切换为未占用颜色以便分析区分"
                !hasUnusedAcrossAll && hasUnusedAcrossActive ->
                    "20 色均已分配，当前已开放已归档科目的颜色供复用"
                else -> null
            }
            if (paletteNotice != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = paletteNotice,
                    style = MaterialTheme.typography.labelSmall,
                    color = LuoBiColors.StampVermilion,
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 可选目标时长
            Text(
                text = "目标时长（选填，留空则不设限制）",
                style = MaterialTheme.typography.labelLarge,
                color = LuoBiColors.InkSecondary,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = dailyGoalText,
                    onValueChange = { dailyGoalText = it.filter { ch -> ch.isDigit() }.take(3) },
                    modifier = Modifier.weight(1f),
                    label = { Text("每日目标（分）") },
                    placeholder = { Text("如 60") },
                    singleLine = true,
                    colors = luobiOutlinedTextFieldColors(containerColor = LuoBiColors.CardIvory),
                )
                OutlinedTextField(
                    value = weeklyGoalHoursText,
                    onValueChange = { weeklyGoalHoursText = it.filter { ch -> ch.isDigit() }.take(2) },
                    modifier = Modifier.weight(1f),
                    label = { Text("每周目标（小时）") },
                    placeholder = { Text("如 8") },
                    singleLine = true,
                    colors = luobiOutlinedTextFieldColors(containerColor = LuoBiColors.CardIvory),
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            val canSave = name.isNotBlank() && (editingSubject != null || selectedColorId !in lockedColorOwners)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .luobiPressFeedback(enabled = canSave) {
                        val dailyMin = dailyGoalText.toIntOrNull() ?: 0
                        val weeklyMin = (weeklyGoalHoursText.toIntOrNull() ?: 0) * 60
                        if (editingSubject == null) {
                            onSaveNew(selectedGroupId, name.trim(), selectedColorId, dailyMin, weeklyMin)
                        } else {
                            onSaveEdit(
                                editingSubject.copy(
                                    groupId = selectedGroupId ?: editingSubject.groupId,
                                    name = name.trim(),
                                    colorId = selectedColorId,
                                    dailyGoalMinutes = dailyMin,
                                    weeklyGoalMinutes = weeklyMin,
                                ),
                            )
                        }
                    },
                shape = RoundedCornerShape(14.dp),
                color = if (canSave) LuoBiColors.AccentPine else LuoBiColors.DividerStroke,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = if (editingSubject == null) "保存科目" else "更新科目",
                        style = MaterialTheme.typography.titleMedium,
                        color = LuoBiColors.CardIvory,
                    )
                }
            }

            if (editingSubject != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    TextButton(
                        onClick = { onToggleArchive(editingSubject.id, !editingSubject.isArchived) },
                    ) {
                        Text(
                            text = if (editingSubject.isArchived) "取消归档此科目" else "归档此科目（保留历史）",
                            color = LuoBiColors.InkSecondary,
                        )
                    }
                    TextButton(
                        onClick = {
                            scope.launch {
                                sessionCount = onCheckSessionCount(editingSubject.id)
                                showDeleteConfirm = true
                            }
                        },
                    ) {
                        Text("删除", color = LuoBiColors.StampVermilion)
                    }
                }
            }
        }
    }

    if (showDeleteConfirm && editingSubject != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = LuoBiColors.CardIvory,
            title = { Text("删除「${editingSubject.name}」？", color = LuoBiColors.InkPrimary) },
            text = {
                val msg = if (sessionCount > 0) {
                    "该科目已有 $sessionCount 条历史专注记录。更建议使用「归档」以保留完整统计数据；仍要删除吗？"
                } else {
                    "删除后将无法恢复，确认删除该科目吗？"
                }
                Text(msg, color = LuoBiColors.InkSecondary)
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete(editingSubject.id)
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
private fun StageGroupNameDialog(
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
                label = { Text("阶段名称") },
                placeholder = { Text("如：暑期强化阶段、大三下期末") },
                singleLine = true,
                colors = luobiOutlinedTextFieldColors(),
            )
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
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

private fun buildGoalSummary(dailyMin: Int, weeklyMin: Int): String? {
    val parts = buildList {
        if (dailyMin > 0) add("日目标 ${dailyMin}分")
        if (weeklyMin > 0) {
            val h = weeklyMin / 60
            val m = weeklyMin % 60
            add(if (m == 0) "周目标 ${h}小时" else "周目标 ${h}时${m}分")
        }
    }
    return if (parts.isEmpty()) null else parts.joinToString(" · ")
}
