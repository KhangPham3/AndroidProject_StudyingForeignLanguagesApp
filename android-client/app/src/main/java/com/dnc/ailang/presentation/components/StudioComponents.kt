package com.dnc.ailang.presentation.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.animateDpAsState
import com.dnc.ailang.R
import com.dnc.ailang.data.audio.UiSoundCue
import com.dnc.ailang.domain.model.PhonemeColor
import com.dnc.ailang.domain.model.PhonemeDiagnostic
import com.dnc.ailang.domain.model.ReminderConfig
import com.dnc.ailang.domain.model.ReminderPreset
import com.dnc.ailang.presentation.theme.AilangPalette
import com.dnc.ailang.presentation.theme.IpaFontFamily
import com.dnc.ailang.presentation.theme.LocalUiPreferencesStore
import com.dnc.ailang.presentation.theme.LocalUiSoundManager

@Composable
fun ThemeQuickToggleButton(
    modifier: Modifier = Modifier,
) {
    val isDark = AilangPalette.isDark
    val store = LocalUiPreferencesStore.current
    val soundManager = LocalUiSoundManager.current
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "theme_toggle_scale",
    )

    Surface(
        modifier = modifier
            .size(36.dp)
            .scale(scale)
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
            ) {
                store?.toggleDarkLight(isDark)
                soundManager?.play(UiSoundCue.TOGGLE)
                if (soundManager?.isHapticsEnabled() == true) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            },
        shape = CircleShape,
        color = AilangPalette.PureWhite,
        border = BorderStroke(1.dp, AilangPalette.SoftBorder),
    ) {
        Box(contentAlignment = Alignment.Center) {
            AnimatedContent(
                targetState = isDark,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                label = "theme_icon_morph",
            ) { dark ->
                Icon(
                    imageVector = if (dark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                    contentDescription = if (dark) "Chuyển chế độ sáng" else "Chuyển chế độ tối",
                    tint = if (dark) AilangPalette.Amber else AilangPalette.SlateInk,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
fun SoftCard(
    modifier: Modifier = Modifier,
    containerColor: Color = AilangPalette.PureWhite,
    borderColor: Color = AilangPalette.SoftBorder,
    padding: Dp = 18.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val isDark = AilangPalette.isDark
    val soundManager = LocalUiSoundManager.current
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (onClick != null && pressed) 0.975f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "soft_card_scale",
    )

    val cardMod = if (onClick != null) {
        modifier
            .fillMaxWidth()
            .scale(pressScale)
            .clip(RoundedCornerShape(16.dp))
            .clickable(interactionSource = interaction, indication = null) {
                soundManager?.play(UiSoundCue.TAP)
                if (soundManager?.isHapticsEnabled() == true) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                onClick()
            }
    } else {
        modifier.fillMaxWidth()
    }
    Surface(
        modifier = cardMod,
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = if (isDark) 0.dp else 1.dp,
    ) {
        Column(
            modifier = Modifier.padding(padding),
            content = content,
        )
    }
}

@Composable
fun AppBrandBadge(
    size: Dp = 64.dp,
    cornerRadius: Dp = 20.dp,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.size(size),
        shape = RoundedCornerShape(cornerRadius),
        color = AilangPalette.Cobalt,
        border = BorderStroke(
            width = 1.dp,
            color = AilangPalette.CobaltDeep.copy(alpha = 0.25f),
        ),
        shadowElevation = 1.dp,
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_launcher_foreground),
                contentDescription = "English For Everyone",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .scale(1.38f),
            )
        }
    }
}

