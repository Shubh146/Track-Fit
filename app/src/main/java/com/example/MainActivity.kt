package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.AiCoachRepository
import com.example.data.FirestoreRepository
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.MainAppScaffold
import com.example.ui.theme.FitPulseTheme
import com.example.ui.viewmodel.AiCoachViewModel
import com.example.ui.viewmodel.AuthViewModel
import com.example.ui.viewmodel.SocialViewModel
import com.example.ui.viewmodel.WorkoutViewModel
import com.example.util.VoiceManager
import com.example.util.configureAppCheck

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Mandatory App Check initialization with launch intent before any UI or Firebase operations
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        val shouldOpenCoachFromNotification = intent?.getBooleanExtra("EXTRA_OPEN_AI_COACH", false) ?: false

        setContent {
            val systemDark = isSystemInDarkTheme()
            var isDarkTheme by remember { mutableStateOf(systemDark) }

            // Repositories
            val firestoreRepository = remember { FirestoreRepository(this) }
            val aiCoachRepository = remember { AiCoachRepository() }
            val voiceManager = remember { VoiceManager(this) }

            // ViewModels
            val authViewModel: AuthViewModel = viewModel { AuthViewModel(firestoreRepository) }
            val currentUser by authViewModel.currentUser.collectAsState()

            LaunchedEffect(Unit) {
                authViewModel.attemptAutoSignIn(this@MainActivity)
            }

            FitPulseTheme(darkTheme = isDarkTheme) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    if (currentUser == null) {
                        AuthScreen(authViewModel = authViewModel)
                    } else {
                        key(currentUser?.uid) {
                            val workoutViewModel: WorkoutViewModel = viewModel(key = currentUser?.uid) {
                                WorkoutViewModel(firestoreRepository, aiCoachRepository)
                            }
                            val aiCoachViewModel: AiCoachViewModel = viewModel(key = currentUser?.uid) {
                                AiCoachViewModel(aiCoachRepository, firestoreRepository, voiceManager)
                            }
                            val socialViewModel: SocialViewModel = viewModel(key = currentUser?.uid) {
                                SocialViewModel(firestoreRepository)
                            }

                            MainAppScaffold(
                                authViewModel = authViewModel,
                                workoutViewModel = workoutViewModel,
                                aiCoachViewModel = aiCoachViewModel,
                                socialViewModel = socialViewModel,
                                initialOpenCoach = shouldOpenCoachFromNotification,
                                isDarkTheme = isDarkTheme,
                                onToggleDarkTheme = { isDarkTheme = it }
                            )
                        }
                    }
                }
            }
        }
    }
}
