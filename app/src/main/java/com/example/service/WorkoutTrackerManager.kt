package com.example.service

import com.example.model.LatLngPoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ActiveWorkoutState(
    val isRunning: Boolean = false,
    val isPaused: Boolean = false,
    val elapsedSeconds: Long = 0L,
    val distanceMeters: Double = 0.0,
    val caloriesBurned: Int = 0,
    val currentPaceMinPerKm: String = "0:00",
    val routePoints: List<LatLngPoint> = emptyList(),
    val voiceCuesEnabled: Boolean = true,
    val miniPlayerNotificationEnabled: Boolean = true
) {
    val distanceKm: Double
        get() = distanceMeters / 1000.0
}

object WorkoutTrackerManager {
    private val _workoutState = MutableStateFlow(ActiveWorkoutState())
    val workoutState: StateFlow<ActiveWorkoutState> = _workoutState.asStateFlow()

    private var lastVoiceAnnouncedKm: Int = 0

    fun updateState(transform: (ActiveWorkoutState) -> ActiveWorkoutState) {
        _workoutState.value = transform(_workoutState.value)
    }

    fun addLocation(lat: Double, lng: Double) {
        val current = _workoutState.value
        if (!current.isRunning || current.isPaused) return

        val newPoint = LatLngPoint(lat, lng)
        val points = current.routePoints.toMutableList()

        var addedDistance = 0.0
        if (points.isNotEmpty()) {
            val last = points.last()
            val results = FloatArray(1)
            android.location.Location.distanceBetween(
                last.latitude, last.longitude,
                lat, lng,
                results
            )
            // Filter noise / jitter (< 1.5m)
            if (results[0] >= 1.5f && results[0] < 50.0f) {
                addedDistance = results[0].toDouble()
                points.add(newPoint)
            }
        } else {
            points.add(newPoint)
        }

        val totalDistMeters = current.distanceMeters + addedDistance
        val totalDistKm = totalDistMeters / 1000.0
        // Approx 65 kcal burned per km for avg runner
        val cals = (totalDistKm * 65.0).toInt()

        // Pace calculation
        val paceStr = if (totalDistKm > 0.05 && current.elapsedSeconds > 0) {
            val paceSecondsPerKm = (current.elapsedSeconds / totalDistKm).toLong()
            val mins = paceSecondsPerKm / 60
            val secs = paceSecondsPerKm % 60
            String.format("%d:%02d", mins, secs)
        } else {
            "0:00"
        }

        _workoutState.value = current.copy(
            distanceMeters = totalDistMeters,
            caloriesBurned = cals,
            currentPaceMinPerKm = paceStr,
            routePoints = points
        )
    }

    fun shouldAnnounceVoiceMilestone(): String? {
        val current = _workoutState.value
        if (!current.voiceCuesEnabled || !current.isRunning) return null

        val currentKm = current.distanceKm.toInt()
        if (currentKm > 0 && currentKm > lastVoiceAnnouncedKm) {
            lastVoiceAnnouncedKm = currentKm
            return "Good job! You completed $currentKm kilometer${if (currentKm > 1) "s" else ""}. You have burned ${current.caloriesBurned} calories. Current pace is ${current.currentPaceMinPerKm} per kilometer."
        }
        return null
    }

    fun startRun() {
        lastVoiceAnnouncedKm = 0
        _workoutState.value = ActiveWorkoutState(
            isRunning = true,
            isPaused = false,
            voiceCuesEnabled = _workoutState.value.voiceCuesEnabled,
            miniPlayerNotificationEnabled = _workoutState.value.miniPlayerNotificationEnabled
        )
    }

    fun pauseRun() {
        _workoutState.value = _workoutState.value.copy(isPaused = true)
    }

    fun resumeRun() {
        _workoutState.value = _workoutState.value.copy(isPaused = false)
    }

    fun togglePauseResume() {
        val current = _workoutState.value
        if (current.isPaused) resumeRun() else pauseRun()
    }

    fun finishRun(): ActiveWorkoutState {
        val completed = _workoutState.value
        _workoutState.value = ActiveWorkoutState(
            voiceCuesEnabled = completed.voiceCuesEnabled,
            miniPlayerNotificationEnabled = completed.miniPlayerNotificationEnabled
        )
        return completed
    }

    fun toggleVoiceCues(enabled: Boolean) {
        _workoutState.value = _workoutState.value.copy(voiceCuesEnabled = enabled)
    }

    fun toggleMiniPlayerNotification(enabled: Boolean) {
        _workoutState.value = _workoutState.value.copy(miniPlayerNotificationEnabled = enabled)
    }
}