@Composable
fun BouncyPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isLoading: Boolean = false,
    gradientColors: List<Color> = listOf(AilangPalette.CobaltDeep, AilangPalette.Cobalt, AilangPalette.SkyBlue),
) {
    val soundManager = LocalUiSoundManager.current
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressOffset by animateDpAsState(
        targetValue = if (enabled && !isLoading && pressed) 2.dp else 0.dp,
        animationSpec = tween(durationMillis = 80),
        label = "primary_btn_offset",
    )
    val baseColor = if (enabled) AilangPalette.CobaltDeep else AilangPalette.SoftBorder
    val faceColor = if (enabled) {
        if (gradientColors.size == 1) gradientColors.first() else AilangPalette.Cobalt
    } else {
        AilangPalette.SoftMist
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(
                enabled = enabled && !isLoading,
                interactionSource = interaction,
                indication = null,
            ) {
                soundManager?.play(UiSoundCue.TAP)
                if (soundManager?.isHapticsEnabled() == true) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                onClick()
            },
    ) {
        // Tactile physical bottom lip
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 3.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(baseColor),
        )
        // Matte pressable top face
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 3.dp)
                .offset(y = pressOffset)
                .clip(RoundedCornerShape(14.dp))
                .background(faceColor),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = isLoading,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                label = "primary_btn_content",
            ) { loading ->
                if (loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(21.dp),
                        color = Color.White,
                        strokeWidth = 2.5.dp,
                    )
                } else {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (enabled) Color.White else AilangPalette.MutedSlate,
                    )
                }
            }
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    icon: ImageVector,
    subtitle: String? = null,
    accentColor: Color = AilangPalette.Cobalt,
    accentBg: Color = AilangPalette.SoftCobaltBg,
    trailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(if (!subtitle.isNullOrBlank()) 28.dp else 16.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(accentColor),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = AilangPalette.SlateInk,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = AilangPalette.MutedSlate,
                )
            }
        }
        trailing?.invoke()
    }
}

