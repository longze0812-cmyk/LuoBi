package com.luobi.app.ui.goal

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.luobi.app.data.local.GoalEntity
import com.luobi.app.data.local.LocalPhotoManager
import com.luobi.app.ui.components.LocalTodayDate
import com.luobi.app.ui.components.chineseWeekdayName
import com.luobi.app.ui.motion.LuoBiMotion
import com.luobi.app.ui.motion.luobiPressFeedback
import com.luobi.app.ui.motion.rememberLuoBiHaptic
import com.luobi.app.ui.motion.rememberReduceMotion
import com.luobi.app.ui.theme.LuoBiColors
import com.luobi.app.ui.theme.tabular
import kotlinx.coroutines.launch
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

private val GOAL_TITLE_PRESETS = listOf(
    "考研初试",
    "省考笔试",
    "国考行测申论",
    "雅思首考",
    "法考客观题",
    "期末周冲刺",
)

private val STUDIO_MOTTO_PRESETS = listOf(
    "静水流深，一日一进",
    "道阻且长，行则将至",
    "把今天的事做好，明天自有答案",
    "山高路远，步履不停",
    "稳住自己的节奏，不必东张西望",
    "日拱一卒，功不唐捐",
    "耐得住寂寞，才守得住繁华",
    "关关难过关关过，前路漫漫亦灿灿",
)

