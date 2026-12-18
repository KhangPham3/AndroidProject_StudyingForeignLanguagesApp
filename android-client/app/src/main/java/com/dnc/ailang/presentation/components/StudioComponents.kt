package com.dnc.ailang.presentation.components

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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dnc.ailang.domain.model.PhonemeColor
import com.dnc.ailang.domain.model.PhonemeDiagnostic
import com.dnc.ailang.presentation.theme.AilangPalette
import com.dnc.ailang.presentation.theme.IpaFontFamily

@Composable
fun SoftCard(
    modifier: Modifier = Modifier,
    containerColor: Color = AilangPalette.PureWhite,
    borderColor: Color = AilangPalette.SoftBorder,
    padding: Dp = 18.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val cardMod = if (onClick != null) {
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
    } else {
        modifier.fillMaxWidth()
    }
    Surface(
        modifier = cardMod,
        shape = RoundedCornerShape(22.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = 2.dp,
    ) {
        Column(
            modifier = Modifier.padding(padding),
            content = content,
        )
    }
}

@Composable
fun SoftPill(
    text: String,
    backgroundColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(backgroundColor)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = textColor,
            fontWeight = FontWeight.SemiBold,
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
    val buttonBrush = if (isRecording) {
        Brush.linearGradient(listOf(AilangPalette.Coral, Color(0xFFFB7185)))
    } else {
        Brush.linearGradient(listOf(AilangPalette.Cobalt, AilangPalette.SkyBlue))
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
                    .clip(CircleShape)
                    .background(AilangPalette.Coral.copy(alpha = (1f - ring1Progress) * 0.28f)),
            )
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .scale(1f + 0.36f * ring2Progress)
                    .clip(CircleShape)
                    .background(AilangPalette.Coral.copy(alpha = (1f - ring2Progress) * 0.22f)),
            )
        } else if (!isWaiting) {
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .clip(CircleShape)
                    .background(AilangPalette.SoftCobaltBg),
            )
        }

        if (isWaiting) {
            CircularProgressIndicator(
                modifier = Modifier.size(84.dp),
                color = AilangPalette.Cobalt,
                trackColor = AilangPalette.SoftCobaltBg,
                strokeWidth = 3.dp,
            )
        }

        Surface(
            modifier = Modifier
                .size(70.dp)
                .scale(pressScale)
                .clip(CircleShape)
                .clickable(
                    enabled = !isWaiting,
                    interactionSource = interaction,
                    indication = null,
                    onClick = onClick,
                ),
            shape = CircleShape,
            color = Color.Transparent,
            shadowElevation = 6.dp,
        ) {
            Box(
                modifier = Modifier.background(if (isWaiting) Brush.linearGradient(listOf(AilangPalette.SoftMist, AilangPalette.SoftMist)) else buttonBrush),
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

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(size - 8.dp)) {
            val stroke = Stroke(width = 9.dp.toPx(), cap = StrokeCap.Round)
            drawArc(
                color = AilangPalette.SoftMist,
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
            wordGroups.forEachIndexed { idx, group ->
                val (bg, fg) = when (group.worstColor) {
                    PhonemeColor.GREEN -> AilangPalette.MintBg to AilangPalette.MintInk
                    PhonemeColor.YELLOW -> AilangPalette.AmberBg to AilangPalette.AmberInk
                    PhonemeColor.RED -> AilangPalette.CoralBg to AilangPalette.CoralInk
                }
                val isSelected = selectedIdx == idx
                val ipaText = remember(group, isSelected) {
                    buildAnnotatedString {
                        withStyle(
                            SpanStyle(
                                color = if (isSelected) Color.White.copy(alpha = 0.85f) else AilangPalette.MutedSlate,
                            )
                        ) {
                            append("/")
                        }
                        group.phonemes.forEach { ph ->
                            val phColor = if (isSelected) {
                                Color.White
                            } else {
                                when (ph.color) {
                                    PhonemeColor.GREEN -> AilangPalette.MintInk
                                    PhonemeColor.YELLOW -> AilangPalette.AmberInk
                                    PhonemeColor.RED -> AilangPalette.CoralInk
                                }
                            }
                            withStyle(SpanStyle(color = phColor, fontWeight = FontWeight.SemiBold)) {
                                append(ph.expected)
                            }
                        }
                        withStyle(
                            SpanStyle(
                                color = if (isSelected) Color.White.copy(alpha = 0.85f) else AilangPalette.MutedSlate,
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
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "bouncy_pill",
    )

    TextButton(
        onClick = onClick,
        interactionSource = interaction,
        modifier = modifier
            .scale(scale)
            .height(42.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.textButtonColors(
            containerColor = backgroundColor,
            contentColor = textColor,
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
