package com.dnc.ailang.presentation.auth

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.dnc.ailang.data.audio.UiSoundCue
import com.dnc.ailang.presentation.components.AppBrandBadge
import com.dnc.ailang.presentation.components.BouncyPrimaryButton
import com.dnc.ailang.presentation.components.SoftCard
import com.dnc.ailang.presentation.components.SoftPill
import com.dnc.ailang.presentation.components.ThemeQuickToggleButton
import com.dnc.ailang.presentation.theme.AilangPalette
import com.dnc.ailang.presentation.theme.LocalUiSoundManager
import kotlinx.coroutines.delay

@Composable
fun LoginScreen(
    viewModel: AuthViewModel,
    onAuthenticated: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsState()

    LaunchedEffect(uiState.isAuthenticated) {
        if (uiState.isAuthenticated) {
            onAuthenticated()
        }
    }

    LoginContent(
        uiState = uiState,
        onLogin = viewModel::login,
        onRegister = viewModel::register,
        onClearMessages = viewModel::clearMessages,
        onSaveServerUrl = viewModel::updateServerUrl,
    )
}

@Composable
fun LoginContent(
    uiState: AuthUiState,
    onLogin: (username: String, password: String, rememberMe: Boolean) -> Unit,
    onRegister: (username: String, email: String, password: String, fullName: String) -> Unit,
    onClearMessages: () -> Unit,
    onSaveServerUrl: (String) -> Unit,
) {
    var isRegisterMode by remember { mutableStateOf(false) }
    var fullName by remember { mutableStateOf("") }
    var username by remember(uiState.savedUsername, uiState.savedRememberMe) {
        mutableStateOf(if (uiState.savedRememberMe) uiState.savedUsername else "")
    }
    var email by remember { mutableStateOf("") }
    var password by remember(uiState.savedPassword, uiState.savedRememberMe) {
        mutableStateOf(if (uiState.savedRememberMe) uiState.savedPassword else "")
    }
    var rememberMe by remember(uiState.savedRememberMe) { mutableStateOf(uiState.savedRememberMe) }
    var passwordVisible by remember { mutableStateOf(false) }
    var showServerConfig by remember { mutableStateOf(false) }
    var titleTapCount by remember { mutableIntStateOf(0) }
    var serverInput by remember(uiState.serverUrl) { mutableStateOf(uiState.serverUrl) }

    var heroVisible by remember { mutableStateOf(false) }
    var formVisible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        heroVisible = true
        delay(90)
        formVisible = true
    }

    val logoInteraction = remember { MutableInteractionSource() }
    val logoPressed by logoInteraction.collectIsPressedAsState()
    val logoScale by animateFloatAsState(
        targetValue = if (logoPressed) 0.91f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "login_logo_scale",
    )

    val soundManager = LocalUiSoundManager.current
    val arcColor = AilangPalette.SlateInk.copy(alpha = 0.08f)
    val accentLine = AilangPalette.Cobalt.copy(alpha = 0.14f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AilangPalette.PearlCanvas),
    ) {
        // Subtle editorial book-cover linework
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                color = arcColor,
                radius = size.width * 0.58f,
                center = Offset(size.width * 0.96f, size.height * 0.02f),
                style = Stroke(width = 1.5f),
            )
            drawCircle(
                color = accentLine,
                radius = size.width * 0.42f,
                center = Offset(size.width * 0.96f, size.height * 0.02f),
                style = Stroke(width = 1f),
            )
            drawCircle(
                color = arcColor,
                radius = size.width * 0.48f,
                center = Offset(size.width * 0.04f, size.height * 0.96f),
                style = Stroke(width = 1.5f),
            )
        }

        ThemeQuickToggleButton(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 12.dp, end = 16.dp),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(modifier = Modifier.height(28.dp))

            AnimatedVisibility(
                visible = heroVisible,
                enter = fadeIn(tween(360, easing = FastOutSlowInEasing)) +
                    slideInVertically(tween(360, easing = FastOutSlowInEasing)) { -it / 4 },
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    AppBrandBadge(
                        size = 78.dp,
                        cornerRadius = 24.dp,
                        modifier = Modifier
                            .scale(logoScale)
                            .clickable(
                                interactionSource = logoInteraction,
                                indication = null,
                            ) {
                                titleTapCount += 1
                                if (titleTapCount >= 5) {
                                    showServerConfig = !showServerConfig
                                    titleTapCount = 0
                                }
                            },
                    )

                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "English For Everyone",
                        style = MaterialTheme.typography.headlineMedium,
                        color = AilangPalette.SlateInk,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Luyện nói & phát âm tiếng Anh Mỹ mỗi ngày",
                        style = MaterialTheme.typography.bodySmall,
                        color = AilangPalette.MutedSlate,
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            AnimatedVisibility(
                visible = formVisible,
                enter = fadeIn(tween(380, easing = FastOutSlowInEasing)) +
                    slideInVertically(tween(380, easing = FastOutSlowInEasing)) { it / 6 },
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    fun switchAuthMode(toRegister: Boolean) {
                        if (isRegisterMode != toRegister) {
                            soundManager?.play(UiSoundCue.TAB_SWITCH)
                            isRegisterMode = toRegister
                            fullName = ""
                            email = ""
                            passwordVisible = false
                            if (toRegister) {
                                username = ""
                                password = ""
                            } else {
                                if (uiState.savedRememberMe) {
                                    username = uiState.savedUsername
                                    password = uiState.savedPassword
                                    rememberMe = true
                                } else {
                                    username = ""
                                    password = ""
                                }
                            }
                            onClearMessages()
                        }
                    }

                    // Mode switcher pill
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(AilangPalette.SoftMist)
                            .padding(4.dp),
                    ) {
                        ModeSegment(
                            label = "Đăng nhập",
                            selected = !isRegisterMode,
                            onClick = { switchAuthMode(false) },
                            modifier = Modifier.weight(1f),
                        )
                        ModeSegment(
                            label = "Đăng ký",
                            selected = isRegisterMode,
                            onClick = { switchAuthMode(true) },
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    SoftCard {
                        AnimatedContent(
                            targetState = isRegisterMode,
                            transitionSpec = {
                                val toRegister = targetState
                                (slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { w ->
                                    if (toRegister) w / 4 else -w / 4
                                } + fadeIn(tween(240)))
                                    .togetherWith(
                                        slideOutHorizontally(tween(210, easing = FastOutSlowInEasing)) { w ->
                                            if (toRegister) -w / 5 else w / 5
                                        } + fadeOut(tween(180))
                                    )
                            },
                            label = "auth_mode_switch",
                        ) { register ->
                            val fieldColors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = AilangPalette.Cobalt,
                                unfocusedBorderColor = AilangPalette.SoftBorder,
                                focusedContainerColor = AilangPalette.PearlCanvas.copy(alpha = 0.45f),
                                unfocusedContainerColor = AilangPalette.PearlCanvas.copy(alpha = 0.45f),
                            )
                            Column {
                                if (register) {
                                    OutlinedTextField(
                                        value = fullName,
                                        onValueChange = { fullName = it },
                                        label = { Text("Họ và tên") },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Rounded.Person,
                                                contentDescription = null,
                                                tint = AilangPalette.MutedSlate,
                                            )
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        singleLine = true,
                                        shape = RoundedCornerShape(14.dp),
                                        colors = fieldColors,
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))

                                    OutlinedTextField(
                                        value = username,
                                        onValueChange = { username = it },
                                        label = { Text("Tên đăng nhập") },
                                        placeholder = { Text("VD: khang_dnc") },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Rounded.Person,
                                                contentDescription = null,
                                                tint = AilangPalette.Cobalt,
                                            )
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        singleLine = true,
                                        shape = RoundedCornerShape(14.dp),
                                        colors = fieldColors,
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))

                                    OutlinedTextField(
                                        value = email,
                                        onValueChange = { email = it },
                                        label = { Text("Email") },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Rounded.Email,
                                                contentDescription = null,
                                                tint = AilangPalette.MutedSlate,
                                            )
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        singleLine = true,
                                        shape = RoundedCornerShape(14.dp),
                                        colors = fieldColors,
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                } else {
                                    OutlinedTextField(
                                        value = username,
                                        onValueChange = { username = it },
                                        label = { Text("Tên đăng nhập (hoặc Email)") },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Rounded.Person,
                                                contentDescription = null,
                                                tint = AilangPalette.MutedSlate,
                                            )
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        singleLine = true,
                                        shape = RoundedCornerShape(14.dp),
                                        colors = fieldColors,
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                }

                                OutlinedTextField(
                                    value = password,
                                    onValueChange = { password = it },
                                    label = { Text("Mật khẩu") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Lock,
                                            contentDescription = null,
                                            tint = AilangPalette.MutedSlate,
                                        )
                                    },
                                    trailingIcon = {
                                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                            Icon(
                                                imageVector = if (passwordVisible) {
                                                    Icons.Rounded.VisibilityOff
                                                } else {
                                                    Icons.Rounded.Visibility
                                                },
                                                contentDescription = if (passwordVisible) "Ẩn mật khẩu" else "Hiện mật khẩu",
                                                tint = AilangPalette.MutedSlate,
                                            )
                                        }
                                    },
                                    visualTransformation = if (passwordVisible) {
                                        VisualTransformation.None
                                    } else {
                                        PasswordVisualTransformation()
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = fieldColors,
                                )

                                if (!register) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                            ) { rememberMe = !rememberMe },
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Checkbox(
                                            checked = rememberMe,
                                            onCheckedChange = { rememberMe = it },
                                            colors = CheckboxDefaults.colors(
                                                checkedColor = AilangPalette.Cobalt,
                                            ),
                                        )
                                        Text(
                                            text = "Ghi nhớ mật khẩu",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = AilangPalette.SlateInk,
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                } else {
                                    Spacer(modifier = Modifier.height(16.dp))
                                }

                                AnimatedVisibility(visible = !uiState.errorMessage.isNullOrBlank()) {
                                    uiState.errorMessage?.let { err ->
                                        Column {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(AilangPalette.CoralBg)
                                                    .padding(10.dp),
                                            ) {
                                                Text(
                                                    text = err,
                                                    color = AilangPalette.CoralInk,
                                                    style = MaterialTheme.typography.bodySmall,
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(10.dp))
                                        }
                                    }
                                }

                                AnimatedVisibility(visible = !uiState.serverMessage.isNullOrBlank()) {
                                    uiState.serverMessage?.let { msg ->
                                        Column {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(AilangPalette.MintBg)
                                                    .padding(10.dp),
                                            ) {
                                                Text(
                                                    text = msg,
                                                    color = AilangPalette.MintInk,
                                                    style = MaterialTheme.typography.bodySmall,
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(10.dp))
                                        }
                                    }
                                }

                                BouncyPrimaryButton(
                                    text = if (register) "Tạo tài khoản" else "Đăng nhập",
                                    isLoading = uiState.isLoading,
                                    onClick = {
                                        if (register) {
                                            onRegister(username, email, password, fullName)
                                        } else {
                                            onLogin(username, password, rememberMe)
                                        }
                                    },
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    SoftPill(
                        text = "Luyện nói IPA AI  •  Ôn tập FSRS  •  4 Kỹ năng",
                        backgroundColor = AilangPalette.SoftCobaltBg,
                        textColor = AilangPalette.Cobalt,
                    )
                }
            }

            AnimatedVisibility(
                visible = showServerConfig,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                Column {
                    Spacer(modifier = Modifier.height(14.dp))
                    SoftCard {
                        Text(
                            text = "Máy chủ API",
                            style = MaterialTheme.typography.titleSmall,
                            color = AilangPalette.SlateInk,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        HorizontalDivider(color = AilangPalette.DividerLine)
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedTextField(
                            value = serverInput,
                            onValueChange = { serverInput = it },
                            label = { Text("URL / IP (VD: https://... hoặc 192.168.1.15:8000)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { onSaveServerUrl(serverInput) },
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text("Lưu")
                            }
                            TextButton(onClick = {
                                serverInput = ""
                                onSaveServerUrl("")
                            }) {
                                Text("Mặc định", color = AilangPalette.MutedSlate)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeSegment(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "mode_seg_scale",
    )
    val bgColor by animateColorAsState(
        targetValue = if (selected) AilangPalette.PureWhite else Color.Transparent,
        animationSpec = tween(200),
        label = "mode_seg_bg",
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) AilangPalette.Cobalt else AilangPalette.MutedSlate,
        animationSpec = tween(200),
        label = "mode_seg_fg",
    )

    Surface(
        modifier = modifier
            .scale(scale)
            .clip(RoundedCornerShape(12.dp))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        shadowElevation = if (selected) 2.dp else 0.dp,
    ) {
        Box(
            modifier = Modifier.padding(vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = textColor,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            )
        }
    }
}