/**
 * 独立的「长期目标与照片倒计时」专属页面：
 * - 点击首页「设定一个长期目标」或已有倒计时卡片直接进入，无需绕路「书房设置」
 * - 支持挑选手机相册照片/拍照作为倒计时背景，首页卡片与高清海报同步呈现
 * - 支持一键将照片倒计时海报保存到手机相册（Pictures/LuoBi）或直接分享发朋友圈/设锁屏壁纸
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoalManagementScreen(
    primaryGoal: GoalEntity?,
    initialMotto: String,
    initialBgPhotoPath: String,
    initialScrimLevel: Int,
    initialPosterRatio: String,
    hapticsEnabled: Boolean,
    onImportBgPhoto: suspend (Uri) -> String?,
    onDiscardTempPhoto: suspend (String) -> Unit,
    onSaveGoal: suspend (
        title: String,
        targetDate: LocalDate,
        motto: String,
        bgPhotoPath: String,
        scrimLevel: Int,
        posterRatio: String,
    ) -> Unit,
    onClearGoal: suspend () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = rememberLuoBiHaptic(enabled = hapticsEnabled)
    val reduceMotion = rememberReduceMotion()
    val today = LocalTodayDate.current
    val snackbarHostState = remember { SnackbarHostState() }

    val initialTargetDate = remember(primaryGoal?.targetDateEpochDay, today) {
        if (primaryGoal != null) {
            LocalDate.ofEpochDay(primaryGoal.targetDateEpochDay)
        } else {
            today.plusDays(120)
        }
    }

    var title by remember(primaryGoal?.id) { mutableStateOf(primaryGoal?.title ?: "") }
    var targetDate by remember(primaryGoal?.id) { mutableStateOf(initialTargetDate) }
    var daysInput by remember(primaryGoal?.id) {
        mutableStateOf(
            ChronoUnit.DAYS.between(today, initialTargetDate).coerceAtLeast(0L).toString(),
        )
    }
    var motto by remember(primaryGoal?.id, initialMotto) {
        mutableStateOf(initialMotto.ifBlank { "静水流深，一日一进" })
    }
    var bgPhotoPath by remember(initialBgPhotoPath) { mutableStateOf(initialBgPhotoPath) }
    var scrimLevel by remember(initialScrimLevel) { mutableIntStateOf(initialScrimLevel.coerceIn(0, 2)) }
    var posterAspect by remember(initialPosterRatio) { mutableStateOf(GoalPosterAspect.fromId(initialPosterRatio)) }
    var showSealWatermark by remember { mutableStateOf(true) }

    var isImportingPhoto by remember { mutableStateOf(false) }
    var isExportingPoster by remember { mutableStateOf(false) }
    var isSavingGoal by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var showUnsavedExitConfirm by remember { mutableStateOf(false) }

    // 记录本次页面内新导入的临时背景图，若用户未保存直接返回则自动清理
    val newlyImportedPaths = remember { mutableStateListOf<String>() }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    val initialTitleTrimmed = primaryGoal?.title?.trim().orEmpty()
    val initialMottoNormalized = initialMotto.ifBlank { "静水流深，一日一进" }.trim()
    val hasUnsavedChanges = title.trim() != initialTitleTrimmed ||
        targetDate != initialTargetDate ||
        motto.trim() != initialMottoNormalized ||
        bgPhotoPath != initialBgPhotoPath ||
        scrimLevel != initialScrimLevel.coerceIn(0, 2) ||
        posterAspect.id != GoalPosterAspect.fromId(initialPosterRatio).id

    fun discardAndExitNow() {
        val toClean = newlyImportedPaths.filter { it != initialBgPhotoPath }
        scope.launch {
            toClean.forEach { onDiscardTempPhoto(it) }
            onBack()
        }
    }

    fun requestNavigateBack() {
        if (hasUnsavedChanges && (title.isNotBlank() || bgPhotoPath != initialBgPhotoPath)) {
            showUnsavedExitConfirm = true
        } else {
            discardAndExitNow()
        }
    }

    BackHandler { requestNavigateBack() }

    // Android 15 系统照片选择器（免相册权限）
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                isImportingPhoto = true
                val imported = onImportBgPhoto(uri)
                isImportingPhoto = false
                if (imported != null) {
                    haptic.confirm()
                    newlyImportedPaths += imported
                    bgPhotoPath = imported
                    snackbarHostState.showSnackbar("已设为倒计时背景照，记得点底部「保存目标与背景」")
                } else {
                    snackbarHostState.showSnackbar("读取所选照片失败，请换一张重试")
                }
            }
        }
    }

    // 相机拍照
    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        val file = pendingCameraFile
        val uri = pendingCameraUri
        pendingCameraFile = null
        pendingCameraUri = null
        if (success && uri != null) {
            scope.launch {
                isImportingPhoto = true
                val imported = onImportBgPhoto(uri)
                LocalPhotoManager.deleteTempCameraFile(file)
                isImportingPhoto = false
                if (imported != null) {
                    haptic.confirm()
                    newlyImportedPaths += imported
                    bgPhotoPath = imported
                    snackbarHostState.showSnackbar("已拍好背景照，记得点底部「保存目标与背景」")
                } else {
                    snackbarHostState.showSnackbar("照片处理失败，请重试")
                }
            }
        } else {
            LocalPhotoManager.deleteTempCameraFile(file)
        }
    }

    fun launchCameraCaptureSafely() {
        try {
            val (file, uri) = LocalPhotoManager.createTempCameraCapture(context)
            pendingCameraFile = file
            pendingCameraUri = uri
            takePictureLauncher.launch(uri)
        } catch (_: Exception) {
            LocalPhotoManager.deleteTempCameraFile(pendingCameraFile)
            pendingCameraFile = null
            pendingCameraUri = null
            scope.launch {
                snackbarHostState.showSnackbar("未能调起系统相机，你可以直接点击「从相册选照片」")
            }
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            launchCameraCaptureSafely()
        } else {
            scope.launch {
                snackbarHostState.showSnackbar("未授予相机权限，可直接点击「从相册选照片」")
            }
        }
    }

    fun launchCamera() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            launchCameraCaptureSafely()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val daysRemaining = ChronoUnit.DAYS.between(today, targetDate).coerceAtLeast(0L).toInt()
    val effectiveTitle = title.trim().ifBlank { "我的长期目标" }
    val currentPosterSpec = GoalPosterSpec(
        title = effectiveTitle,
        targetDate = targetDate,
        today = today,
        motto = motto.trim().ifBlank { "静水流深，一日一进" },
        bgPhotoRelativePath = bgPhotoPath,
        scrimLevel = scrimLevel,
        aspect = posterAspect,
        showSealWatermark = showSealWatermark,
    )

    fun triggerSaveAndExit() {
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank()) {
            scope.launch { snackbarHostState.showSnackbar("请先填写你的长期目标名称") }
            return
        }
        if (isSavingGoal) return
        scope.launch {
            isSavingGoal = true
            haptic.stamp()
            val abandoned = newlyImportedPaths.filter { it != bgPhotoPath && it != initialBgPhotoPath }
            onSaveGoal(
                cleanTitle,
                targetDate,
                motto.trim().ifBlank { "静水流深，一日一进" },
                bgPhotoPath,
                scrimLevel,
                posterAspect.id,
            )
            abandoned.forEach { onDiscardTempPhoto(it) }
            newlyImportedPaths.clear()
            isSavingGoal = false
            onBack()
        }
    }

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
                    IconButton(onClick = { requestNavigateBack() }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回",
                            tint = LuoBiColors.InkPrimary,
                        )
                    }
                    Column {
                        Text(
                            text = "长期目标与倒计时",
                            style = MaterialTheme.typography.titleLarge,
                            color = LuoBiColors.InkPrimary,
                        )
                        Text(
                            text = "设张心仪背景照 · 一键存图发朋友圈",
                            style = MaterialTheme.typography.labelSmall,
                            color = LuoBiColors.InkSecondary,
                        )
                    }
                }

                Surface(
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .luobiPressFeedback(enabled = !isSavingGoal) {
                            triggerSaveAndExit()
                        },
                    shape = RoundedCornerShape(999.dp),
                    color = if (title.isNotBlank()) LuoBiColors.AccentPine else LuoBiColors.DividerStroke,
                ) {
                    Text(
                        text = if (isSavingGoal) "保存中…" else "保存",
                        style = MaterialTheme.typography.labelLarge,
                        color = LuoBiColors.CardIvory,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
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
                // 1. 所见即所得「倒计时照片海报」实时预览与保存相册区
                // =========================================================
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "倒计时海报预览",
                        style = MaterialTheme.typography.labelLarge,
                        color = LuoBiColors.InkSecondary,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = posterAspect.hint,
                        style = MaterialTheme.typography.labelSmall,
                        color = LuoBiColors.InkMuted,
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))

                // 画幅比例切换（3:4 海报 / 1:1 方图 / 9:16 锁屏壁纸）
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GoalPosterAspect.entries.forEach { aspect ->
                        val selected = posterAspect == aspect
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .luobiPressFeedback {
                                    haptic.confirm()
                                    posterAspect = aspect
                                },
                            shape = RoundedCornerShape(11.dp),
                            color = if (selected) LuoBiColors.AccentPineSoft else LuoBiColors.CardIvory,
                            border = BorderStroke(
                                width = if (selected) 1.2.dp else 1.dp,
                                color = if (selected) LuoBiColors.AccentPine else LuoBiColors.DividerStroke,
                            ),
                        ) {
                            Box(
                                modifier = Modifier.padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = aspect.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) LuoBiColors.AccentPine else LuoBiColors.InkSecondary,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // 实时海报预览卡片（与 GoalPosterRenderer 构图完全一致）
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(LuoBiMotion.pageSpec(reduceMotion = reduceMotion)),
                    contentAlignment = Alignment.Center,
                ) {
                    val previewWidthFraction = when (posterAspect) {
                        GoalPosterAspect.SQUARE_1_1 -> 0.86f
                        GoalPosterAspect.PORTRAIT_3_4 -> 0.78f
                        GoalPosterAspect.WALLPAPER_9_16 -> 0.62f
                    }
                    GoalPosterPreviewCanvas(
                        spec = currentPosterSpec,
                        modifier = Modifier
                            .fillMaxWidth(previewWidthFraction)
                            .aspectRatio(posterAspect.previewAspectRatio),
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                // 一键保存到相册（发朋友圈） + 直接分享按钮
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        modifier = Modifier
                            .weight(1.45f)
                            .heightIn(min = 48.dp)
                            .luobiPressFeedback(enabled = !isExportingPoster) {
                                haptic.stamp()
                                scope.launch {
                                    isExportingPoster = true
                                    val res = GoalPosterRenderer.savePosterToGallery(context, currentPosterSpec)
                                    isExportingPoster = false
                                    if (res.success) {
                                        snackbarHostState.showSnackbar("已保存到手机相册（Pictures/LuoBi），可直接发朋友圈")
                                    } else {
                                        snackbarHostState.showSnackbar(res.errorMessage ?: "保存失败，请重试")
                                    }
                                }
                            },
                        shape = RoundedCornerShape(13.dp),
                        color = LuoBiColors.AccentPine,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            if (isExportingPoster) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = LuoBiColors.CardIvory,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.Download,
                                    contentDescription = null,
                                    tint = LuoBiColors.CardIvory,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isExportingPoster) "生成海报中…" else "保存到相册（发朋友圈）",
                                style = MaterialTheme.typography.labelLarge,
                                color = LuoBiColors.CardIvory,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .weight(0.75f)
                            .heightIn(min = 48.dp)
                            .luobiPressFeedback(enabled = !isExportingPoster) {
                                haptic.confirm()
                                scope.launch {
                                    isExportingPoster = true
                                    val ok = GoalPosterRenderer.sharePosterImage(context, currentPosterSpec)
                                    isExportingPoster = false
                                    if (!ok) {
                                        snackbarHostState.showSnackbar("调起分享面板失败，可先点左侧保存到相册")
                                    }
                                }
                            },
                        shape = RoundedCornerShape(13.dp),
                        color = LuoBiColors.CardIvory,
                        border = BorderStroke(1.dp, LuoBiColors.AccentPine.copy(alpha = 0.45f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Share,
                                contentDescription = null,
                                tint = LuoBiColors.AccentPine,
                                modifier = Modifier.size(17.dp),
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "分享",
                                style = MaterialTheme.typography.labelLarge,
                                color = LuoBiColors.AccentPine,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // =========================================================
                // 2. 倒计时背景照片设置卡（选图 / 拍照 / 遮罩浓淡 / 水印开关）
                // =========================================================
                Text(
                    text = "激励背景照片",
                    style = MaterialTheme.typography.labelLarge,
                    color = LuoBiColors.InkSecondary,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = LuoBiColors.CardIvory,
                    border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "换上梦校校门、书桌风景或心仪城市照片，每次打开首页都能一眼看到奔赴的方向。",
                            style = MaterialTheme.typography.labelMedium,
                            color = LuoBiColors.InkSecondary,
                        )
                        Spacer(modifier = Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(9.dp),
                        ) {
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 44.dp)
                                    .luobiPressFeedback(enabled = !isImportingPhoto) {
                                        haptic.confirm()
                                        try {
                                            photoPickerLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                            )
                                        } catch (_: Exception) {
                                            scope.launch {
                                                snackbarHostState.showSnackbar("未能打开系统相册选择器，请稍后重试")
                                            }
                                        }
                                    },
                                shape = RoundedCornerShape(12.dp),
                                color = LuoBiColors.AccentPineSoft,
                                border = BorderStroke(1.dp, LuoBiColors.AccentPine.copy(alpha = 0.35f)),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.PhotoLibrary,
                                        contentDescription = null,
                                        tint = LuoBiColors.AccentPine,
                                        modifier = Modifier.size(17.dp),
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = if (bgPhotoPath.isBlank()) "从相册选照片" else "更换照片",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = LuoBiColors.AccentPine,
                                    )
                                }
                            }

                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 44.dp)
                                    .luobiPressFeedback(enabled = !isImportingPhoto) {
                                        haptic.confirm()
                                        launchCamera()
                                    },
                                shape = RoundedCornerShape(12.dp),
                                color = LuoBiColors.SecondaryFill,
                                border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.AddAPhoto,
                                        contentDescription = null,
                                        tint = LuoBiColors.InkPrimary,
                                        modifier = Modifier.size(17.dp),
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = "现拍一张",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = LuoBiColors.InkPrimary,
                                    )
                                }
                            }
                        }

                        if (bgPhotoPath.isNotBlank()) {
                            Spacer(modifier = Modifier.height(12.dp))
                            HorizontalDivider(color = LuoBiColors.DividerStroke.copy(alpha = 0.65f))
                            Spacer(modifier = Modifier.height(10.dp))

                            // 同步预览首页顶部的照片倒计时条实际效果，调遮罩浓淡时所见即所得
                            Text(
                                text = "首页卡片实时效果",
                                style = MaterialTheme.typography.labelSmall,
                                color = LuoBiColors.InkMuted,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            HomeGoalMiniPreviewStrip(
                                title = effectiveTitle,
                                motto = motto.trim().ifBlank { "静水流深，一日一进" },
                                daysRemaining = daysRemaining,
                                bgPhotoPath = bgPhotoPath,
                                scrimLevel = scrimLevel,
                            )
                            Spacer(modifier = Modifier.height(10.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "背景遮罩浓淡（衬托文字）",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = LuoBiColors.InkPrimary,
                                )
                                TextButton(
                                    onClick = {
                                        haptic.confirm()
                                        bgPhotoPath = ""
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.RestartAlt,
                                        contentDescription = null,
                                        tint = LuoBiColors.InkSecondary,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = "恢复暖纸底",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LuoBiColors.InkSecondary,
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                listOf(0 to "清透", 1 to "适中", 2 to "深邃").forEach { (level, label) ->
                                    val selected = scrimLevel == level
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(if (selected) LuoBiColors.AccentPine else LuoBiColors.SecondaryFill)
                                            .luobiPressFeedback {
                                                haptic.confirm()
                                                scrimLevel = level
                                            }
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

                        Spacer(modifier = Modifier.height(10.dp))
                        HorizontalDivider(color = LuoBiColors.DividerStroke.copy(alpha = 0.65f))
                        Spacer(modifier = Modifier.height(6.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "导出海报附带「落笔」小红印",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = LuoBiColors.InkPrimary,
                                )
                                Text(
                                    text = "关闭后可保存纯净无水印倒计时图",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LuoBiColors.InkSecondary,
                                )
                            }
                            Switch(
                                checked = showSealWatermark,
                                onCheckedChange = { showSealWatermark = it },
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
                // 3. 目标名称、日期与一句自勉编辑卡
                // =========================================================
                Text(
                    text = "目标内容与节点",
                    style = MaterialTheme.typography.labelLarge,
                    color = LuoBiColors.InkSecondary,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = LuoBiColors.CardIvory,
                    border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        // 常用目标快捷模板
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            items(GOAL_TITLE_PRESETS) { preset ->
                                val selected = title.trim() == preset
                                Surface(
                                    modifier = Modifier.luobiPressFeedback {
                                        haptic.confirm()
                                        title = preset
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (selected) LuoBiColors.AccentPineSoft else LuoBiColors.SecondaryFill,
                                    border = BorderStroke(
                                        0.9.dp,
                                        if (selected) LuoBiColors.AccentPine else LuoBiColors.DividerStroke,
                                    ),
                                ) {
                                    Text(
                                        text = preset,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) LuoBiColors.AccentPine else LuoBiColors.InkSecondary,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        OutlinedTextField(
                            value = title,
                            onValueChange = { title = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("长期目标名称 *") },
                            placeholder = { Text("如：2027 考研初试 / 梦校上岸") },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = LuoBiColors.AccentPine,
                                unfocusedBorderColor = LuoBiColors.DividerStroke,
                                focusedContainerColor = LuoBiColors.PaperBackground,
                                unfocusedContainerColor = LuoBiColors.PaperBackground,
                            ),
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        // 目标日期直选 + 距今天数双向同步
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                modifier = Modifier
                                    .weight(1.25f)
                                    .heightIn(min = 54.dp)
                                    .luobiPressFeedback {
                                        haptic.confirm()
                                        showDatePicker = true
                                    },
                                shape = RoundedCornerShape(12.dp),
                                color = LuoBiColors.PaperBackground,
                                border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column {
                                        Text(
                                            text = "目标日期（点击选择）",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = LuoBiColors.InkMuted,
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "${targetDate.year}年${targetDate.monthValue}月${targetDate.dayOfMonth}日",
                                            style = MaterialTheme.typography.titleSmall.tabular(),
                                            color = LuoBiColors.InkPrimary,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Outlined.CalendarMonth,
                                        contentDescription = "选择日期",
                                        tint = LuoBiColors.AccentPine,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = daysInput,
                                onValueChange = { raw ->
                                    val clean = raw.filter { it.isDigit() }.take(4)
                                    daysInput = clean
                                    clean.toIntOrNull()?.let { d ->
                                        targetDate = today.plusDays(d.coerceIn(0, 3650).toLong())
                                    }
                                },
                                modifier = Modifier.weight(0.75f),
                                label = { Text("还有几天") },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = LuoBiColors.AccentPine,
                                    unfocusedBorderColor = LuoBiColors.DividerStroke,
                                    focusedContainerColor = LuoBiColors.PaperBackground,
                                    unfocusedContainerColor = LuoBiColors.PaperBackground,
                                ),
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        if (!targetDate.isAfter(today)) {
                            Text(
                                text = if (targetDate == today) {
                                    "目标日期就是今天，倒计时将显示 0 天（今日冲刺）"
                                } else {
                                    "所选日期早于今天，倒计时将显示为 0 天"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = LuoBiColors.StampVermilion,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            listOf(30 to "30天", 90 to "90天", 180 to "半年", 365 to "一年").forEach { (days, label) ->
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .luobiPressFeedback {
                                            haptic.confirm()
                                            targetDate = today.plusDays(days.toLong())
                                            daysInput = days.toString()
                                        },
                                    shape = RoundedCornerShape(9.dp),
                                    color = if (daysRemaining == days) LuoBiColors.AccentPineSoft else LuoBiColors.SecondaryFill,
                                    border = BorderStroke(
                                        0.8.dp,
                                        if (daysRemaining == days) LuoBiColors.AccentPine else LuoBiColors.DividerStroke,
                                    ),
                                ) {
                                    Box(
                                        modifier = Modifier.padding(vertical = 6.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelSmall.tabular(),
                                            color = if (daysRemaining == days) LuoBiColors.AccentPine else LuoBiColors.InkSecondary,
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "一句自勉寄语",
                                style = MaterialTheme.typography.labelMedium,
                                color = LuoBiColors.InkSecondary,
                            )
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .luobiPressFeedback {
                                        haptic.confirm()
                                        val idx = STUDIO_MOTTO_PRESETS.indexOf(motto.trim())
                                        motto = STUDIO_MOTTO_PRESETS[(idx + 1) % STUDIO_MOTTO_PRESETS.size]
                                    }
                                    .padding(horizontal = 6.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AutoAwesome,
                                    contentDescription = null,
                                    tint = LuoBiColors.AccentPine,
                                    modifier = Modifier.size(14.dp),
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = "换一句",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LuoBiColors.AccentPine,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = motto,
                            onValueChange = { motto = it },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("静水流深，一日一进") },
                            maxLines = 2,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = LuoBiColors.AccentPine,
                                unfocusedBorderColor = LuoBiColors.DividerStroke,
                                focusedContainerColor = LuoBiColors.PaperBackground,
                                unfocusedContainerColor = LuoBiColors.PaperBackground,
                            ),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                // 底部主保存按钮（>= 50dp 舒适热区；空标题时点按给出友好轻提示）
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .luobiPressFeedback(enabled = !isSavingGoal) {
                            triggerSaveAndExit()
                        },
                    shape = RoundedCornerShape(14.dp),
                    color = if (title.isNotBlank()) LuoBiColors.AccentPine else LuoBiColors.DividerStroke,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = if (isSavingGoal) "保存中…" else "保存目标与倒计时背景",
                            style = MaterialTheme.typography.titleMedium,
                            color = LuoBiColors.CardIvory,
                        )
                    }
                }

                if (primaryGoal != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        TextButton(onClick = { showClearConfirm = true }) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = null,
                                tint = LuoBiColors.StampVermilion.copy(alpha = 0.85f),
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "清除当前长期目标",
                                style = MaterialTheme.typography.labelMedium,
                                color = LuoBiColors.StampVermilion.copy(alpha = 0.85f),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(28.dp))
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp, vertical = 14.dp),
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

    // 暖纸风格日期选择器
    if (showDatePicker) {
        val initialUtcMillis = remember(targetDate) {
            targetDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        }
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialUtcMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            colors = DatePickerDefaults.colors(containerColor = LuoBiColors.CardIvory),
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { utcMs ->
                            val picked = Instant.ofEpochMilli(utcMs).atZone(ZoneOffset.UTC).toLocalDate()
                            targetDate = picked
                            daysInput = ChronoUnit.DAYS.between(today, picked).coerceAtLeast(0L).toString()
                        }
                        showDatePicker = false
                    },
                ) {
                    Text("确定", color = LuoBiColors.AccentPine, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("取消", color = LuoBiColors.InkSecondary)
                }
            },
        ) {
            DatePicker(
                state = pickerState,
                colors = DatePickerDefaults.colors(
                    containerColor = LuoBiColors.CardIvory,
                    selectedDayContainerColor = LuoBiColors.AccentPine,
                    todayDateBorderColor = LuoBiColors.StampVermilion,
                    todayContentColor = LuoBiColors.StampVermilion,
                ),
            )
        }
    }

    if (showUnsavedExitConfirm) {
        AlertDialog(
            onDismissRequest = { showUnsavedExitConfirm = false },
            containerColor = LuoBiColors.CardIvory,
            title = { Text("有尚未保存的目标修改", color = LuoBiColors.InkPrimary) },
            text = {
                Text(
                    text = if (title.isNotBlank()) {
                        "刚才调整的目标内容或倒计时背景照还没有应用到首页，是否保存后再返回？"
                    } else {
                        "刚才新选的背景照尚未绑定到目标名称，直接返回将放弃本次背景照选择。"
                    },
                    color = LuoBiColors.InkSecondary,
                )
            },
            confirmButton = {
                if (title.isNotBlank()) {
                    TextButton(
                        onClick = {
                            showUnsavedExitConfirm = false
                            triggerSaveAndExit()
                        },
                    ) {
                        Text("保存并返回", color = LuoBiColors.AccentPine, fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    TextButton(onClick = { showUnsavedExitConfirm = false }) {
                        Text("继续编辑", color = LuoBiColors.AccentPine, fontWeight = FontWeight.SemiBold)
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showUnsavedExitConfirm = false
                        discardAndExitNow()
                    },
                ) {
                    Text("放弃修改", color = LuoBiColors.StampVermilion)
                }
            },
        )
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = LuoBiColors.CardIvory,
            title = { Text("清除当前长期目标？", color = LuoBiColors.InkPrimary) },
            text = {
                Text(
                    "清除后首页将恢复为「设定一个长期目标」入口，已选背景照也会同步清理（已保存到手机相册的海报不受影响）。",
                    color = LuoBiColors.InkSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        val temps = newlyImportedPaths.toList()
                        newlyImportedPaths.clear()
                        scope.launch {
                            temps.forEach { onDiscardTempPhoto(it) }
                            onClearGoal()
                            onBack()
                        }
                    },
                ) {
                    Text("确认清除", color = LuoBiColors.StampVermilion, fontWeight = FontWeight.SemiBold)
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

/**
 * 与 GoalPosterRenderer 构图一比一对应的 Compose 实时海报预览组件。
 */