@Composable
fun LogoutConfirmDialog(
    userName: String?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = AilangPalette.PureWhite,
        titleContentColor = AilangPalette.SlateInk,
        textContentColor = AilangPalette.MutedSlate,
        icon = {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(AilangPalette.CoralBg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Logout,
                    contentDescription = null,
                    tint = AilangPalette.CoralInk,
                    modifier = Modifier.size(22.dp),
                )
            }
        },
        title = {
            Text(
                text = "Đăng xuất tài khoản?",
                style = MaterialTheme.typography.titleLarge,
                color = AilangPalette.SlateInk,
            )
        },
        text = {
            val who = if (!userName.isNullOrBlank()) " ($userName)" else ""
            Text(
                text = "Bạn muốn đăng xuất khỏi phiên hiện tại$who? Dữ liệu học ngoại tuyến chưa đồng bộ vẫn được lưu an toàn trên thiết bị.",
                style = MaterialTheme.typography.bodyMedium,
                color = AilangPalette.MutedSlate,
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AilangPalette.Coral,
                    contentColor = Color.White,
                ),
            ) {
                Text("Đăng xuất", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Ở lại", color = AilangPalette.MutedSlate, fontWeight = FontWeight.SemiBold)
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReminderSettingsDialog(
    initialConfig: ReminderConfig,
    onSave: (ReminderConfig) -> Unit,
    onSendTest: (ReminderConfig) -> Unit,
    onDismiss: () -> Unit,
) {
    var enabled by remember(initialConfig) { mutableStateOf(initialConfig.enabled) }
    var preset by remember(initialConfig) { mutableStateOf(initialConfig.preset) }
    var customHoursText by remember(initialConfig) { mutableStateOf(initialConfig.customHours.toString()) }
    var customStartTime by remember(initialConfig) { mutableStateOf(initialConfig.customStartTime) }

    fun buildConfig(): ReminderConfig {
        val hours = customHoursText.trim().toIntOrNull()?.coerceIn(1, 24) ?: 2
        return ReminderConfig(
            enabled = enabled,
            preset = preset,
            customHours = hours,
            customStartTime = customStartTime.trim(),
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = AilangPalette.PureWhite,
        titleContentColor = AilangPalette.SlateInk,
        textContentColor = AilangPalette.MutedSlate,
        icon = {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(AilangPalette.SoftCobaltBg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.NotificationsActive,
                    contentDescription = null,
                    tint = AilangPalette.Cobalt,
                    modifier = Modifier.size(22.dp),
                )
            }
        },
        title = {
            Text(
                text = "Lịch thông báo học tập",
                style = MaterialTheme.typography.titleLarge,
                color = AilangPalette.SlateInk,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (enabled) "Đang bật nhắc học" else "Đang tắt nhắc học",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = AilangPalette.SlateInk,
                    )
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }

                Text(
                    text = "Chọn chu kỳ nhắc nhở:",
                    style = MaterialTheme.typography.labelMedium,
                    color = AilangPalette.MutedSlate,
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ReminderPreset.entries.forEach { opt ->
                        FilterChip(
                            selected = preset == opt,
                            onClick = { preset = opt },
                            label = { Text(opt.label) },
                            shape = RoundedCornerShape(999.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AilangPalette.Cobalt,
                                selectedLabelColor = Color.White,
                                containerColor = AilangPalette.SoftMist,
                            ),
                            border = null,
                        )
                    }
                }

                AnimatedVisibility(visible = preset == ReminderPreset.CUSTOM) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = customHoursText,
                            onValueChange = { customHoursText = it },
                            label = { Text("Chu kỳ tùy chỉnh (giờ, 1–24)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = customStartTime,
                            onValueChange = { customStartTime = it },
                            label = { Text("Mốc giờ bắt đầu (VD: 20:00, tùy chọn)") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                OutlinedButton(
                    onClick = { onSendTest(buildConfig()) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Gửi thử thông báo ngay")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(buildConfig()) },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AilangPalette.Cobalt),
            ) {
                Text("Lưu lịch nhắc", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Đóng", color = AilangPalette.MutedSlate, fontWeight = FontWeight.SemiBold)
            }
        },
    )
}

@Composable
fun SoftPill(
    text: String,
    backgroundColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
    singleLine: Boolean = false,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(7.dp))
            .background(backgroundColor)
            .padding(horizontal = 9.dp, vertical = 4.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = textColor,
            fontWeight = FontWeight.SemiBold,
            maxLines = if (singleLine) 1 else Int.MAX_VALUE,
            softWrap = !singleLine,
        )
    }
}

@Composable
fun PulsingMicButton(
    isRecording: Boolean,
    isWaiting: Boolean,
    amplitude: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val soundManager = LocalUiSoundManager.current
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "mic_press_scale",
    )

    val infinite = rememberInfiniteTransition(label = "mic_pulse")
    val ring1Progress by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1200, easing = FastOutSlowInEasing)),
        label = "ring1",
    )
    val ring2Progress by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1200, delayMillis = 500, easing = FastOutSlowInEasing)),
        label = "ring2",
    )

    val ampBoost = 1f + amplitude.coerceIn(0f, 1f) * 0.14f
    val micColor = when {
        isWaiting -> AilangPalette.SoftMist
        isRecording -> AilangPalette.Coral
        else -> AilangPalette.Cobalt
    }
    val micLipColor = when {
        isWaiting -> AilangPalette.SoftBorder
        isRecording -> AilangPalette.CoralInk
        else -> AilangPalette.CobaltDeep
    }

    Box(
        modifier = modifier.size(104.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (isRecording) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .scale((1f + 0.48f * ring1Progress) * ampBoost)
                    .border(
                        width = 1.5.dp,
                        color = AilangPalette.Coral.copy(alpha = (1f - ring1Progress) * 0.55f),
                        shape = CircleShape,
                    ),
            )
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .scale(1f + 0.34f * ring2Progress)
                    .border(
                        width = 1.dp,
                        color = AilangPalette.Coral.copy(alpha = (1f - ring2Progress) * 0.40f),
                        shape = CircleShape,
                    ),
            )
        } else if (!isWaiting) {
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .border(
                        width = 1.dp,
                        color = AilangPalette.SoftBorder,
                        shape = CircleShape,
                    ),
            )
        }

        if (isWaiting) {
            CircularProgressIndicator(
                modifier = Modifier.size(84.dp),
                color = AilangPalette.Cobalt,
                trackColor = AilangPalette.SoftMist,
                strokeWidth = 2.5.dp,
            )
        }

        // Tactile solid matte mic button with bottom lip
        Box(
            modifier = Modifier
                .size(width = 70.dp, height = 74.dp)
                .scale(pressScale)
                .clip(RoundedCornerShape(37.dp))
                .clickable(
                    enabled = !isWaiting,
                    interactionSource = interaction,
                    indication = null,
                ) {
                    soundManager?.play(if (isRecording) UiSoundCue.MIC_STOP else UiSoundCue.MIC_START)
                    if (soundManager?.isHapticsEnabled() == true) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                    onClick()
                },
            contentAlignment = Alignment.TopCenter,
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 3.dp)
                    .size(70.dp)
                    .clip(CircleShape)
                    .background(micLipColor),
            )
            Box(
                modifier = Modifier
                    .size(70.dp)
                    .clip(CircleShape)
                    .background(micColor),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = when {
                        isRecording -> Icons.Rounded.Stop
                        isWaiting -> Icons.Rounded.GraphicEq
                        else -> Icons.Rounded.Mic
                    },
                    contentDescription = "Ghi âm phát âm",
                    tint = if (isWaiting) AilangPalette.Cobalt else Color.White,
                    modifier = Modifier.size(30.dp),
                )
            }
        }
    }
}

