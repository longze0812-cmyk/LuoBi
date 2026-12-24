package com.luobi.app.ui.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.luobi.app.data.local.GoalEntity
import com.luobi.app.data.repository.AppPreferencesState
import com.luobi.app.ui.motion.luobiPressFeedback
import com.luobi.app.ui.theme.LuoBiColors
import java.time.LocalDate
import java.time.temporal.ChronoUnit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsBottomSheet(
    prefs: AppPreferencesState,
    primaryGoal: GoalEntity?,
    hasAnyData: Boolean,
    onDismiss: () -> Unit,
    onUpdateDailyGoal: (Int) -> Unit,
    onUpdateHaptics: (Boolean) -> Unit,
    onSavePrimaryGoal: (title: String, targetDate: LocalDate, motto: String) -> Unit,
    onLoadDemoData: () -> Unit,
    onClearAllData: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current

    val notifGranted = remember(context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    var showGoalEditor by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }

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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "书房设置",
                    style = MaterialTheme.typography.titleLarge,
                    color = LuoBiColors.InkPrimary,
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "关闭",
                        tint = LuoBiColors.InkSecondary,
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 1. 每日全科专注目标
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = LuoBiColors.CardIvory,
                border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "今日全科专注目标",
                        style = MaterialTheme.typography.titleMedium,
                        color = LuoBiColors.InkPrimary,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    val currentGoalText = if (prefs.dailyGoalMinutes % 60 == 0) {
                        "${prefs.dailyGoalMinutes / 60}小时"
                    } else {
                        "${prefs.dailyGoalMinutes / 60}时${prefs.dailyGoalMinutes % 60}分"
                    }
                    Text(
                        text = "决定首页进度环的满环时长（当前 $currentGoalText）",
                        style = MaterialTheme.typography.labelMedium,
                        color = LuoBiColors.InkSecondary,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    val presets = listOf(120 to "2小时", 180 to "3小时", 240 to "4小时", 360 to "6小时", 480 to "8小时")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        presets.forEach { (mins, label) ->
                            val selected = prefs.dailyGoalMinutes == mins
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) LuoBiColors.AccentPine else LuoBiColors.SecondaryFill)
                                    .luobiPressFeedback { onUpdateDailyGoal(mins) }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) LuoBiColors.CardIvory else LuoBiColors.InkSecondary,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 2. 主目标倒计时设置
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .luobiPressFeedback { showGoalEditor = true },
                shape = RoundedCornerShape(18.dp),
                color = LuoBiColors.CardIvory,
                border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "首页主目标倒计时",
                            style = MaterialTheme.typography.titleMedium,
                            color = LuoBiColors.InkPrimary,
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        val desc = if (primaryGoal != null) {
                            val daysLeft = ChronoUnit.DAYS.between(
                                LocalDate.now(),
                                LocalDate.ofEpochDay(primaryGoal.targetDateEpochDay),
                            ).coerceAtLeast(0L)
                            "${primaryGoal.title} · 还有 $daysLeft 天"
                        } else {
                            "未设定目标，点击添加"
                        }
                        Text(
                            text = desc,
                            style = MaterialTheme.typography.labelMedium,
                            color = LuoBiColors.InkSecondary,
                        )
                    }
                    Text(
                        text = "编辑",
                        style = MaterialTheme.typography.labelLarge,
                        color = LuoBiColors.AccentPine,
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 3. 触觉震动与通知权限
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = LuoBiColors.CardIvory,
                border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "关键节点触觉轻震",
                                style = MaterialTheme.typography.bodyLarge,
                                color = LuoBiColors.InkPrimary,
                            )
                            Text(
                                text = "勾选待办、折线图滑动刻度与复盘落印时的轻反馈",
                                style = MaterialTheme.typography.labelSmall,
                                color = LuoBiColors.InkSecondary,
                            )
                        }
                        Switch(
                            checked = prefs.hapticsEnabled,
                            onCheckedChange = onUpdateHaptics,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = LuoBiColors.CardIvory,
                                checkedTrackColor = LuoBiColors.AccentPine,
                                uncheckedTrackColor = LuoBiColors.SecondaryFill,
                            ),
                        )
                    }

                    HorizontalDivider(color = LuoBiColors.DividerStroke.copy(alpha = 0.7f))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.NotificationsActive,
                                contentDescription = null,
                                tint = if (notifGranted) LuoBiColors.AccentPine else LuoBiColors.StampVermilion,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "通知栏计时常驻（Android 15）",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = LuoBiColors.InkPrimary,
                                )
                                Text(
                                    text = if (notifGranted) {
                                        "已授权，切后台与息屏时通知栏实时显示走时"
                                    } else {
                                        "未开启；开启后可常驻通知栏并提升后台稳定性"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LuoBiColors.InkSecondary,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        TextButton(
                            onClick = {
                                if (!notifGranted) {
                                    onRequestNotificationPermission()
                                } else {
                                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                        data = Uri.fromParts("package", context.packageName, null)
                                    }
                                    context.startActivity(intent)
                                }
                            },
                        ) {
                            Text(
                                text = if (notifGranted) "系统设置" else "去授权",
                                color = LuoBiColors.AccentPine,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 4. 演示数据开关（方便验收与测试全部图表/空状态）
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = LuoBiColors.CardIvory,
                border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.Science,
                            contentDescription = null,
                            tint = LuoBiColors.AccentPine,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "体验与测试数据",
                            style = MaterialTheme.typography.titleMedium,
                            color = LuoBiColors.InkPrimary,
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "可一键载入含阶段分组、近两月时长记录、带示意图待办、复盘与卡点池的演示数据，随时一键清空并清理私有目录照片回归纯净空状态。",
                        style = MaterialTheme.typography.labelMedium,
                        color = LuoBiColors.InkSecondary,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .luobiPressFeedback {
                                    onLoadDemoData()
                                    onDismiss()
                                },
                            shape = RoundedCornerShape(12.dp),
                            color = LuoBiColors.AccentPineSoft,
                            border = BorderStroke(1.dp, LuoBiColors.AccentPine.copy(alpha = 0.35f)),
                        ) {
                            Box(
                                modifier = Modifier.padding(vertical = 11.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "载入演示数据",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = LuoBiColors.AccentPine,
                                )
                            }
                        }

                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .luobiPressFeedback(enabled = hasAnyData) { showClearConfirm = true },
                            shape = RoundedCornerShape(12.dp),
                            color = if (hasAnyData) LuoBiColors.StampVermilionSoft else LuoBiColors.SecondaryFill,
                            border = BorderStroke(
                                1.dp,
                                if (hasAnyData) LuoBiColors.StampVermilion.copy(alpha = 0.35f) else LuoBiColors.DividerStroke,
                            ),
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteSweep,
                                    contentDescription = null,
                                    tint = if (hasAnyData) LuoBiColors.StampVermilion else LuoBiColors.InkMuted,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "清空全部数据",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (hasAnyData) LuoBiColors.StampVermilion else LuoBiColors.InkMuted,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showGoalEditor) {
        GoalEditDialog(
            currentGoal = primaryGoal,
            currentMotto = prefs.goalMotto,
            onDismiss = { showGoalEditor = false },
            onSave = { title, daysFromToday, motto ->
                onSavePrimaryGoal(title, LocalDate.now().plusDays(daysFromToday.toLong()), motto)
                showGoalEditor = false
            },
        )
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = LuoBiColors.CardIvory,
            title = { Text("清空本地全部数据？", color = LuoBiColors.InkPrimary) },
            text = {
                Text(
                    "将清除当前所有科目、专注时长、待办及本地照片文件、闪念、每日/周复盘、卡点池与目标记录，恢复为纯净空状态。此操作不可撤销。",
                    color = LuoBiColors.InkSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        onClearAllData()
                        onDismiss()
                    },
                ) {
                    Text("确认清空", color = LuoBiColors.StampVermilion, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("取消", color = LuoBiColors.InkSecondary)
                }
            },
        )
    }
}