@Composable
private fun GoalPosterPreviewCanvas(
    spec: GoalPosterSpec,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val bgFile = remember(spec.bgPhotoRelativePath) {
        if (spec.bgPhotoRelativePath.isBlank()) null
        else LocalPhotoManager.resolveFile(context, spec.bgPhotoRelativePath).takeIf { it.exists() }
    }
    val hasPhoto = bgFile != null
    val (topA, midA, botA) = GoalPosterRenderer.scrimAlphasForLevel(spec.scrimLevel)

    val primaryText = if (hasPhoto) Color(0xFFFFFDF9) else LuoBiColors.InkPrimary
    val secondaryText = if (hasPhoto) Color(0xFFF4EEE4).copy(alpha = 0.88f) else LuoBiColors.InkSecondary
    val numberColor = if (hasPhoto) Color(0xFFFFFDF9) else LuoBiColors.StampVermilion

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = LuoBiColors.CardIvory,
        border = BorderStroke(1.dp, LuoBiColors.DividerStroke),
        shadowElevation = 2.dp,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (bgFile != null) {
                AsyncImage(
                    model = bgFile,
                    contentDescription = "倒计时背景预览",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color(0xFF14120F).copy(alpha = topA),
                                0.45f to Color(0xFF161310).copy(alpha = midA),
                                1f to Color(0xFF100E0B).copy(alpha = botA),
                            ),
                        ),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(10.dp)
                        .border(
                            width = 0.8.dp,
                            color = Color(0xFFFFFDF9).copy(alpha = 0.28f),
                            shape = RoundedCornerShape(12.dp),
                        ),
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(LuoBiColors.PaperBackground)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(LuoBiColors.CardIvory)
                        .border(1.dp, LuoBiColors.DividerStroke, RoundedCornerShape(12.dp))
                        .padding(5.dp)
                        .border(0.7.dp, LuoBiColors.SecondaryFill, RoundedCornerShape(9.dp)),
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                // 顶部日期
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "${spec.today.year}年${spec.today.monthValue}月${spec.today.dayOfMonth}日 · ${chineseWeekdayName(spec.today.dayOfWeek)}",
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = secondaryText,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .width(34.dp)
                            .height(1.dp)
                            .background(secondaryText.copy(alpha = 0.45f)),
                    )
                }

                // 中央大倒计时
                val photoTextShadow = if (hasPhoto) {
                    Shadow(
                        color = Color.Black.copy(alpha = 0.45f),
                        offset = Offset(0f, 2f),
                        blurRadius = 6f,
                    )
                } else {
                    null
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "距离  ${spec.title}  还有",
                        style = MaterialTheme.typography.titleMedium.copy(shadow = photoTextShadow),
                        color = primaryText,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = spec.daysRemaining.toString(),
                            style = MaterialTheme.typography.displayLarge.tabular().copy(
                                fontSize = if (spec.daysRemaining >= 1000) 44.sp else 54.sp,
                                lineHeight = 58.sp,
                                fontWeight = FontWeight.Bold,
                                shadow = photoTextShadow,
                            ),
                            color = numberColor,
                        )
                        Text(
                            text = " 天",
                            style = MaterialTheme.typography.titleMedium.copy(shadow = photoTextShadow),
                            color = secondaryText,
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (hasPhoto) Color(0xFF14120F).copy(alpha = 0.36f) else LuoBiColors.StampVermilionSoft,
                        border = BorderStroke(
                            0.7.dp,
                            if (hasPhoto) Color(0xFFFFFDF9).copy(alpha = 0.35f) else LuoBiColors.StampVermilion.copy(alpha = 0.35f),
                        ),
                    ) {
                        Text(
                            text = spec.targetDateBadgeLabel(),
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = if (hasPhoto) Color(0xFFFFFDF9) else LuoBiColors.StampVermilion,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                        )
                    }
                }

                // 底部自勉 + 可选落笔小印（竖排「落/笔」带象牙细内框，与导出高清图 100% 一致）
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "「 ${spec.motto} 」",
                        style = MaterialTheme.typography.bodySmall.copy(shadow = photoTextShadow),
                        color = primaryText,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (spec.showSealWatermark) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "落笔 · 离线书房",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                color = secondaryText,
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
                            Box(
                                modifier = Modifier
                                    .size(23.dp)
                                    .clip(RoundedCornerShape(4.5.dp))
                                    .background(LuoBiColors.StampVermilion.copy(alpha = 0.92f))
                                    .padding(2.dp)
                                    .border(
                                        width = 0.6.dp,
                                        color = Color(0xFFFFFDF9).copy(alpha = 0.72f),
                                        shape = RoundedCornerShape(3.dp),
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "落\n笔",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = (7.5f / fontScale).sp,
                                        lineHeight = (8.2f / fontScale).sp,
                                    ),
                                    color = Color(0xFFFFFDF9),
                                    fontWeight = FontWeight.Bold,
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

@Composable
private fun HomeGoalMiniPreviewStrip(
    title: String,
    motto: String,
    daysRemaining: Int,
    bgPhotoPath: String,
    scrimLevel: Int,
) {
    val context = LocalContext.current
    val bgFile = remember(bgPhotoPath) {
        LocalPhotoManager.resolveFile(context, bgPhotoPath).takeIf { it.exists() }
    } ?: return
    val (topA, midA, botA) = GoalPosterRenderer.scrimAlphasForLevel(scrimLevel)
    val shadow = Shadow(
        color = Color.Black.copy(alpha = 0.45f),
        offset = Offset(0f, 1.5f),
        blurRadius = 5f,
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 74.dp)
            .clip(RoundedCornerShape(14.dp))
            .border(0.8.dp, LuoBiColors.InkPrimary.copy(alpha = 0.14f), RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = bgFile,
            contentDescription = "首页卡片效果预览",
            contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize(),
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.horizontalGradient(
                        0f to Color(0xFF14120F).copy(alpha = botA),
                        0.55f to Color(0xFF161310).copy(alpha = midA),
                        1f to Color(0xFF14120F).copy(alpha = (topA + 0.18f).coerceAtMost(0.85f)),
                    ),
                ),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(shadow = shadow),
                    color = Color(0xFFFFFDF9),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = motto,
                    style = MaterialTheme.typography.labelSmall.copy(shadow = shadow),
                    color = Color(0xFFF4EEE4).copy(alpha = 0.90f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = "还有 ",
                    style = MaterialTheme.typography.labelSmall.copy(shadow = shadow),
                    color = Color(0xFFF4EEE4).copy(alpha = 0.90f),
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                Text(
                    text = daysRemaining.toString(),
                    style = MaterialTheme.typography.headlineMedium.tabular().copy(
                        fontWeight = FontWeight.Bold,
                        shadow = shadow,
                    ),
                    color = Color(0xFFFFFDF9),
                )
                Text(
                    text = " 天",
                    style = MaterialTheme.typography.labelSmall.copy(shadow = shadow),
                    color = Color(0xFFF4EEE4).copy(alpha = 0.90f),
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
        }
    }
}