@Composable
fun FluidWaveform(
    amplitude: Float,
    isActive: Boolean,
    barColor: Color,
    modifier: Modifier = Modifier,
) {
    val infinite = rememberInfiniteTransition(label = "fluid_wave")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 520, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "fluid_phase",
    )
    val smoothAmp by animateFloatAsState(
        targetValue = if (isActive) amplitude.coerceIn(0.24f, 1f) else 0.16f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "fluid_amp",
    )
    val profile = listOf(0.38f, 0.62f, 0.85f, 0.56f, 0.96f, 1.0f, 0.90f, 0.60f, 0.82f, 0.58f, 0.36f)

    Row(
        modifier = modifier.height(34.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        profile.forEachIndexed { idx, base ->
            val mod = if (isActive) {
                val p = if (idx % 2 == 0) phase else (1f - phase)
                0.55f + 0.45f * p
            } else {
                0.35f
            }
            val heightFrac = (base * smoothAmp * mod).coerceIn(0.16f, 1f)
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(32.dp * heightFrac)
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (isActive) barColor else AilangPalette.SoftBorder),
            )
        }
    }
}

@Composable
fun AnimatedScoreRing(
    score: Double,
    modifier: Modifier = Modifier,
    size: Dp = 96.dp,
) {
    var target by remember(score) { mutableFloatStateOf(0f) }
    LaunchedEffect(score) {
        target = (score.toFloat() / 100f).coerceIn(0f, 1f)
    }
    val progress by animateFloatAsState(
        targetValue = target,
        animationSpec = tween(durationMillis = 700, easing = FastOutSlowInEasing),
        label = "score_ring",
    )

    val ringColor = when {
        score >= 80.0 -> AilangPalette.Mint
        score >= 60.0 -> AilangPalette.Amber
        else -> AilangPalette.Coral
    }
    val trackColor = AilangPalette.SoftMist

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(size - 8.dp)) {
            val stroke = Stroke(width = 9.dp.toPx(), cap = StrokeCap.Round)
            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                style = stroke,
            )
            drawArc(
                color = ringColor,
                startAngle = -90f,
                sweepAngle = 360f * progress,
                useCenter = false,
                style = stroke,
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "%.0f".format(score),
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = AilangPalette.SlateInk,
            )
            Text(
                text = "điểm",
                style = MaterialTheme.typography.labelSmall,
                color = AilangPalette.MutedSlate,
            )
        }
    }
}

private data class WordPhonemeGroup(
    val word: String,
    val phonemes: List<PhonemeDiagnostic>,
    val worstColor: PhonemeColor,
)

