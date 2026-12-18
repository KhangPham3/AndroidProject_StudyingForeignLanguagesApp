package com.dnc.ailang.presentation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dnc.ailang.AilangApplication
import com.dnc.ailang.data.audio.AudioRecorderManager
import com.dnc.ailang.domain.model.UserRole
import com.dnc.ailang.domain.usecase.GetDailyPlanUseCase
import com.dnc.ailang.domain.usecase.RecordReviewUseCase
import com.dnc.ailang.domain.usecase.SubmitAssignmentUseCase
import com.dnc.ailang.presentation.admin.AdminDashboardScreen
import com.dnc.ailang.presentation.admin.AdminViewModel
import com.dnc.ailang.presentation.assignments.AssignmentsScreen
import com.dnc.ailang.presentation.assignments.AssignmentsViewModel
import com.dnc.ailang.presentation.auth.AuthViewModel
import com.dnc.ailang.presentation.auth.LoginScreen
import com.dnc.ailang.presentation.components.SoftPill
import com.dnc.ailang.presentation.study.DailyStudyScreen
import com.dnc.ailang.presentation.study.StudyViewModel
import com.dnc.ailang.presentation.theme.AilangPalette

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainNavHost(
    app: AilangApplication,
    onRequestAudioPermission: () -> Unit,
    hasAudioPermission: () -> Boolean,
) {
    val authViewModel: AuthViewModel = viewModel(
        factory = simpleFactory { AuthViewModel(app.authRepository) }
    )
    val authState by authViewModel.uiState.collectAsState()

    if (!authState.isAuthenticated) {
        LoginScreen(viewModel = authViewModel, onAuthenticated = {})
        return
    }

    val userScopeKey = "${authState.userId ?: "anon"}_${authState.role.name}"

    if (authState.role == UserRole.ADMIN || authState.role == UserRole.LECTURER) {
        val isAdmin = authState.role == UserRole.ADMIN
        val adminViewModel: AdminViewModel = viewModel(
            key = "admin_$userScopeKey",
            factory = simpleFactory {
                AdminViewModel(
                    adminRepository = app.adminRepository,
                    isAdmin = isAdmin,
                )
            },
        )
        AdminDashboardScreen(
            viewModel = adminViewModel,
            fullName = authState.fullName,
            onLogout = authViewModel::logout,
        )
        return
    }

    var selectedTab by remember(userScopeKey) { mutableIntStateOf(0) }

    val studyViewModel: StudyViewModel = viewModel(
        key = "study_$userScopeKey",
        factory = simpleFactory {
            StudyViewModel(
                getDailyPlanUseCase = GetDailyPlanUseCase(app.studyRepository),
                recordReviewUseCase = RecordReviewUseCase(app.studyRepository),
                authRepository = app.authRepository,
                audioRecorderManager = AudioRecorderManager(),
                speechWebSocketClient = app.speechWebSocketClient,
                ttsManager = app.ttsManager,
                pcmAudioPlayer = app.pcmAudioPlayer,
            )
        }
    )

    val assignmentsViewModel: AssignmentsViewModel = viewModel(
        key = "assign_$userScopeKey",
        factory = simpleFactory {
            AssignmentsViewModel(
                submitAssignmentUseCase = SubmitAssignmentUseCase(app.assignmentRepository),
                authRepository = app.authRepository,
                ttsManager = app.ttsManager,
                audioRecorderManager = AudioRecorderManager(),
                speechWebSocketClient = app.speechWebSocketClient,
                pcmAudioPlayer = app.pcmAudioPlayer,
            )
        }
    )

    val studyState by studyViewModel.uiState.collectAsState()
    val assignState by assignmentsViewModel.uiState.collectAsState()
    val totalPendingSync = studyState.pendingSyncCount + assignState.pendingSyncCount

    Scaffold(
        containerColor = AilangPalette.PearlCanvas,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = AilangPalette.PearlCanvas,
                    titleContentColor = AilangPalette.SlateInk,
                ),
                title = {
                    Text(
                        text = "English For Everyone",
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                actions = {
                    AnimatedVisibility(visible = totalPendingSync > 0) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(end = 4.dp),
                        ) {
                            SoftPill(
                                text = "Chờ đồng bộ ($totalPendingSync)",
                                backgroundColor = AilangPalette.AmberBg,
                                textColor = AilangPalette.AmberInk,
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                    }
                    IconButton(onClick = { authViewModel.logout() }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Logout,
                            contentDescription = "Đăng xuất",
                            tint = AilangPalette.MutedSlate,
                            modifier = Modifier.size(21.dp),
                        )
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar(
                containerColor = AilangPalette.PureWhite,
                tonalElevation = 0.dp,
            ) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Rounded.GraphicEq, contentDescription = "Luyện tập") },
                    label = { Text("Luyện tập") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = AilangPalette.Cobalt,
                        selectedTextColor = AilangPalette.Cobalt,
                        indicatorColor = AilangPalette.SoftCobaltBg,
                        unselectedIconColor = AilangPalette.MutedSlate,
                        unselectedTextColor = AilangPalette.MutedSlate,
                    ),
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.AutoMirrored.Rounded.Assignment, contentDescription = "Bài tập") },
                    label = { Text("Bài tập") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = AilangPalette.Cobalt,
                        selectedTextColor = AilangPalette.Cobalt,
                        indicatorColor = AilangPalette.SoftCobaltBg,
                        unselectedIconColor = AilangPalette.MutedSlate,
                        unselectedTextColor = AilangPalette.MutedSlate,
                    ),
                )
            }
        },
    ) { innerPadding ->
        Crossfade(
            targetState = selectedTab,
            modifier = Modifier.padding(innerPadding),
            label = "main_tab_crossfade",
        ) { tab ->
            if (tab == 0) {
                DailyStudyScreen(
                    viewModel = studyViewModel,
                    onRequestAudioPermission = onRequestAudioPermission,
                    hasAudioPermission = hasAudioPermission,
                )
            } else {
                AssignmentsScreen(
                    viewModel = assignmentsViewModel,
                    onRequestAudioPermission = onRequestAudioPermission,
                    hasAudioPermission = hasAudioPermission,
                )
            }
        }
    }
}

private inline fun <reified VM : ViewModel> simpleFactory(crossinline creator: () -> VM): ViewModelProvider.Factory {
    return object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = creator() as T
    }
}
