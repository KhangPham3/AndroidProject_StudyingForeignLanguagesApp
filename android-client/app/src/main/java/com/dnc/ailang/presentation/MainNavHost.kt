package com.dnc.ailang.presentation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dnc.ailang.AilangApplication
import com.dnc.ailang.data.audio.AudioRecorderManager
import com.dnc.ailang.data.audio.UiHapticStyle
import com.dnc.ailang.data.audio.UiSoundCue
import com.dnc.ailang.data.remote.SpeechWebSocketClient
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
import com.dnc.ailang.presentation.components.AppBrandBadge
import com.dnc.ailang.presentation.components.LogoutConfirmDialog
import com.dnc.ailang.presentation.components.ReminderSettingsDialog
import com.dnc.ailang.presentation.components.SoftPill
import com.dnc.ailang.presentation.components.ThemeQuickToggleButton
import com.dnc.ailang.presentation.placement.PlacementTestScreen
import com.dnc.ailang.presentation.placement.PlacementViewModel
import com.dnc.ailang.presentation.profile.ProfileScreen
import com.dnc.ailang.presentation.profile.ProfileViewModel
import com.dnc.ailang.presentation.study.DailyStudyScreen
import com.dnc.ailang.presentation.study.StudyViewModel
import com.dnc.ailang.presentation.theme.AilangPalette
import com.dnc.ailang.presentation.theme.EditorialSerif
import com.dnc.ailang.presentation.theme.LocalUiSoundManager
import com.dnc.ailang.worker.StudyReminderManager