private fun groupPhonemesByWord(phonemes: List<PhonemeDiagnostic>): List<WordPhonemeGroup> {
    if (phonemes.isEmpty()) return emptyList()
    val groups = mutableListOf<WordPhonemeGroup>()
    val currentList = mutableListOf<PhonemeDiagnostic>()
    var currentWord = phonemes.first().word

    fun flush() {
        if (currentList.isEmpty()) return
        val worst = when {
            currentList.any { it.color == PhonemeColor.RED } -> PhonemeColor.RED
            currentList.any { it.color == PhonemeColor.YELLOW } -> PhonemeColor.YELLOW
            else -> PhonemeColor.GREEN
        }
        groups += WordPhonemeGroup(
            word = currentWord.trimEnd('.', ',', '!', '?', ';', ':', '"', '\'').ifBlank { currentWord },
            phonemes = currentList.toList(),
            worstColor = worst,
        )
        currentList.clear()
    }

    for (ph in phonemes) {
        if (ph.word != currentWord && currentList.isNotEmpty()) {
            flush()
            currentWord = ph.word
        }
        currentList += ph
    }
    flush()
    return groups
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InteractivePhonemeRow(
    phonemes: List<PhonemeDiagnostic>,
    modifier: Modifier = Modifier,
) {
    val wordGroups = remember(phonemes) { groupPhonemesByWord(phonemes) }
    var selectedIdx by remember(phonemes) { mutableStateOf<Int?>(null) }
    val errorWords = remember(wordGroups) {
        wordGroups.filter { it.worstColor == PhonemeColor.RED }.map { it.word }.distinct().take(3)
    }

    Column(modifier = modifier.fillMaxWidth()) {
        if (errorWords.isNotEmpty()) {
            SoftPill(
                text = "Cần cải thiện: ${errorWords.joinToString(", ")}",
                backgroundColor = AilangPalette.CoralBg,
                textColor = AilangPalette.CoralInk,
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val mutedSlate = AilangPalette.MutedSlate
            val mintInk = AilangPalette.MintInk
            val amberInk = AilangPalette.AmberInk
            val coralInk = AilangPalette.CoralInk
            wordGroups.forEachIndexed { idx, group ->
                val (bg, fg) = when (group.worstColor) {
                    PhonemeColor.GREEN -> AilangPalette.MintBg to mintInk
                    PhonemeColor.YELLOW -> AilangPalette.AmberBg to amberInk
                    PhonemeColor.RED -> AilangPalette.CoralBg to coralInk
                }
                val isSelected = selectedIdx == idx
                val ipaText = remember(group, isSelected, mutedSlate, mintInk, amberInk, coralInk) {
                    buildAnnotatedString {
                        withStyle(
                            SpanStyle(
                                color = if (isSelected) Color.White.copy(alpha = 0.85f) else mutedSlate,
                            )
                        ) {
                            append("/")
                        }
                        group.phonemes.forEach { ph ->
                            val phColor = if (isSelected) {
                                Color.White
                            } else {
                                when (ph.color) {
                                    PhonemeColor.GREEN -> mintInk
                                    PhonemeColor.YELLOW -> amberInk
                                    PhonemeColor.RED -> coralInk
                                }
                            }
                            withStyle(SpanStyle(color = phColor, fontWeight = FontWeight.SemiBold)) {
                                append(ph.expected)
                            }
                        }
                        withStyle(
                            SpanStyle(
                                color = if (isSelected) Color.White.copy(alpha = 0.85f) else mutedSlate,
                            )
                        ) {
                            append("/")
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isSelected) fg else bg)
                        .clickable { selectedIdx = if (isSelected) null else idx }
                        .padding(horizontal = 11.dp, vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = group.word,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (isSelected) Color.White else fg,
                    )
                    Text(
                        text = ipaText,
                        fontSize = 11.sp,
                        fontFamily = IpaFontFamily,
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = selectedIdx != null && selectedIdx in wordGroups.indices,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            selectedIdx?.let { idx ->
                val group = wordGroups[idx]
                val issuePhonemes = group.phonemes.filter { it.color != PhonemeColor.GREEN }
                Spacer(modifier = Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(AilangPalette.SoftMist)
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "${group.word}  /${group.phonemes.joinToString("") { it.expected }}/",
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = IpaFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = AilangPalette.SlateInk,
                    )
                    if (issuePhonemes.isEmpty()) {
                        Text(
                            text = "Phát âm chuẩn tất cả ${group.phonemes.size} âm vị.",
                            style = MaterialTheme.typography.bodySmall,
                            color = AilangPalette.MintInk,
                        )
                    } else {
                        issuePhonemes.forEach { ph ->
                            val ink = if (ph.color == PhonemeColor.RED) AilangPalette.CoralInk else AilangPalette.AmberInk
                            Text(
                                text = "• chuẩn /${ph.expected}/ → bạn đọc /${ph.actual}/ (GOP ${"%.2f".format(ph.gop)})",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = IpaFontFamily,
                                color = ink,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BouncyPillButton(
    label: String,
    backgroundColor: Color,
    textColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val soundManager = LocalUiSoundManager.current
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (enabled && pressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "bouncy_pill",
    )

    TextButton(
        onClick = {
            soundManager?.play(UiSoundCue.TAP)
            if (soundManager?.isHapticsEnabled() == true) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            onClick()
        },
        enabled = enabled,
        interactionSource = interaction,
        modifier = modifier
            .scale(scale)
            .height(42.dp),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, textColor.copy(alpha = if (enabled) 0.22f else 0.10f)),
        colors = ButtonDefaults.textButtonColors(
            containerColor = backgroundColor,
            contentColor = textColor,
            disabledContainerColor = backgroundColor.copy(alpha = 0.55f),
            disabledContentColor = textColor.copy(alpha = 0.45f),
        ),
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
