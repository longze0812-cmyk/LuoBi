package com.luobi.app.ui.calendar

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.luobi.app.data.local.DailyNoteEntity
import com.luobi.app.data.local.DailyReviewEntity
import com.luobi.app.data.local.PhotoAttachmentEntity
import com.luobi.app.data.local.StuckPointEntity
import com.luobi.app.data.local.StudySessionEntity
import com.luobi.app.data.local.SubjectEntity
import com.luobi.app.data.local.TodoEntity
import com.luobi.app.data.local.WeeklyReviewEntity
import com.luobi.app.data.repository.DeletedStuckPointSnapshot
import com.luobi.app.data.repository.DeletedTodoSnapshot
import com.luobi.app.ui.motion.LuoBiMotion
import com.luobi.app.ui.motion.luobiPressFeedback
import com.luobi.app.ui.motion.rememberLuoBiHaptic
import com.luobi.app.ui.motion.rememberReduceMotion
import com.luobi.app.ui.theme.LuoBiColors
import kotlinx.coroutines.launch
import java.time.LocalDate

enum class CalendarSubTab(val label: String) {
    SCHEDULE("日程"),
    WEEKLY_REVIEW("复盘"),
    STUCK_POINTS("卡点"),
}

@Composable
fun CalendarHubScreen(
    activeSubjects: List<SubjectEntity>,
    allSubjectsMap: Map<Long, SubjectEntity>,
    allSessions: List<StudySessionEntity>,
    allTodos: List<TodoEntity>,
    allPhotos: List<PhotoAttachmentEntity>,
    allDailyReviews: List<DailyReviewEntity>,
    allNotes: List<DailyNoteEntity>,
    allStuckPoints: List<StuckPointEntity>,
    allWeeklyReviews: List<WeeklyReviewEntity>,
    hapticsEnabled: Boolean,
    onOpenAllTodos: () -> Unit,
    onOpenTodoEditor: (TodoEntity?, LocalDate) -> Unit,
    onToggleTodoDone: (TodoEntity) -> Unit,
    onDeferTodo: (TodoEntity, LocalDate) -> Unit,
    onDeleteTodoWithSnapshot: suspend (Long) -> DeletedTodoSnapshot?,
    onRestoreDeletedTodo: suspend (DeletedTodoSnapshot) -> Unit,
    onFinalizeDeletedPhotoFiles: suspend (List<String>) -> Unit,
    onOpenPhotoViewer: (List<String>, Int, ((String) -> Unit)?) -> Unit,
    onOpenDailyReview: (LocalDate) -> Unit,
    onStartFocusForDate: (LocalDate) -> Unit,
    onAddSparkNote: (String, LocalDate) -> Unit,
    onConvertNoteToTodo: suspend (DailyNoteEntity) -> Unit,
    onConvertNoteToStuckPoint: suspend (DailyNoteEntity) -> Unit,
    onDeleteSparkNote: suspend (DailyNoteEntity) -> Unit,
    onRestoreSparkNote: suspend (DailyNoteEntity) -> Unit,
    onSaveStuckPoint: suspend (
        existing: StuckPointEntity?,
        content: String,
        subjectId: Long?,
        detailNote: String,
        causeAndSolution: String,
        isResolved: Boolean,
        keptPhotoPaths: List<String>,
        removedPhotoPaths: List<String>,
    ) -> Unit,
    onImportPhotos: suspend (List<android.net.Uri>) -> List<String>,
    onToggleStuckPointResolved: suspend (StuckPointEntity, Boolean) -> Unit,
    onDeleteStuckPointWithSnapshot: suspend (Long) -> DeletedStuckPointSnapshot?,
    onRestoreDeletedStuckPoint: suspend (DeletedStuckPointSnapshot) -> Unit,
    onSaveWeeklyReview: suspend (LocalDate, String, String, String) -> Unit,
    onLoadDemoData: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptic = rememberLuoBiHaptic(enabled = hapticsEnabled)
    val reduceMotion = rememberReduceMotion()
    val snackbarHostState = remember { SnackbarHostState() }

    var activeSubTab by remember { mutableStateOf(CalendarSubTab.SCHEDULE) }
    var selectedDate by remember { mutableStateOf(LocalDate.now()) }
    val unresolvedCount = remember(allStuckPoints) { allStuckPoints.count { !it.isResolved } }

    fun showToast(message: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(
                message = message,
                duration = SnackbarDuration.Short,
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LuoBiColors.PaperBackground),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Spacer(modifier = Modifier.height(10.dp))

            // 顶部栏：标题 + 全部待办快捷入口
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = "日历",
                        style = MaterialTheme.typography.headlineMedium,
                        color = LuoBiColors.InkPrimary,
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "日程联动 · 每日/周复盘 · 待解卡点池",
                        style = MaterialTheme.typography.labelMedium,
                        color = LuoBiColors.InkSecondary,
                    )
                }

                Surface(
                    modifier = Modifier.luobiPressFeedback(onClick = onOpenAllTodos),
                    shape = RoundedCornerShape(999.dp),
                    color = LuoBiColors.CardIvory,
                    border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Checklist,
                            contentDescription = "全部待办",
                            tint = LuoBiColors.AccentPine,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "全部待办",
                            style = MaterialTheme.typography.labelMedium,
                            color = LuoBiColors.InkPrimary,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 顶部分段胶囊切换：日程 | 复盘 | 卡点（沿用分析/计时页暖纸胶囊风格）
            Box(modifier = Modifier.padding(horizontal = 20.dp)) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = LuoBiColors.SecondaryFill,
                    border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                ) {
                    Row(modifier = Modifier.padding(3.dp)) {
                        CalendarSubTab.entries.forEach { tab ->
                            val selected = activeSubTab == tab
                            val label = if (tab == CalendarSubTab.STUCK_POINTS && unresolvedCount > 0) {
                                "${tab.label} $unresolvedCount"
                            } else {
                                tab.label
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(if (selected) LuoBiColors.CardIvory else Color.Transparent)
                                    .luobiPressFeedback {
                                        haptic.confirm()
                                        activeSubTab = tab
                                    }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) LuoBiColors.AccentPine else LuoBiColors.InkSecondary,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Crossfade(
                targetState = activeSubTab,
                animationSpec = LuoBiMotion.pageSpec(reduceMotion = reduceMotion),
                label = "calendar_sub_tab",
                modifier = Modifier.weight(1f),
            ) { subTab ->
                when (subTab) {
                    CalendarSubTab.SCHEDULE -> CalendarScheduleTab(
                        selectedDate = selectedDate,
                        onSelectDate = { selectedDate = it },
                        allSubjectsMap = allSubjectsMap,
                        allSessions = allSessions,
                        allTodos = allTodos,
                        allPhotos = allPhotos,
                        allDailyReviews = allDailyReviews,
                        allNotes = allNotes,
                        hapticsEnabled = hapticsEnabled,
                        onOpenTodoEditor = onOpenTodoEditor,
                        onToggleTodoDone = onToggleTodoDone,
                        onDeferTodo = { todo, target ->
                            onDeferTodo(todo, target)
                            val targetName = if (target == LocalDate.now()) "今天" else "明天"
                            showToast("已顺延至$targetName")
                        },
                        onDeleteTodo = { todo ->
                            scope.launch {
                                val snapshot = onDeleteTodoWithSnapshot(todo.id) ?: return@launch
                                snackbarHostState.currentSnackbarData?.dismiss()
                                val res = snackbarHostState.showSnackbar(
                                    message = "已删除待办",
                                    actionLabel = "撤销",
                                    duration = SnackbarDuration.Short,
                                )
                                if (res == SnackbarResult.ActionPerformed) {
                                    onRestoreDeletedTodo(snapshot)
                                } else {
                                    onFinalizeDeletedPhotoFiles(snapshot.photos.map { it.relativePath })
                                }
                            }
                        },
                        onOpenPhotoViewer = onOpenPhotoViewer,
                        onOpenDailyReview = onOpenDailyReview,
                        onStartFocusForDate = onStartFocusForDate,
                        onAddSparkNote = onAddSparkNote,
                        onConvertNoteToTodo = { note ->
                            scope.launch {
                                onConvertNoteToTodo(note)
                                showToast("已转为当日待办")
                            }
                        },
                        onConvertNoteToStuckPoint = { note ->
                            scope.launch {
                                onConvertNoteToStuckPoint(note)
                                showToast("已加入待解卡点池")
                            }
                        },
                        onDeleteSparkNote = { note ->
                            scope.launch {
                                onDeleteSparkNote(note)
                                snackbarHostState.currentSnackbarData?.dismiss()
                                val res = snackbarHostState.showSnackbar(
                                    message = "已删除闪念",
                                    actionLabel = "撤销",
                                    duration = SnackbarDuration.Short,
                                )
                                if (res == SnackbarResult.ActionPerformed) {
                                    onRestoreSparkNote(note)
                                }
                            }
                        },
                        onLoadDemoData = onLoadDemoData,
                    )

                    CalendarSubTab.WEEKLY_REVIEW -> WeeklyReviewTab(
                        allSubjectsMap = allSubjectsMap,
                        allSessions = allSessions,
                        allTodos = allTodos,
                        allPhotos = allPhotos,
                        allDailyReviews = allDailyReviews,
                        allStuckPoints = allStuckPoints,
                        allWeeklyReviews = allWeeklyReviews,
                        hapticsEnabled = hapticsEnabled,
                        onSaveWeeklyReview = { weekStart, highlights, blockers, nextPlan ->
                            scope.launch {
                                onSaveWeeklyReview(weekStart, highlights, blockers, nextPlan)
                            }
                        },
                        onOpenPhotoViewer = onOpenPhotoViewer,
                        onOpenDailyReview = onOpenDailyReview,
                        onCopiedToast = { showToast("已复制本周复盘纯文字") },
                        onLoadDemoData = onLoadDemoData,
                    )

                    CalendarSubTab.STUCK_POINTS -> StuckPointsTab(
                        activeSubjects = activeSubjects,
                        allSubjectsMap = allSubjectsMap,
                        allStuckPoints = allStuckPoints,
                        allPhotos = allPhotos,
                        hapticsEnabled = hapticsEnabled,
                        onImportPhotos = onImportPhotos,
                        onSaveStuckPoint = { existing, content, subjectId, note, solution, resolved, kept, removed ->
                            scope.launch {
                                onSaveStuckPoint(existing, content, subjectId, note, solution, resolved, kept, removed)
                            }
                        },
                        onResolveWithUndo = { item ->
                            scope.launch {
                                onToggleStuckPointResolved(item, true)
                                snackbarHostState.currentSnackbarData?.dismiss()
                                val res = snackbarHostState.showSnackbar(
                                    message = "已标记为解决，归入已解决栏",
                                    actionLabel = "撤销",
                                    duration = SnackbarDuration.Short,
                                )
                                if (res == SnackbarResult.ActionPerformed) {
                                    onToggleStuckPointResolved(item, false)
                                }
                            }
                        },
                        onReopenStuckPoint = { item ->
                            scope.launch {
                                onToggleStuckPointResolved(item, false)
                                showToast("已移回待解卡点")
                            }
                        },
                        onJumpToSourceDate = { date ->
                            selectedDate = date
                            activeSubTab = CalendarSubTab.SCHEDULE
                        },
                        onDeleteStuckPoint = { item ->
                            scope.launch {
                                val snapshot = onDeleteStuckPointWithSnapshot(item.id) ?: return@launch
                                snackbarHostState.currentSnackbarData?.dismiss()
                                val res = snackbarHostState.showSnackbar(
                                    message = "已删除卡点记录",
                                    actionLabel = "撤销",
                                    duration = SnackbarDuration.Short,
                                )
                                if (res == SnackbarResult.ActionPerformed) {
                                    onRestoreDeletedStuckPoint(snapshot)
                                } else {
                                    onFinalizeDeletedPhotoFiles(snapshot.photos.map { it.relativePath })
                                }
                            }
                        },
                        onOpenPhotoViewer = onOpenPhotoViewer,
                        onLoadDemoData = onLoadDemoData,
                    )
                }
            }
        }

        // 高对比度暖墨底部轻提示（支持撤销动作）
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
                Text(
                    text = data.visuals.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = LuoBiColors.CardIvory,
                )
            }
        }
    }
}
