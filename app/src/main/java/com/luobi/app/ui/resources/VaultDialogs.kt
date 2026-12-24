package com.luobi.app.ui.resources

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.luobi.app.security.BiometricAuthHelper
import com.luobi.app.security.SecureScreenEffect
import com.luobi.app.security.findFragmentActivity
import com.luobi.app.ui.motion.luobiPressFeedback
import com.luobi.app.ui.motion.rememberLuoBiHaptic
import com.luobi.app.ui.theme.LuoBiColors
import kotlinx.coroutines.launch

/**
 * 评估主口令长度与构成，返回温和的安全提示文案与是否为高强度。
 * 强制最低 6 位；低于 8 位或纯数字/纯字母时温和建议「6～8 位以上字母加数字更稳妥」。
 */
fun evaluatePassphraseStrength(passphrase: String): Pair<String, Boolean> {
    if (passphrase.isEmpty()) return "" to false
    if (passphrase.length < 6) {
        return "主口令至少 6 位，建议 6～8 位以上字母加数字更稳妥" to false
    }
    val hasLetter = passphrase.any { it.isLetter() }
    val hasDigit = passphrase.any { it.isDigit() }
    return if (passphrase.length >= 8 && hasLetter && hasDigit) {
        "口令强度稳妥，请务必牢记或抄写保管" to true
    } else {
        "当前长度可用，建议 6～8 位以上字母加数字更稳妥" to false
    }
}

/**
 * 首次设置「私密主口令」引导抽屉：
 * - 明确大白话提醒：纯本地无服务器，主口令忘记后无法找回，请牢记或抄写保管。
 * - 说明跨设备可恢复机制（PBKDF2 + AES-256-GCM，导出 .zip 换机后凭同一口令还原）。
 * - 至少 6 位硬性校验 + 温和强度引导，软键盘弹出时可顺滑滚动不遮挡底部确认按钮。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultSetupPassphraseSheet(
    hapticsEnabled: Boolean,
    secureWindow: Boolean = false,
    onDismiss: () -> Unit,
    onSetupPassphrase: suspend (String) -> Boolean,
    onSetupSuccess: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val haptic = rememberLuoBiHaptic(enabled = hapticsEnabled)

    var passphrase by remember { mutableStateOf("") }
    var confirmPassphrase by remember { mutableStateOf("") }
    var showPass by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var isWorking by remember { mutableStateOf(false) }
    val (strengthHint, isStrongPass) = remember(passphrase) { evaluatePassphraseStrength(passphrase) }

    // 空白引导提示页可正常预览；一旦用户开始输入真实主口令即自动开启 FLAG_SECURE 防截屏防偷窥
    SecureScreenEffect(enabled = secureWindow || passphrase.isNotEmpty() || confirmPassphrase.isNotEmpty())

    ModalBottomSheet(
        onDismissRequest = { if (!isWorking) onDismiss() },
        sheetState = sheetState,
        containerColor = LuoBiColors.PaperBackground,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(LuoBiColors.AccentPineSoft),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Shield,
                            contentDescription = null,
                            tint = LuoBiColors.AccentPine,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "设置私密主口令",
                        style = MaterialTheme.typography.titleLarge,
                        color = LuoBiColors.InkPrimary,
                    )
                }
                IconButton(onClick = { if (!isWorking) onDismiss() }) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "关闭",
                        tint = LuoBiColors.InkSecondary,
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 醒目大白话重要提醒卡
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = LuoBiColors.StampVermilionSoft,
                border = BorderStroke(1.dp, LuoBiColors.StampVermilion.copy(alpha = 0.4f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.WarningAmber,
                        contentDescription = null,
                        tint = LuoBiColors.StampVermilion,
                        modifier = Modifier
                            .padding(top = 1.dp)
                            .size(19.dp),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "重要提醒 · 请务必保管好口令",
                            style = MaterialTheme.typography.labelLarge,
                            color = LuoBiColors.StampVermilion,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "纯本地无服务器，主口令忘记后无法找回，请牢记或抄写保管。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = LuoBiColors.InkPrimary,
                            fontWeight = FontWeight.Medium,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "你的加锁笔记与账号密码卡片将通过 PBKDF2 + AES-256-GCM 独立加密存盘；导出 .zip 换机后，凭同一主口令即可在新手机还原解密。",
                            style = MaterialTheme.typography.labelSmall,
                            color = LuoBiColors.InkSecondary,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            OutlinedTextField(
                value = passphrase,
                onValueChange = {
                    passphrase = it
                    errorMsg = null
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("输入私密主口令（至少 6 位）") },
                singleLine = true,
                visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = {
                    IconButton(onClick = { showPass = !showPass }) {
                        Icon(
                            imageVector = if (showPass) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            contentDescription = if (showPass) "隐藏口令" else "显示口令",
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

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = strengthHint.ifBlank { "建议 6～8 位以上字母加数字更稳妥" },
                style = MaterialTheme.typography.labelSmall,
                color = when {
                    passphrase.isNotEmpty() && passphrase.length < 6 -> LuoBiColors.StampVermilion
                    isStrongPass -> LuoBiColors.AccentPine
                    else -> LuoBiColors.InkSecondary
                },
            )

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = confirmPassphrase,
                onValueChange = {
                    confirmPassphrase = it
                    errorMsg = null
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("再次输入确认主口令") },
                singleLine = true,
                visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = LuoBiColors.AccentPine,
                    unfocusedBorderColor = LuoBiColors.DividerStroke,
                    focusedContainerColor = LuoBiColors.CardIvory,
                    unfocusedContainerColor = LuoBiColors.CardIvory,
                ),
            )

            if (errorMsg != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = errorMsg!!,
                    style = MaterialTheme.typography.labelMedium,
                    color = LuoBiColors.StampVermilion,
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .luobiPressFeedback(enabled = !isWorking) {
                        when {
                            passphrase.length < 6 -> errorMsg = "主口令至少需要 6 位，建议 6～8 位以上字母加数字更稳妥"
                            passphrase != confirmPassphrase -> errorMsg = "两次输入的主口令不一致，请检查"
                            else -> {
                                isWorking = true
                                scope.launch {
                                    val ok = onSetupPassphrase(passphrase)
                                    isWorking = false
                                    if (ok) {
                                        haptic.stamp()
                                        onSetupSuccess()
                                    } else {
                                        errorMsg = "设置口令失败，请重试"
                                    }
                                }
                            }
                        }
                    },
                shape = RoundedCornerShape(14.dp),
                color = LuoBiColors.AccentPine,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (isWorking) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = LuoBiColors.CardIvory,
                        )
                    } else {
                        Text(
                            text = "我已牢记，启用私密锁",
                            style = MaterialTheme.typography.titleMedium,
                            color = LuoBiColors.CardIvory,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "启用后可在「设置 → 私密锁管理」随时开启指纹/面容快捷解锁、修改主口令或调整后台自动上锁时间。",
                style = MaterialTheme.typography.labelSmall,
                color = LuoBiColors.InkMuted,
            )
            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

/**
 * 私密锁验证解锁弹窗（支持主口令输入 + 可选系统生物识别快捷解锁）。
 */
