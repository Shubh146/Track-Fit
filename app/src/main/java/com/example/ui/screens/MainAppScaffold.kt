package com.example.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.Fastfood
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import com.example.ui.components.FloatingAiCoachOverlay
import com.example.ui.theme.DarkBackground
import com.example.ui.theme.ElectricLime
import com.example.ui.theme.NeonCyan
import com.example.ui.viewmodel.AiCoachViewModel
import com.example.ui.viewmodel.AuthViewModel
import com.example.ui.viewmodel.SocialViewModel
import com.example.ui.viewmodel.WorkoutViewModel

@Composable
fun MainAppScaffold(
    authViewModel: AuthViewModel,
    workoutViewModel: WorkoutViewModel,
    aiCoachViewModel: AiCoachViewModel,
    socialViewModel: SocialViewModel,
    initialOpenCoach: Boolean,
    isDarkTheme: Boolean,
    onToggleDarkTheme: (Boolean) -> Unit
) {
    var selectedScreenIndex by remember { mutableIntStateOf(0) }
    var isCoachDialogOpen by remember { mutableStateOf(initialOpenCoach) }
    val userProfile by socialViewModel.userProfile.collectAsState()

    Scaffold(
        contentWindowInsets = WindowInsets.navigationBars,
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface
            ) {
                NavigationBarItem(
                    selected = selectedScreenIndex == 0,
                    onClick = { selectedScreenIndex = 0 },
                    icon = { Icon(Icons.Default.DirectionsRun, contentDescription = "Run Tracker") },
                    label = { Text("Run") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = DarkBackground,
                        selectedTextColor = NeonCyan,
                        indicatorColor = NeonCyan
                    ),
                    modifier = Modifier.testTag("nav_run_tracker")
                )
                NavigationBarItem(
                    selected = selectedScreenIndex == 1,
                    onClick = { selectedScreenIndex = 1 },
                    icon = { Icon(Icons.Default.Fastfood, contentDescription = "Meal Scanner") },
                    label = { Text("Meals") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = DarkBackground,
                        selectedTextColor = NeonCyan,
                        indicatorColor = NeonCyan
                    ),
                    modifier = Modifier.testTag("nav_meals")
                )
                NavigationBarItem(
                    selected = selectedScreenIndex == 2,
                    onClick = { selectedScreenIndex = 2 },
                    icon = { Icon(Icons.Default.Leaderboard, contentDescription = "Social") },
                    label = { Text("Friends") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = DarkBackground,
                        selectedTextColor = NeonCyan,
                        indicatorColor = NeonCyan
                    ),
                    modifier = Modifier.testTag("nav_social")
                )
                NavigationBarItem(
                    selected = selectedScreenIndex == 3,
                    onClick = { selectedScreenIndex = 3 },
                    icon = { Icon(Icons.Default.Person, contentDescription = "Profile") },
                    label = { Text("Profile") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = DarkBackground,
                        selectedTextColor = NeonCyan,
                        indicatorColor = NeonCyan
                    ),
                    modifier = Modifier.testTag("nav_profile")
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (selectedScreenIndex) {
                0 -> RunTrackerScreen(workoutViewModel = workoutViewModel, userProfile = userProfile)
                1 -> MealScannerScreen(aiCoachViewModel = aiCoachViewModel, socialViewModel = socialViewModel)
                2 -> SocialFeedAndLeaderboardScreen(socialViewModel = socialViewModel)
                3 -> ProfileScreen(
                    authViewModel = authViewModel,
                    socialViewModel = socialViewModel,
                    isDarkTheme = isDarkTheme,
                    onToggleDarkTheme = onToggleDarkTheme
                )
            }

            // Always accessible floating AI coach button on the side of every page
            FloatingAiCoachOverlay(
                aiCoachViewModel = aiCoachViewModel,
                isOpen = isCoachDialogOpen,
                onOpenChange = { isCoachDialogOpen = it }
            )
        }
    }
}