private enum class RootStage {
    LOGIN,
    LEARNER,
    STAFF,
}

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
    var showLogoutDialog by remember { mutableStateOf(false) }

    val rootStage = when {
        !authState.isAuthenticated -> RootStage.LOGIN
        authState.role == UserRole.ADMIN || authState.role == UserRole.LECTURER -> RootStage.STAFF
        else -> RootStage.LEARNER
    }

    if (showLogoutDialog && authState.isAuthenticated) {
        LogoutConfirmDialog(
            userName = authState.fullName,
            onConfirm = {
                showLogoutDialog = false
                authViewModel.logout()
            },
            onDismiss = { showLogoutDialog = false },
        )
    }

    AnimatedContent(
        targetState = rootStage,
        transitionSpec = {
            if (initialState == RootStage.LOGIN && targetState != RootStage.LOGIN) {
                (fadeIn(tween(340, easing = FastOutSlowInEasing)) +
                    slideInVertically(tween(340, easing = FastOutSlowInEasing)) { it / 14 } +
                    scaleIn(tween(340, easing = FastOutSlowInEasing), initialScale = 0.96f))
                    .togetherWith(
                        fadeOut(tween(220)) + scaleOut(tween(220), targetScale = 1.03f)
                    )
            } else {
                (fadeIn(tween(320, easing = FastOutSlowInEasing)) +
                    scaleIn(tween(320, easing = FastOutSlowInEasing), initialScale = 0.96f))
                    .togetherWith(
                        fadeOut(tween(240)) +
                            slideOutVertically(tween(240)) { it / 16 }
                    )
            }
        },
        label = "root_stage_transition",
    ) { stage ->
        when (stage) {
            RootStage.LOGIN -> {
                LoginScreen(viewModel = authViewModel, onAuthenticated = {})
            }

            RootStage.STAFF -> {
                val userScopeKey = "${authState.userId ?: "anon"}_${authState.role.name}"
                val isAdmin = authState.role == UserRole.ADMIN
                var showStaffProfile by rememberSaveable(userScopeKey) { mutableStateOf(false) }
                val adminViewModel: AdminViewModel = viewModel(
                    key = "admin_$userScopeKey",
                    factory = simpleFactory {
                        AdminViewModel(
                            adminRepository = app.adminRepository,
                            isAdmin = isAdmin,
                        )
                    },
                )
                val staffProfileViewModel: ProfileViewModel = viewModel(
                    key = "staff_profile_$userScopeKey",
                    factory = simpleFactory {
                        ProfileViewModel(
                            authRepository = app.authRepository,
                            onUserUpdated = authViewModel::syncProfileSnapshot,
                        )
                    },
                )
                if (showStaffProfile) {
                    BackHandler(enabled = true) { showStaffProfile = false }
                    Scaffold(
                        containerColor = AilangPalette.PearlCanvas,
                        topBar = {
                            TopAppBar(
                                colors = TopAppBarDefaults.topAppBarColors(
                                    containerColor = AilangPalette.PearlCanvas,
                                    titleContentColor = AilangPalette.SlateInk,
                                ),
                                navigationIcon = {
                                    IconButton(onClick = { showStaffProfile = false }) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                            contentDescription = "Quay lại",
                                        )
                                    }
                                },
                                title = { Text("Hồ sơ tài khoản", style = MaterialTheme.typography.titleMedium) },
                            )
                        },
                    ) { pad ->
                        Box(modifier = Modifier.padding(pad)) {
                            ProfileScreen(
                                viewModel = staffProfileViewModel,
                                onLogout = { showLogoutDialog = true },
                            )
                        }
                    }
                } else {
                    AdminDashboardScreen(
                        viewModel = adminViewModel,
                        fullName = authState.fullName,
                        onOpenProfile = {
                            staffProfileViewModel.refreshAll()
                            showStaffProfile = true
                        },
                        onLogout = { showLogoutDialog = true },
                    )
                }
            }

            RootStage.LEARNER -> {
                val context = LocalContext.current
                val userScopeKey = "${authState.userId ?: "anon"}_${authState.role.name}"
                var selectedTab by rememberSaveable(userScopeKey) { mutableIntStateOf(0) }
                var showReminderDialog by remember { mutableStateOf(false) }
                var reminderConfig by remember {
                    mutableStateOf(StudyReminderManager.loadConfig(context))
                }

                val studyViewModel: StudyViewModel = viewModel(
                    key = "study_$userScopeKey",
                    factory = simpleFactory {
                        StudyViewModel(
                            getDailyPlanUseCase = GetDailyPlanUseCase(app.studyRepository),
                            recordReviewUseCase = RecordReviewUseCase(app.studyRepository),
                            authRepository = app.authRepository,
                            audioRecorderManager = AudioRecorderManager(app),
                            speechWebSocketClient = SpeechWebSocketClient(
                                app.okHttpClient,
                                app.tokenStore,
                                app.serverAutoDiscoverer,
                            ),
                            ttsManager = app.ttsManager,
                            pcmAudioPlayer = app.pcmAudioPlayer,
                        )
                    }
                )

                val placementViewModel: PlacementViewModel = viewModel(
                    key = "placement_$userScopeKey",
                    factory = simpleFactory {
                        PlacementViewModel(placementRepository = app.placementRepository)
                    }
                )

                val assignmentsViewModel: AssignmentsViewModel = viewModel(
                    key = "assign_$userScopeKey",
                    factory = simpleFactory {
                        AssignmentsViewModel(
                            submitAssignmentUseCase = SubmitAssignmentUseCase(app.assignmentRepository),
                            authRepository = app.authRepository,
                            ttsManager = app.ttsManager,
                            audioRecorderManager = AudioRecorderManager(app),
                            speechWebSocketClient = SpeechWebSocketClient(
                                app.okHttpClient,
                                app.tokenStore,
                                app.serverAutoDiscoverer,
                            ),
                            pcmAudioPlayer = app.pcmAudioPlayer,
                        )
                    }
                )

                val profileViewModel: ProfileViewModel = viewModel(
                    key = "profile_$userScopeKey",
                    factory = simpleFactory {
                        ProfileViewModel(
                            authRepository = app.authRepository,
                            onUserUpdated = authViewModel::syncProfileSnapshot,
                        )
                    },
                )

                val studyState by studyViewModel.uiState.collectAsState()
                val placementState by placementViewModel.uiState.collectAsState()
                val assignState by assignmentsViewModel.uiState.collectAsState()
                val profileState by profileViewModel.uiState.collectAsState()
                val totalPendingSync = studyState.pendingSyncCount + assignState.pendingSyncCount
                val recommendedIds = remember(placementState.latestResult, profileState.recommendations) {
                    val fromPlacement = placementState.latestResult?.recommendedAssignments?.map { it.assignmentId }.orEmpty()
                    val fromProfile = profileState.recommendations?.recommendedAssignmentIds.orEmpty()
                    (fromProfile + fromPlacement).toSet()
                }
                val effectiveLevel = placementState.latestResult?.effectiveLevel
                    ?: profileState.user?.currentLevel
                    ?: authState.currentLevel

                if (showReminderDialog) {
                    ReminderSettingsDialog(
                        initialConfig = reminderConfig,
                        onSave = { cfg ->
                            reminderConfig = cfg
                            StudyReminderManager.saveAndSchedule(context, cfg)
                            showReminderDialog = false
                        },
                        onSendTest = { cfg ->
                            StudyReminderManager.sendTestNotificationNow(context, cfg)
                        },
                        onDismiss = { showReminderDialog = false },
                    )
                }

                Scaffold(
                    containerColor = AilangPalette.PearlCanvas,
                    topBar = {
                        TopAppBar(
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = AilangPalette.PearlCanvas,
                                titleContentColor = AilangPalette.SlateInk,
                            ),
                            title = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
                                ) {
                                    AppBrandBadge(size = 34.dp, cornerRadius = 10.dp)
                                    Column {
                                        Text(
                                            text = "English For Everyone",
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontFamily = EditorialSerif,
                                                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                            ),
                                            color = AilangPalette.SlateInk,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (!authState.fullName.isNullOrBlank()) {
                                            val lvlTag = effectiveLevel?.let { " · $it" }.orEmpty()
                                            Text(
                                                text = "${authState.fullName}$lvlTag",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = AilangPalette.MutedSlate,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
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
                                ThemeQuickToggleButton(modifier = Modifier.padding(end = 4.dp))
                                IconButton(onClick = { showReminderDialog = true }) {
                                    Icon(
                                        imageVector = if (reminderConfig.enabled) {
                                            Icons.Rounded.NotificationsActive
                                        } else {
                                            Icons.Rounded.NotificationsNone
                                        },
                                        contentDescription = "Lịch thông báo",
                                        tint = if (reminderConfig.enabled) AilangPalette.Cobalt else AilangPalette.MutedSlate,
                                        modifier = Modifier.size(21.dp),
                                    )
                                }
                                IconButton(onClick = { showLogoutDialog = true }) {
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
                        Column {
                            HorizontalDivider(color = AilangPalette.DividerLine, thickness = 1.dp)
                            NavigationBar(
                                containerColor = AilangPalette.PureWhite,
                                tonalElevation = 0.dp,
                            ) {
                                val soundManager = LocalUiSoundManager.current
                                fun selectTab(idx: Int, onSelected: () -> Unit = {}) {
                                    if (selectedTab != idx) {
                                        soundManager?.play(UiSoundCue.TAB_SWITCH)
                                        soundManager?.vibrate(UiHapticStyle.TAP)
                                        selectedTab = idx
                                        onSelected()
                                    }
                                }
                                val navColors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = AilangPalette.Cobalt,
                                    selectedTextColor = AilangPalette.Cobalt,
                                    indicatorColor = AilangPalette.SoftCobaltBg,
                                    unselectedIconColor = AilangPalette.MutedSlate,
                                    unselectedTextColor = AilangPalette.MutedSlate,
                                )
                                NavigationBarItem(
                                    selected = selectedTab == 0,
                                    onClick = { selectTab(0) },
                                    icon = { Icon(Icons.Rounded.GraphicEq, contentDescription = "Luyện tập") },
                                    label = { Text("Luyện tập") },
                                    colors = navColors,
                                )
                                NavigationBarItem(
                                    selected = selectedTab == 1,
                                    onClick = {
                                        selectTab(1) { placementViewModel.loadLatestResult() }
                                    },
                                    icon = { Icon(Icons.Rounded.Quiz, contentDescription = "Kiểm tra") },
                                    label = { Text("Kiểm tra") },
                                    colors = navColors,
                                )
                                NavigationBarItem(
                                    selected = selectedTab == 2,
                                    onClick = { selectTab(2) },
                                    icon = { Icon(Icons.AutoMirrored.Rounded.Assignment, contentDescription = "Bài tập") },
                                    label = { Text("Bài tập") },
                                    colors = navColors,
                                )
                                NavigationBarItem(
                                    selected = selectedTab == 3,
                                    onClick = {
                                        selectTab(3) { profileViewModel.refreshAll() }
                                    },
                                    icon = { Icon(Icons.Rounded.Person, contentDescription = "Hồ sơ") },
                                    label = { Text("Hồ sơ") },
                                    colors = navColors,
                                )
                            }
                        }
                    },
                ) { innerPadding ->
                    AnimatedContent(
                        targetState = selectedTab,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .clipToBounds(),
                        transitionSpec = {
                            val forward = targetState > initialState
                            ((fadeIn(tween(160, delayMillis = 75)) +
                                slideInHorizontally(tween(180, delayMillis = 60, easing = FastOutSlowInEasing)) { width ->
                                    if (forward) width / 12 else -width / 12
                                }) togetherWith fadeOut(tween(75))) using SizeTransform(clip = true)
                        },
                        label = "learner_tab_slide",
                    ) { tab ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(AilangPalette.PearlCanvas),
                        ) {
                            when (tab) {
                                0 -> DailyStudyScreen(
                                    viewModel = studyViewModel,
                                    onRequestAudioPermission = onRequestAudioPermission,
                                    hasAudioPermission = hasAudioPermission,
                                )
                                1 -> PlacementTestScreen(
                                    viewModel = placementViewModel,
                                    onOpenAssignment = { assignment ->
                                        assignmentsViewModel.selectAssignment(assignment)
                                        selectedTab = 2
                                    },
                                )
                                2 -> AssignmentsScreen(
                                    viewModel = assignmentsViewModel,
                                    onRequestAudioPermission = onRequestAudioPermission,
                                    hasAudioPermission = hasAudioPermission,
                                    recommendedAssignmentIds = recommendedIds,
                                    learnerLevel = effectiveLevel,
                                )
                                else -> ProfileScreen(
                                    viewModel = profileViewModel,
                                    onOpenReminderSettings = { showReminderDialog = true },
                                    onOpenRecommendedAssignments = { selectedTab = 2 },
                                    onLogout = { showLogoutDialog = true },
                                )
                            }
                        }
                    }
                }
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