@Composable
fun VaultUnlockDialog(
    biometricEnabled: Boolean,
    hapticsEnabled: Boolean,
    onDismiss: () -> Unit,
    onUnlockWithPassphrase: suspend (String) -> Boolean,
    onUnlockWithBiometric: suspend () -> Boolean,
    onUnlocked: () -> Unit,
) {
    SecureScreenEffect(enabled = true)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = rememberLuoBiHaptic(enabled = hapticsEnabled)
    val canBiometric = remember(context, biometricEnabled) {
        biometricEnabled && BiometricAuthHelper.canUseBiometric(context)
    }

    var input by remember { mutableStateOf("") }
    var showPass by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var isVerifying by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!isVerifying) onDismiss() },
        containerColor = LuoBiColors.CardIvory,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = LuoBiColors.AccentPine,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("验证私密主口令", color = LuoBiColors.InkPrimary)
            }
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = "解锁后仅短期缓存在内存，切后台超时会自动重新上锁。",
                    style = MaterialTheme.typography.labelMedium,
                    color = LuoBiColors.InkSecondary,
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = input,
                    onValueChange = {
                        input = it
                        errorMsg = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("私密主口令") },
                    singleLine = true,
                    visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showPass = !showPass }) {
                            Icon(
                                imageVector = if (showPass) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = null,
                                tint = LuoBiColors.InkSecondary,
                            )
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LuoBiColors.AccentPine,
                        unfocusedBorderColor = LuoBiColors.DividerStroke,
                    ),
                )

                if (errorMsg != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = errorMsg!!,
                        style = MaterialTheme.typography.labelSmall,
                        color = LuoBiColors.StampVermilion,
                    )
                }

                if (canBiometric) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .luobiPressFeedback(enabled = !isVerifying) {
                                val act = context.findFragmentActivity()
                                if (act != null) {
                                    BiometricAuthHelper.authenticate(
                                        activity = act,
                                        onSuccess = {
                                            scope.launch {
                                                val ok = onUnlockWithBiometric()
                                                if (ok) {
                                                    haptic.confirm()
                                                    onUnlocked()
                                                } else {
                                                    errorMsg = "生物识别密钥已失效，请使用主口令解锁"
                                                }
                                            }
                                        },
                                        onError = { msg -> errorMsg = msg },
                                    )
                                }
                            },
                        shape = RoundedCornerShape(12.dp),
                        color = LuoBiColors.AccentPineSoft,
                        border = BorderStroke(1.dp, LuoBiColors.AccentPine.copy(alpha = 0.35f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Fingerprint,
                                contentDescription = null,
                                tint = LuoBiColors.AccentPine,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "使用指纹 / 面容快捷解锁",
                                style = MaterialTheme.typography.labelLarge,
                                color = LuoBiColors.AccentPine,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isVerifying && input.isNotEmpty(),
                onClick = {
                    isVerifying = true
                    scope.launch {
                        val ok = onUnlockWithPassphrase(input)
                        isVerifying = false
                        if (ok) {
                            haptic.confirm()
                            onUnlocked()
                        } else {
                            errorMsg = "主口令不正确，请重试"
                        }
                    }
                },
            ) {
                Text(
                    text = if (isVerifying) "验证中…" else "解锁",
                    color = LuoBiColors.AccentPine,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
        dismissButton = {
            TextButton(enabled = !isVerifying, onClick = onDismiss) {
                Text("取消", color = LuoBiColors.InkSecondary)
            }
        },
    )
}

/**
 * 验旧改主口令并全量重加密弹窗。
 */
@Composable
fun VaultChangePassphraseDialog(
    hapticsEnabled: Boolean,
    onDismiss: () -> Unit,
    onChangePassphrase: suspend (oldPass: String, newPass: String) -> Result<Int>,
    onChanged: (Int) -> Unit,
) {
    SecureScreenEffect(enabled = true)
    val scope = rememberCoroutineScope()
    val haptic = rememberLuoBiHaptic(enabled = hapticsEnabled)

    var oldPass by remember { mutableStateOf("") }
    var newPass by remember { mutableStateOf("") }
    var confirmPass by remember { mutableStateOf("") }
    var showPass by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var isWorking by remember { mutableStateOf(false) }
    val (strengthHint, isStrongNewPass) = remember(newPass) { evaluatePassphraseStrength(newPass) }

    AlertDialog(
        onDismissRequest = { if (!isWorking) onDismiss() },
        containerColor = LuoBiColors.CardIvory,
        title = { Text("修改私密主口令", color = LuoBiColors.InkPrimary) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Text(
                    text = "验证旧口令后，将自动使用新口令对全部私密资料重新加密。请牢记新口令，纯本地无法找回。",
                    style = MaterialTheme.typography.labelMedium,
                    color = LuoBiColors.InkSecondary,
                )
                OutlinedTextField(
                    value = oldPass,
                    onValueChange = { oldPass = it; errorMsg = null },
                    label = { Text("当前旧主口令") },
                    singleLine = true,
                    visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LuoBiColors.AccentPine,
                        unfocusedBorderColor = LuoBiColors.DividerStroke,
                    ),
                )
                OutlinedTextField(
                    value = newPass,
                    onValueChange = { newPass = it; errorMsg = null },
                    label = { Text("新主口令（至少 6 位）") },
                    singleLine = true,
                    visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showPass = !showPass }) {
                            Icon(
                                imageVector = if (showPass) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = null,
                                tint = LuoBiColors.InkSecondary,
                            )
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LuoBiColors.AccentPine,
                        unfocusedBorderColor = LuoBiColors.DividerStroke,
                    ),
                )
                Text(
                    text = strengthHint.ifBlank { "建议 6～8 位以上字母加数字更稳妥" },
                    style = MaterialTheme.typography.labelSmall,
                    color = when {
                        newPass.isNotEmpty() && newPass.length < 6 -> LuoBiColors.StampVermilion
                        isStrongNewPass -> LuoBiColors.AccentPine
                        else -> LuoBiColors.InkSecondary
                    },
                )
                OutlinedTextField(
                    value = confirmPass,
                    onValueChange = { confirmPass = it; errorMsg = null },
                    label = { Text("再次确认新主口令") },
                    singleLine = true,
                    visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LuoBiColors.AccentPine,
                        unfocusedBorderColor = LuoBiColors.DividerStroke,
                    ),
                )
                if (errorMsg != null) {
                    Text(
                        text = errorMsg!!,
                        style = MaterialTheme.typography.labelSmall,
                        color = LuoBiColors.StampVermilion,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isWorking && oldPass.isNotEmpty() && newPass.length >= 6 && confirmPass.isNotEmpty(),
                onClick = {
                    if (newPass != confirmPass) {
                        errorMsg = "两次输入的新主口令不一致"
                        return@TextButton
                    }
                    isWorking = true
                    scope.launch {
                        val res = onChangePassphrase(oldPass, newPass)
                        isWorking = false
                        res.fold(
                            onSuccess = { count ->
                                haptic.stamp()
                                onChanged(count)
                            },
                            onFailure = { e ->
                                errorMsg = e.message ?: "修改失败"
                            },
                        )
                    }
                },
            ) {
                Text(
                    text = if (isWorking) "重加密中…" else "确认修改",
                    color = LuoBiColors.AccentPine,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
        dismissButton = {
            TextButton(enabled = !isWorking, onClick = onDismiss) {
                Text("取消", color = LuoBiColors.InkSecondary)
            }
        },
    )
}