@Composable
fun GoalEditDialog(
    currentGoal: GoalEntity?,
    currentMotto: String,
    onDismiss: () -> Unit,
    onSave: (title: String, daysFromToday: Int, motto: String) -> Unit,
) {
    val initialDays = if (currentGoal != null) {
        ChronoUnit.DAYS.between(
            LocalDate.now(),
            LocalDate.ofEpochDay(currentGoal.targetDateEpochDay),
        ).coerceAtLeast(1L).toInt()
    } else {
        128
    }

    var title by remember { mutableStateOf(currentGoal?.title ?: "考研初试") }
    var daysText by remember { mutableStateOf(initialDays.toString()) }
    var motto by remember { mutableStateOf(currentMotto.ifBlank { "静水流深，一日一进" }) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LuoBiColors.CardIvory,
        title = { Text("设置主目标倒计时", color = LuoBiColors.InkPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("目标名称") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LuoBiColors.AccentPine,
                        unfocusedBorderColor = LuoBiColors.DividerStroke,
                    ),
                )
                OutlinedTextField(
                    value = daysText,
                    onValueChange = { input -> daysText = input.filter { it.isDigit() }.take(4) },
                    label = { Text("距今还有几天") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LuoBiColors.AccentPine,
                        unfocusedBorderColor = LuoBiColors.DividerStroke,
                    ),
                )
                OutlinedTextField(
                    value = motto,
                    onValueChange = { motto = it },
                    label = { Text("一句自勉") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LuoBiColors.AccentPine,
                        unfocusedBorderColor = LuoBiColors.DividerStroke,
                    ),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank() && (daysText.toIntOrNull() ?: 0) > 0,
                onClick = {
                    onSave(title.trim(), (daysText.toIntOrNull() ?: 30).coerceIn(1, 3650), motto.trim())
                },
            ) {
                Text("保存", color = LuoBiColors.AccentPine, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = LuoBiColors.InkSecondary)
            }
        },
    )
}
