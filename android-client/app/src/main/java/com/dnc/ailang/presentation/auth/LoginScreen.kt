package com.dnc.ailang.presentation.auth

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.dnc.ailang.presentation.components.SoftCard
import com.dnc.ailang.presentation.theme.AilangPalette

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
        onSaveServerUrl = viewModel::updateServerUrl,
    )
}

@Composable
fun LoginContent(
    uiState: AuthUiState,
    onLogin: (email: String, password: String) -> Unit,
    onRegister: (email: String, password: String, fullName: String) -> Unit,
    onSaveServerUrl: (String) -> Unit,
) {
    var isRegisterMode by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var fullName by remember { mutableStateOf("") }
    var showServerConfig by remember { mutableStateOf(false) }
    var titleTapCount by remember { mutableIntStateOf(0) }
    var serverInput by remember(uiState.serverUrl) { mutableStateOf(uiState.serverUrl) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AilangPalette.PearlCanvas),
    ) {
        // Subtle soft-sky ambient mist at top corner
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                color = AilangPalette.SkyBlue.copy(alpha = 0.08f),
                radius = size.width * 0.55f,
                center = Offset(size.width * 0.88f, size.height * 0.06f),
            )
            drawCircle(
                color = AilangPalette.Cobalt.copy(alpha = 0.06f),
                radius = size.width * 0.42f,
                center = Offset(size.width * 0.12f, size.height * 0.16f),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                IconButton(
                    onClick = { showServerConfig = !showServerConfig },
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(AilangPalette.PureWhite),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = "Cấu hình máy chủ",
                        tint = if (showServerConfig) AilangPalette.Cobalt else AilangPalette.MutedSlate,
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            Surface(
                modifier = Modifier
                    .size(64.dp)
                    .clickable {
                        titleTapCount += 1
                        if (titleTapCount >= 3) {
                            showServerConfig = !showServerConfig
                            titleTapCount = 0
                        }
                    },
                shape = RoundedCornerShape(20.dp),
                color = Color.Transparent,
                shadowElevation = 6.dp,
            ) {
                Box(
                    modifier = Modifier.background(
                        Brush.linearGradient(listOf(AilangPalette.Cobalt, AilangPalette.SkyBlue))
                    ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.School,
                        contentDescription = "English For Everyone",
                        tint = Color.White,
                        modifier = Modifier.size(30.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "English For Everyone",
                style = MaterialTheme.typography.headlineMedium,
                color = AilangPalette.SlateInk,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Tiếng Anh Mỹ • 4 Kỹ năng",
                style = MaterialTheme.typography.bodySmall,
                color = AilangPalette.MutedSlate,
            )

            Spacer(modifier = Modifier.height(24.dp))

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
                    onClick = { isRegisterMode = false },
                    modifier = Modifier.weight(1f),
                )
                ModeSegment(
                    label = "Đăng ký",
                    selected = isRegisterMode,
                    onClick = { isRegisterMode = true },
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            SoftCard {
                AnimatedContent(
                    targetState = isRegisterMode,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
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
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                colors = fieldColors,
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                        }

                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it },
                            label = { Text("Email") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = fieldColors,
                        )
                        Spacer(modifier = Modifier.height(12.dp))

                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("Mật khẩu") },
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = fieldColors,
                        )
                        Spacer(modifier = Modifier.height(16.dp))

                        uiState.errorMessage?.let { err ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(AilangPalette.CoralBg)
                                    .padding(10.dp),
                            ) {
                                Text(text = err, color = AilangPalette.CoralInk, style = MaterialTheme.typography.bodySmall)
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                        }

                        uiState.serverMessage?.let { msg ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(AilangPalette.MintBg)
                                    .padding(10.dp),
                            ) {
                                Text(text = msg, color = AilangPalette.MintInk, style = MaterialTheme.typography.bodySmall)
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                        }

                        if (uiState.isLoading) {
                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = AilangPalette.Cobalt)
                            }
                        } else {
                            Button(
                                onClick = {
                                    if (register) onRegister(email, password, fullName) else onLogin(email, password)
                                },
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = AilangPalette.Cobalt),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp),
                            ) {
                                Text(
                                    text = if (register) "Tạo tài khoản" else "Đăng nhập",
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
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
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = serverInput,
                            onValueChange = { serverInput = it },
                            label = { Text("IP / URL (VD: 192.168.1.15:8000)") },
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
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) AilangPalette.PureWhite else Color.Transparent,
        shadowElevation = if (selected) 2.dp else 0.dp,
    ) {
        Box(
            modifier = Modifier.padding(vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) AilangPalette.Cobalt else AilangPalette.MutedSlate,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            )
        }
    }
}
