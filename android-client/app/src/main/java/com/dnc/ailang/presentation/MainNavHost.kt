package com.dnc.ailang.presentation

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dnc.ailang.AilangApplication
import com.dnc.ailang.data.audio.AudioRecorderManager
import com.dnc.ailang.domain.usecase.GetDailyPlanUseCase
import com.dnc.ailang.domain.usecase.RecordReviewUseCase
import com.dnc.ailang.domain.usecase.SubmitAssignmentUseCase
import com.dnc.ailang.presentation.assignments.AssignmentsScreen
import com.dnc.ailang.presentation.assignments.AssignmentsViewModel
import com.dnc.ailang.presentation.auth.AuthViewModel
import com.dnc.ailang.presentation.auth.LoginScreen
import com.dnc.ailang.presentation.study.DailyStudyScreen
import com.dnc.ailang.presentation.study.StudyViewModel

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

    var selectedTab by remember { mutableIntStateOf(0) }

    val studyViewModel: StudyViewModel = viewModel(
        factory = simpleFactory {
            StudyViewModel(
                getDailyPlanUseCase = GetDailyPlanUseCase(app.studyRepository),
                recordReviewUseCase = RecordReviewUseCase(app.studyRepository),
                authRepository = app.authRepository,
                audioRecorderManager = AudioRecorderManager(),
                speechWebSocketClient = app.speechWebSocketClient,
            )
        }
    )

    val assignmentsViewModel: AssignmentsViewModel = viewModel(
        factory = simpleFactory {
            AssignmentsViewModel(SubmitAssignmentUseCase(app.assignmentRepository))
        }
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("DNC AI Language") },
                actions = {
                    TextButton(onClick = { authViewModel.logout() }) {
                        Text("Đăng xuất")
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Text("🧠") },
                    label = { Text("FSRS & Nói") },
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Text("📝") },
                    label = { Text("Bài tập 4 Kỹ năng") },
                )
            }
        },
    ) { innerPadding ->
        androidx.compose.foundation.layout.Box(modifier = Modifier.padding(innerPadding)) {
            if (selectedTab == 0) {
                DailyStudyScreen(
                    viewModel = studyViewModel,
                    onRequestAudioPermission = onRequestAudioPermission,
                    hasAudioPermission = hasAudioPermission,
                )
            } else {
                AssignmentsScreen(viewModel = assignmentsViewModel)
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
