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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.luobi.app.BuildConfig
import com.luobi.app.data.backup.BackupInspectResult
import com.luobi.app.data.backup.BackupRestoreManager
import com.luobi.app.data.local.GoalEntity
import com.luobi.app.data.local.LocalResourceManager
import com.luobi.app.data.repository.AppPreferencesState
import com.luobi.app.data.repository.LocalStorageStats
import com.luobi.app.security.BiometricAuthHelper
import com.luobi.app.security.findFragmentActivity
import com.luobi.app.ui.motion.luobiPressFeedback
import com.luobi.app.ui.motion.rememberLuoBiHaptic
import com.luobi.app.ui.resources.VaultChangePassphraseDialog
import com.luobi.app.ui.theme.LuoBiColors
import com.luobi.app.ui.theme.tabular
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * 阶段 4 完整版「书房设置」全屏页：
 * - 一键导出 .zip 备份 / 从 .zip 校验并恢复（SAF）
 * - 私密锁管理（设置/立即上锁、生物识别开关、后台自动上锁时长、验旧改主口令重加密）
 * - 晚间复盘提示开关与时间设置、超 7 天备份提醒开关、触觉震动开关
 * - 每日全科专注目标、首页主目标倒计时、Android 15 通知栏常驻权限
 * - 清理缓存/孤立文件、体验演示数据/清空全部数据、版本号
 */
