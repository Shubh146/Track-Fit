package com.example.ui.viewmodel

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AiCoachRepository
import com.example.data.FirestoreRepository
import com.example.model.Workout
import com.example.service.ActiveWorkoutState
import com.example.service.WorkoutTrackerManager
import com.example.service.WorkoutTrackingService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class WorkoutViewModel(
    private val firestoreRepository: FirestoreRepository,
    private val aiCoachRepository: AiCoachRepository
) : ViewModel() {

    val workoutState: StateFlow<ActiveWorkoutState> = WorkoutTrackerManager.workoutState

    private val _lastSavedWorkout = MutableStateFlow<Workout?>(null)
    val lastSavedWorkout: StateFlow<Workout?> = _lastSavedWorkout.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    fun startWorkout(context: Context) {
        val intent = Intent(context, WorkoutTrackingService::class.java).apply {
            action = WorkoutTrackingService.ACTION_START
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
    }

    fun pauseResumeWorkout(context: Context) {
        val intent = Intent(context, WorkoutTrackingService::class.java).apply {
            action = WorkoutTrackingService.ACTION_PAUSE_RESUME
        }
        context.startService(intent)
    }

    fun stopAndSaveWorkout(context: Context, userName: String, userPhotoUrl: String?) {
        val completedState = WorkoutTrackerManager.finishRun()
        val intent = Intent(context, WorkoutTrackingService::class.java).apply {
            action = WorkoutTrackingService.ACTION_STOP
        }
        context.startService(intent)

        if (completedState.distanceKm > 0.01 || completedState.elapsedSeconds > 10) {
            _isSaving.value = true
            viewModelScope.launch {
                val coachFeedback = "Great run! You covered ${String.format("%.2f", completedState.distanceKm)} km at an average pace of ${completedState.currentPaceMinPerKm} min/km, burning ${completedState.caloriesBurned} kcal."
                val workout = Workout(
                    userId = firestoreRepository.currentUserId ?: "",
                    userName = userName,
                    userPhotoUrl = userPhotoUrl,
                    title = "FitPulse Run Session",
                    distanceKm = completedState.distanceKm,
                    durationSeconds = completedState.elapsedSeconds,
                    caloriesBurned = completedState.caloriesBurned,
                    avgPace = completedState.currentPaceMinPerKm,
                    routePointsJson = "[${completedState.routePoints.size} points]",
                    aiCoachFeedback = coachFeedback
                )
                firestoreRepository.saveWorkout(workout)
                _lastSavedWorkout.value = workout
                _isSaving.value = false
            }
        }
    }

    fun toggleVoiceCues(enabled: Boolean) {
        WorkoutTrackerManager.toggleVoiceCues(enabled)
    }

    fun toggleMiniPlayerNotification(enabled: Boolean) {
        WorkoutTrackerManager.toggleMiniPlayerNotification(enabled)
    }
}