@Composable
fun SettingsScreen(
    prefs: AppPreferencesState,
    primaryGoal: GoalEntity?,
    hasAnyData: Boolean,
    isVaultUnlocked: Boolean,
    isBackupBusy: Boolean,
    pendingRestorePreview: BackupInspectResult?,
    externalToast: String?,
    onConsumeExternalToast: () -> Unit,
    onBack: () -> Unit,
    onUpdateDailyGoal: (Int) -> Unit,
    onUpdateHaptics: (Boolean) -> Unit,
    onUpdateEveningReminder: (enabled: Boolean, hour: Int, minute: Int) -> Unit,
    onUpdateBackupReminder: (Boolean) -> Unit,
    onOpenGoalScreen: () -> Unit,
    onSavePrimaryGoal: (title: String, targetDate: LocalDate, motto: String) -> Unit,
    onRequestExportBackup: () -> Unit,
    onRequestImportBackup: () -> Unit,
    onConfirmRestoreBackup: () -> Unit,
    onCancelRestoreBackup: () -> Unit,
    onRequestVaultSetupOrUnlock: (onUnlocked: () -> Unit) -> Unit,
    onLockVaultNow: () -> Unit,
    onSetVaultBiometricEnabled: suspend (Boolean) -> Boolean,
    onSetVaultAutoLockSeconds: (Int) -> Unit,
    onChangeVaultPassphrase: suspend (oldPass: String, newPass: String) -> Result<Int>,
    onLoadStorageStats: suspend () -> LocalStorageStats,
    onCleanCacheAndOrphans: suspend () -> Long,
    onLoadDemoData: () -> Unit,
    onClearAllData: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = rememberLuoBiHaptic(enabled = prefs.hapticsEnabled)
    val snackbarHostState = remember { SnackbarHostState() }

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
    val deviceSupportsBiometric = remember(context) { BiometricAuthHelper.canUseBiometric(context) }

    var storageStats by remember { mutableStateOf<LocalStorageStats?>(null) }
    var showGoalEditor by remember { mutableStateOf(false) }
    var showLoadDemoConfirm by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var showReminderTimeDialog by remember { mutableStateOf(false) }
    var showChangePassDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        storageStats = onLoadStorageStats()
    }

    LaunchedEffect(externalToast) {
        if (externalToast != null) {
            snackbarHostState.showSnackbar(externalToast)
            onConsumeExternalToast()
            storageStats = onLoadStorageStats()
        }
    }

    val isBackupOverdue = remember(prefs.lastBackupMillis, prefs.backupReminderEnabled, hasAnyData) {
        if (!prefs.backupReminderEnabled || !hasAnyData) false
        else if (prefs.lastBackupMillis <= 0L) true
        else (System.currentTimeMillis() - prefs.lastBackupMillis) >= 7L * 24L * 3600L * 1000L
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
                    .padding(horizontal = 10.dp, vertical = 10.dp),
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
                            text = "书房设置",
                            style = MaterialTheme.typography.titleLarge,
                            color = LuoBiColors.InkPrimary,
                        )
                        Text(
                            text = "纯本地离线 · 数据完全归你掌控",
                            style = MaterialTheme.typography.labelSmall,
                            color = LuoBiColors.InkSecondary,
                        )
                    }
                }
                if (isBackupBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .padding(end = 14.dp)
                            .size(20.dp),
                        strokeWidth = 2.dp,
                        color = LuoBiColors.AccentPine,
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
            ) {
                // =========================================================
                // 1. 本地 .zip 一键备份与恢复（核心保障）
                // =========================================================
                SettingsSectionHeader("本地备份与换机恢复")
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = LuoBiColors.CardIvory,
                    border = BorderStroke(
                        1.dp,
                        if (isBackupOverdue) LuoBiColors.StampVermilion.copy(alpha = 0.4f) else LuoBiColors.DividerStroke,
                    ),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Outlined.Archive,
                                    contentDescription = null,
                                    tint = LuoBiColors.AccentPine,
                                    modifier = Modifier.size(19.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = ".zip 全量备份包",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = LuoBiColors.InkPrimary,
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (isBackupOverdue) LuoBiColors.StampVermilionSoft else LuoBiColors.AccentPineSoft,
                            ) {
                                Text(
                                    text = if (prefs.lastBackupMillis > 0L) {
                                        if (isBackupOverdue) "已超 7 天未备份" else "已备份"
                                    } else {
                                        "尚未备份"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isBackupOverdue) LuoBiColors.StampVermilion else LuoBiColors.AccentPine,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "完整打包数据库（目标/科目/专注/待办/复盘/卡点/加密私密数据）、全部待办与卡点照片、导入的 PDF/Word 文档及偏好设置；换机后凭同一主口令即可解密还原。",
                            style = MaterialTheme.typography.labelMedium,
                            color = LuoBiColors.InkSecondary,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "上次备份：${BackupRestoreManager.formatBackupTime(prefs.lastBackupMillis)}",
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = LuoBiColors.InkMuted,
                        )

                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .luobiPressFeedback(enabled = !isBackupBusy) {
                                        haptic.confirm()
                                        onRequestExportBackup()
                                    },
                                shape = RoundedCornerShape(12.dp),
                                color = LuoBiColors.AccentPine,
                            ) {
                                Row(
                                    modifier = Modifier.padding(vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Archive,
                                        contentDescription = null,
                                        tint = LuoBiColors.CardIvory,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = "一键导出备份",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = LuoBiColors.CardIvory,
                                    )
                                }
                            }

                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .luobiPressFeedback(enabled = !isBackupBusy) {
                                        haptic.confirm()
                                        onRequestImportBackup()
                                    },
                                shape = RoundedCornerShape(12.dp),
                                color = LuoBiColors.AccentPineSoft,
                                border = BorderStroke(1.dp, LuoBiColors.AccentPine.copy(alpha = 0.4f)),
                            ) {
                                Row(
                                    modifier = Modifier.padding(vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.CloudDownload,
                                        contentDescription = null,
                                        tint = LuoBiColors.AccentPine,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = "从备份恢复",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = LuoBiColors.AccentPine,
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(color = LuoBiColors.DividerStroke.copy(alpha = 0.65f))
                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "备份提醒（超 7 天轻提示）",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = LuoBiColors.InkPrimary,
                                )
                                Text(
                                    text = "超过 7 天未导出备份时温和提醒，避免换机遗漏",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LuoBiColors.InkSecondary,
                                )
                            }
                            Switch(
                                checked = prefs.backupReminderEnabled,
                                onCheckedChange = onUpdateBackupReminder,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = LuoBiColors.CardIvory,
                                    checkedTrackColor = LuoBiColors.AccentPine,
                                    uncheckedTrackColor = LuoBiColors.SecondaryFill,
                                ),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // =========================================================
                // 2. 私密锁管理（独立主口令、生物识别、自动上锁、验旧改密）
                // =========================================================
                SettingsSectionHeader("私密锁与本地安全")
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = LuoBiColors.CardIvory,
                    border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Shield,
                                    contentDescription = null,
                                    tint = if (prefs.hasVaultPassphrase) LuoBiColors.AccentPine else LuoBiColors.InkSecondary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(9.dp))
                                Column {
                                    Text(
                                        text = when {
                                            !prefs.hasVaultPassphrase -> "私密主口令（未启用）"
                                            isVaultUnlocked -> "私密锁已启用 · 当前已解锁"
                                            else -> "私密锁已启用 · 当前已上锁"
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = LuoBiColors.InkPrimary,
                                    )
                                    Text(
                                        text = "PBKDF2 + AES-256-GCM 独立加密，换机可还原",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LuoBiColors.InkSecondary,
                                    )
                                }
                            }
                            Surface(
                                modifier = Modifier.luobiPressFeedback {
                                    haptic.confirm()
                                    if (!prefs.hasVaultPassphrase) {
                                        onRequestVaultSetupOrUnlock {
                                            scope.launch { snackbarHostState.showSnackbar("私密主口令已启用") }
                                        }
                                    } else if (isVaultUnlocked) {
                                        onLockVaultNow()
                                        scope.launch { snackbarHostState.showSnackbar("已立即上锁并清空内存密钥") }
                                    } else {
                                        onRequestVaultSetupOrUnlock {
                                            scope.launch { snackbarHostState.showSnackbar("私密锁已解锁") }
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = if (isVaultUnlocked) LuoBiColors.StampVermilionSoft else LuoBiColors.AccentPineSoft,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = if (isVaultUnlocked) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                                        contentDescription = null,
                                        tint = if (isVaultUnlocked) LuoBiColors.StampVermilion else LuoBiColors.AccentPine,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = when {
                                            !prefs.hasVaultPassphrase -> "去设置"
                                            isVaultUnlocked -> "立即上锁"
                                            else -> "去解锁"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isVaultUnlocked) LuoBiColors.StampVermilion else LuoBiColors.AccentPine,
                                    )
                                }
                            }
                        }

                        if (prefs.hasVaultPassphrase) {
                            Spacer(modifier = Modifier.height(12.dp))
                            HorizontalDivider(color = LuoBiColors.DividerStroke.copy(alpha = 0.65f))
                            Spacer(modifier = Modifier.height(10.dp))

                            // 生物识别快捷解锁开关
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Fingerprint,
                                        contentDescription = null,
                                        tint = LuoBiColors.AccentPine,
                                        modifier = Modifier.size(19.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text(
                                            text = "指纹 / 面容快捷解锁",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = LuoBiColors.InkPrimary,
                                        )
                                        Text(
                                            text = if (deviceSupportsBiometric) {
                                                "仅用于本机便捷解锁，换机仍凭主口令还原"
                                            } else {
                                                "当前设备未开启生物识别或锁屏密码"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = LuoBiColors.InkSecondary,
                                        )
                                    }
                                }
                                Switch(
                                    enabled = deviceSupportsBiometric,
                                    checked = prefs.vaultBiometricEnabled,
                                    onCheckedChange = { wantEnable ->
                                        if (!wantEnable) {
                                            scope.launch {
                                                onSetVaultBiometricEnabled(false)
                                                snackbarHostState.showSnackbar("已关闭生物识别快捷解锁")
                                            }
                                        } else {
                                            fun runBioEnroll() {
                                                val act = context.findFragmentActivity()
                                                if (act != null) {
                                                    BiometricAuthHelper.authenticate(
                                                        activity = act,
                                                        title = "验证身份以开启快捷解锁",
                                                        subtitle = "验证通过后即可使用指纹/面容快速解锁私密资料",
                                                        onSuccess = {
                                                            scope.launch {
                                                                val ok = onSetVaultBiometricEnabled(true)
                                                                snackbarHostState.showSnackbar(
                                                                    if (ok) "已开启生物识别快捷解锁" else "开启失败，请重试",
                                                                )
                                                            }
                                                        },
                                                        onError = { err ->
                                                            scope.launch { snackbarHostState.showSnackbar(err) }
                                                        },
                                                    )
                                                }
                                            }
                                            if (isVaultUnlocked) {
                                                runBioEnroll()
                                            } else {
                                                onRequestVaultSetupOrUnlock { runBioEnroll() }
                                            }
                                        }
                                    },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = LuoBiColors.CardIvory,
                                        checkedTrackColor = LuoBiColors.AccentPine,
                                        uncheckedTrackColor = LuoBiColors.SecondaryFill,
                                    ),
                                )
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                            HorizontalDivider(color = LuoBiColors.DividerStroke.copy(alpha = 0.65f))
                            Spacer(modifier = Modifier.height(10.dp))

                            // 后台自动上锁时长
                            Text(
                                text = "切后台自动上锁时长",
                                style = MaterialTheme.typography.bodyMedium,
                                color = LuoBiColors.InkPrimary,
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = "离开应用超过设定时长后，自动清空内存密钥并重新上锁",
                                style = MaterialTheme.typography.labelSmall,
                                color = LuoBiColors.InkSecondary,
                            )
                            Spacer(modifier = Modifier.height(9.dp))
                            val lockOptions = listOf(
                                0 to "立即",
                                60 to "1分",
                                180 to "3分",
                                300 to "5分",
                                900 to "15分",
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                lockOptions.forEach { (sec, label) ->
                                    val selected = prefs.vaultAutoLockSeconds == sec
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(if (selected) LuoBiColors.AccentPine else LuoBiColors.SecondaryFill)
                                            .luobiPressFeedback {
                                                haptic.confirm()
                                                onSetVaultAutoLockSeconds(sec)
                                            }
                                            .padding(vertical = 7.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelSmall.tabular(),
                                            color = if (selected) LuoBiColors.CardIvory else LuoBiColors.InkSecondary,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))
                            HorizontalDivider(color = LuoBiColors.DividerStroke.copy(alpha = 0.65f))
                            Spacer(modifier = Modifier.height(8.dp))

                            // 验旧改主口令并全量重加密
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .luobiPressFeedback { showChangePassDialog = true }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Outlined.Key,
                                        contentDescription = null,
                                        tint = LuoBiColors.StampVermilion,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text(
                                            text = "修改私密主口令",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = LuoBiColors.InkPrimary,
                                        )
                                        Text(
                                            text = "验证旧口令后对全部私密资料自动重加密",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = LuoBiColors.InkSecondary,
                                        )
                                    }
                                }
                                Text(
                                    text = "修改",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = LuoBiColors.AccentPine,
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // =========================================================
                // 3. 提醒与触觉反馈（含晚间复盘时间设置）
                // =========================================================
                SettingsSectionHeader("提醒与反馈")
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = LuoBiColors.CardIvory,
                    border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        // 晚间复盘提醒开关与时间
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Schedule,
                                    contentDescription = null,
                                    tint = LuoBiColors.AccentPine,
                                    modifier = Modifier.size(19.dp),
                                )
                                Spacer(modifier = Modifier.width(9.dp))
                                Column {
                                    Text(
                                        text = "晚间复盘轻提醒",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = LuoBiColors.InkPrimary,
                                    )
                                    val timeStr = "%02d:%02d".format(prefs.eveningReviewHour, prefs.eveningReviewMinute)
                                    Text(
                                        text = if (prefs.eveningReviewEnabled) {
                                            "每晚 $timeStr 温和提醒落印复盘"
                                        } else {
                                            "开启后按设定时间发出本地提醒（当前 $timeStr）"
                                        },
                                        style = MaterialTheme.typography.labelSmall.tabular(),
                                        color = LuoBiColors.InkSecondary,
                                    )
                                }
                            }
                            Switch(
                                checked = prefs.eveningReviewEnabled,
                                onCheckedChange = { enable ->
                                    if (enable && !notifGranted) {
                                        onRequestNotificationPermission()
                                    }
                                    onUpdateEveningReminder(enable, prefs.eveningReviewHour, prefs.eveningReviewMinute)
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = LuoBiColors.CardIvory,
                                    checkedTrackColor = LuoBiColors.AccentPine,
                                    uncheckedTrackColor = LuoBiColors.SecondaryFill,
                                ),
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .luobiPressFeedback { showReminderTimeDialog = true }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "提醒时间",
                                style = MaterialTheme.typography.bodyMedium,
                                color = LuoBiColors.InkSecondary,
                            )
                            Surface(
                                shape = RoundedCornerShape(9.dp),
                                color = LuoBiColors.AccentPineSoft,
                            ) {
                                Text(
                                    text = "%02d:%02d · 修改".format(prefs.eveningReviewHour, prefs.eveningReviewMinute),
                                    style = MaterialTheme.typography.labelMedium.tabular(),
                                    color = LuoBiColors.AccentPine,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }

                        HorizontalDivider(color = LuoBiColors.DividerStroke.copy(alpha = 0.65f))

                        // 触觉震动开关
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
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
                                    text = "勾选待办、复制链接/密码与复盘落印时的轻反馈",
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

                        HorizontalDivider(color = LuoBiColors.DividerStroke.copy(alpha = 0.65f))

                        // Android 15 通知栏常驻
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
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
                                    modifier = Modifier.size(19.dp),
                                )
                                Spacer(modifier = Modifier.width(9.dp))
                                Column {
                                    Text(
                                        text = "通知栏计时常驻（Android 15）",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = LuoBiColors.InkPrimary,
                                    )
                                    Text(
                                        text = if (notifGranted) "已授权，后台与息屏稳定显示走时" else "未授权，建议开启",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LuoBiColors.InkSecondary,
                                    )
                                }
                            }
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

                Spacer(modifier = Modifier.height(16.dp))

                // =========================================================
                // 4. 目标与专注设定
                // =========================================================
                SettingsSectionHeader("目标与专注")
                Spacer(modifier = Modifier.height(8.dp))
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
                        Spacer(modifier = Modifier.height(3.dp))
                        val currentGoalText = if (prefs.dailyGoalMinutes % 60 == 0) {
                            "${prefs.dailyGoalMinutes / 60}小时"
                        } else {
                            "${prefs.dailyGoalMinutes / 60}时${prefs.dailyGoalMinutes % 60}分"
                        }
                        Text(
                            text = "决定首页进度环的满环时长（当前 $currentGoalText）",
                            style = MaterialTheme.typography.labelSmall,
                            color = LuoBiColors.InkSecondary,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        val presets = listOf(120 to "2小时", 180 to "3小时", 240 to "4小时", 360 to "6小时", 480 to "8小时")
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            presets.forEach { (mins, label) ->
                                val selected = prefs.dailyGoalMinutes == mins
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(if (selected) LuoBiColors.AccentPine else LuoBiColors.SecondaryFill)
                                        .luobiPressFeedback { onUpdateDailyGoal(mins) }
                                        .padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) LuoBiColors.CardIvory else LuoBiColors.InkSecondary,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(color = LuoBiColors.DividerStroke.copy(alpha = 0.65f))
                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .luobiPressFeedback { onOpenGoalScreen() }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "首页主目标倒计时与背景照",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = LuoBiColors.InkPrimary,
                                )
                                val desc = if (primaryGoal != null) {
                                    val daysLeft = ChronoUnit.DAYS.between(
                                        LocalDate.now(),
                                        LocalDate.ofEpochDay(primaryGoal.targetDateEpochDay),
                                    ).coerceAtLeast(0L)
                                    val bgTag = if (prefs.goalBgPhotoPath.isNotBlank()) " · 已设背景照" else ""
                                    "${primaryGoal.title} · 还有 $daysLeft 天$bgTag"
                                } else {
                                    "未设定目标，点击进入专属目标页添加"
                                }
                                Text(
                                    text = desc,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LuoBiColors.InkSecondary,
                                )
                            }
                            Text(
                                text = "进入",
                                style = MaterialTheme.typography.labelLarge,
                                color = LuoBiColors.AccentPine,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // =========================================================
                // 5. 存储清理与数据重置
                // =========================================================
                SettingsSectionHeader("存储清理与重置")
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = LuoBiColors.CardIvory,
                    border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        // 清理临时缓存与孤立文件
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CleaningServices,
                                    contentDescription = null,
                                    tint = LuoBiColors.AccentPine,
                                    modifier = Modifier.size(19.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = "清理临时缓存与孤立文件",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = LuoBiColors.InkPrimary,
                                    )
                                    val statsDesc = storageStats?.let { st ->
                                        "照片 ${st.photoCount} 张 (${LocalResourceManager.formatFileSize(st.photoBytes)}) · 文档 ${st.resourceFileCount} 份 (${LocalResourceManager.formatFileSize(st.resourceBytes)}) · 缓存 ${LocalResourceManager.formatFileSize(st.cacheBytes)}"
                                    } ?: "统计中…"
                                    Text(
                                        text = statsDesc,
                                        style = MaterialTheme.typography.labelSmall.tabular(),
                                        color = LuoBiColors.InkSecondary,
                                    )
                                }
                            }
                            TextButton(
                                onClick = {
                                    haptic.confirm()
                                    scope.launch {
                                        val freed = onCleanCacheAndOrphans()
                                        storageStats = onLoadStorageStats()
                                        snackbarHostState.showSnackbar(
                                            if (freed > 0L) {
                                                "已清理 ${LocalResourceManager.formatFileSize(freed)} 缓存空间"
                                            } else {
                                                "缓存很干净，无需清理"
                                            },
                                        )
                                    }
                                },
                            ) {
                                Text("清理", color = LuoBiColors.AccentPine)
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        HorizontalDivider(color = LuoBiColors.DividerStroke.copy(alpha = 0.65f))
                        Spacer(modifier = Modifier.height(12.dp))

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.Science,
                                contentDescription = null,
                                tint = LuoBiColors.AccentPine,
                                modifier = Modifier.size(17.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "演示与测试数据",
                                style = MaterialTheme.typography.titleSmall,
                                color = LuoBiColors.InkPrimary,
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "各空状态页已保持纯净；如需预览完整图表、日程照片与资料库，可在此经二次确认后载入演示数据，或彻底重置恢复为空白书房。",
                            style = MaterialTheme.typography.labelSmall,
                            color = LuoBiColors.InkSecondary,
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .luobiPressFeedback {
                                        haptic.confirm()
                                        showLoadDemoConfirm = true
                                    },
                                shape = RoundedCornerShape(11.dp),
                                color = LuoBiColors.AccentPineSoft,
                                border = BorderStroke(1.dp, LuoBiColors.AccentPine.copy(alpha = 0.35f)),
                            ) {
                                Box(
                                    modifier = Modifier.padding(vertical = 10.dp),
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
                                shape = RoundedCornerShape(11.dp),
                                color = if (hasAnyData) LuoBiColors.StampVermilionSoft else LuoBiColors.SecondaryFill,
                                border = BorderStroke(
                                    1.dp,
                                    if (hasAnyData) LuoBiColors.StampVermilion.copy(alpha = 0.35f) else LuoBiColors.DividerStroke,
                                ),
                            ) {
                                Row(
                                    modifier = Modifier.padding(vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteSweep,
                                        contentDescription = null,
                                        tint = if (hasAnyData) LuoBiColors.StampVermilion else LuoBiColors.InkMuted,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "重置全部数据",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (hasAnyData) LuoBiColors.StampVermilion else LuoBiColors.InkMuted,
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // =========================================================
                // 6. 版本号与纯本地说明
                // =========================================================
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = LuoBiColors.CardIvory,
                    border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Text(
                                text = "落笔 LuoBi",
                                style = MaterialTheme.typography.titleSmall,
                                color = LuoBiColors.InkPrimary,
                            )
                            Text(
                                text = "纯本地离线书房 · 无账号无广告不联网",
                                style = MaterialTheme.typography.labelSmall,
                                color = LuoBiColors.InkMuted,
                            )
                        }
                        Text(
                            text = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                            style = MaterialTheme.typography.labelMedium.tabular(),
                            color = LuoBiColors.InkSecondary,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(28.dp))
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

    // 恢复前校验结果与二次覆盖确认弹窗
    pendingRestorePreview?.let { preview ->
        AlertDialog(
            onDismissRequest = onCancelRestoreBackup,
            containerColor = LuoBiColors.CardIvory,
            title = { Text("确认从备份包覆盖恢复？", color = LuoBiColors.InkPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "备份时间：${preview.exportedAtDisplay}",
                        style = MaterialTheme.typography.bodyMedium.tabular(),
                        color = LuoBiColors.InkPrimary,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = "包含内容：专注 ${preview.sessionCount} 笔 · 待办 ${preview.todoCount} 条 · 复盘 ${preview.reviewCount} 天 · 卡点 ${preview.stuckPointCount} 项 · 照片 ${preview.photoFileCount} 张 · 资料 ${preview.resourceItemCount} 项（本地文档 ${preview.resourceFileCount} 份）",
                        style = MaterialTheme.typography.labelMedium.tabular(),
                        color = LuoBiColors.InkSecondary,
                    )
                    if (preview.hasVaultPassphrase) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = LuoBiColors.AccentPineSoft,
                        ) {
                            Text(
                                text = "该备份含私密锁保护（${preview.lockedItemCount} 条私密项），还原后输入原私密主口令即可正常解密。",
                                style = MaterialTheme.typography.labelSmall,
                                color = LuoBiColors.AccentPine,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }
                    Text(
                        text = "此操作将覆盖当前手机上的全部本地数据，建议先导出当前数据备份。",
                        style = MaterialTheme.typography.labelSmall,
                        color = LuoBiColors.StampVermilion,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = onConfirmRestoreBackup) {
                    Text("确认覆盖恢复", color = LuoBiColors.StampVermilion, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = onCancelRestoreBackup) {
                    Text("取消", color = LuoBiColors.InkSecondary)
                }
            },
        )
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

    if (showReminderTimeDialog) {
        ReminderTimePickerDialog(
            initialHour = prefs.eveningReviewHour,
            initialMinute = prefs.eveningReviewMinute,
            onDismiss = { showReminderTimeDialog = false },
            onConfirm = { h, m ->
                onUpdateEveningReminder(prefs.eveningReviewEnabled, h, m)
                showReminderTimeDialog = false
                scope.launch {
                    snackbarHostState.showSnackbar("已将晚间复盘提醒时间设为 %02d:%02d".format(h, m))
                }
            },
        )
    }

    if (showChangePassDialog) {
        VaultChangePassphraseDialog(
            hapticsEnabled = prefs.hapticsEnabled,
            onDismiss = { showChangePassDialog = false },
            onChangePassphrase = onChangeVaultPassphrase,
            onChanged = { count ->
                showChangePassDialog = false
                scope.launch {
                    snackbarHostState.showSnackbar("主口令已修改，并重新加密 $count 条私密资料")
                }
            },
        )
    }

    if (showLoadDemoConfirm) {
        AlertDialog(
            onDismissRequest = { showLoadDemoConfirm = false },
            containerColor = LuoBiColors.CardIvory,
            title = { Text("确认载入演示数据？", color = LuoBiColors.InkPrimary) },
            text = {
                Text(
                    text = if (hasAnyData) {
                        "当前手机已有本地学习记录。载入演示数据将会清空并替换现有科目、专注记录、待办照片、复盘卡点与资料库（不影响已导出的 .zip 备份），建议先导出备份后再操作。"
                    } else {
                        "将载入一套完整的示例科目、专注历史、带图待办、复盘卡点及 PDF/Word 示例资料，方便预览全部功能；体验完随时可点「重置全部数据」一键清空。"
                    },
                    color = if (hasAnyData) LuoBiColors.StampVermilion else LuoBiColors.InkSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLoadDemoConfirm = false
                        haptic.confirm()
                        onLoadDemoData()
                        scope.launch {
                            storageStats = onLoadStorageStats()
                            snackbarHostState.showSnackbar("已载入演示数据")
                        }
                    },
                ) {
                    Text(
                        text = if (hasAnyData) "覆盖载入演示数据" else "确认载入",
                        color = if (hasAnyData) LuoBiColors.StampVermilion else LuoBiColors.AccentPine,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showLoadDemoConfirm = false }) {
                    Text("取消", color = LuoBiColors.InkSecondary)
                }
            },
        )
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = LuoBiColors.CardIvory,
            title = { Text("重置并清空全部本地数据？", color = LuoBiColors.InkPrimary) },
            text = {
                Text(
                    "将清除所有科目、专注记录、待办及照片、每日/周复盘、卡点池、资料库（含导入 PDF/Word 与私密卡片）并重置私密主口令。此操作不可撤销。",
                    color = LuoBiColors.InkSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        onClearAllData()
                        scope.launch {
                            storageStats = onLoadStorageStats()
                            snackbarHostState.showSnackbar("已彻底重置为空白书房")
                        }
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
private fun SettingsSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = LuoBiColors.InkSecondary,
        fontWeight = FontWeight.Medium,
    )
}

@Composable
private fun ReminderTimePickerDialog(
    initialHour: Int,
    initialMinute: Int,
    onDismiss: () -> Unit,
    onConfirm: (hour: Int, minute: Int) -> Unit,
) {
    var hour by remember { mutableIntStateOf(initialHour) }
    var minute by remember { mutableIntStateOf(initialMinute) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LuoBiColors.CardIvory,
        title = { Text("设置晚间复盘提醒时间", color = LuoBiColors.InkPrimary) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "%02d:%02d".format(hour, minute),
                    style = MaterialTheme.typography.headlineLarge.tabular(),
                    color = LuoBiColors.AccentPine,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("小时", style = MaterialTheme.typography.labelSmall, color = LuoBiColors.InkMuted)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TimeStepChip("−") { hour = (hour + 23) % 24 }
                            TimeStepChip("+") { hour = (hour + 1) % 24 }
                        }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("分钟", style = MaterialTheme.typography.labelSmall, color = LuoBiColors.InkMuted)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TimeStepChip("−5") { minute = (minute + 55) % 60 }
                            TimeStepChip("+5") { minute = (minute + 5) % 60 }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(21 to 30, 22 to 0, 22 to 30, 23 to 0).forEach { (h, m) ->
                        val active = hour == h && minute == m
                        Surface(
                            modifier = Modifier.luobiPressFeedback {
                                hour = h
                                minute = m
                            },
                            shape = RoundedCornerShape(999.dp),
                            color = if (active) LuoBiColors.AccentPineSoft else LuoBiColors.SecondaryFill,
                            border = BorderStroke(
                                0.8.dp,
                                if (active) LuoBiColors.AccentPine else LuoBiColors.DividerStroke,
                            ),
                        ) {
                            Text(
                                text = "%02d:%02d".format(h, m),
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = if (active) LuoBiColors.AccentPine else LuoBiColors.InkSecondary,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(hour, minute) }) {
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

@Composable
private fun TimeStepChip(label: String, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.luobiPressFeedback(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = LuoBiColors.SecondaryFill,
        border = BorderStroke(0.8.dp, LuoBiColors.DividerStroke),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.tabular(),
            color = LuoBiColors.InkPrimary,
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp),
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
