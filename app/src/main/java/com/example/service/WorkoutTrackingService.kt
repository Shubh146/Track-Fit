package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.util.VoiceManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class WorkoutTrackingService : Service(), LocationListener {

    private val serviceJob = Job()
    private val serviceScope = CoroutineScope(Dispatchers.Main + serviceJob)
    private var timerJob: Job? = null

    private var locationManager: LocationManager? = null
    private var voiceManager: VoiceManager? = null

    companion object {
        const val CHANNEL_ID = "fitpulse_workout_tracker"
        const val NOTIFICATION_ID = 1001

        const val ACTION_START = "ACTION_START"
        const val ACTION_PAUSE_RESUME = "ACTION_PAUSE_RESUME"
        const val ACTION_STOP = "ACTION_STOP"
    }

    override fun onCreate() {
        super.onCreate()
        voiceManager = VoiceManager(this)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startTracking()
            ACTION_PAUSE_RESUME -> {
                WorkoutTrackerManager.togglePauseResume()
                updateNotification()
            }
            ACTION_STOP -> stopTracking()
        }
        return START_STICKY
    }

    private fun startTracking() {
        WorkoutTrackerManager.startRun()
        voiceManager?.speak("Workout started. FitPulse AI Coach is now tracking your run.")

        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        startTimer()
        startLocationUpdates()
    }

    private fun startTimer() {
        timerJob?.cancel()
        timerJob = serviceScope.launch {
            while (isActive) {
                delay(1000L)
                val current = WorkoutTrackerManager.workoutState.value
                if (current.isRunning && !current.isPaused) {
                    WorkoutTrackerManager.updateState { it.copy(elapsedSeconds = it.elapsedSeconds + 1) }

                    // Check for milestone voice announcement
                    val milestoneText = WorkoutTrackerManager.shouldAnnounceVoiceMilestone()
                    if (milestoneText != null) {
                        voiceManager?.speak(milestoneText)
                    }

                    // Update notification periodically
                    if (current.elapsedSeconds % 3 == 0L) {
                        updateNotification()
                    }
                }
            }
        }
    }

    private fun startLocationUpdates() {
        try {
            locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            if (locationManager?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true) {
                locationManager?.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    2000L,
                    3.0f,
                    this
                )
            } else if (locationManager?.isProviderEnabled(LocationManager.NETWORK_PROVIDER) == true) {
                locationManager?.requestLocationUpdates(
                    LocationManager.NETWORK_PROVIDER,
                    2000L,
                    3.0f,
                    this
                )
            }
        } catch (e: SecurityException) {
            Log.e("WorkoutService", "Location permission missing", e)
        } catch (e: Exception) {
            Log.e("WorkoutService", "Error starting location updates", e)
        }
    }

    override fun onLocationChanged(location: Location) {
        WorkoutTrackerManager.addLocation(location.latitude, location.longitude)
    }

    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}
    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "FitPulse Run & AI Coach",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows live running stats and mini player AI assistant"
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val state = WorkoutTrackerManager.workoutState.value
        val formattedTime = String.format(
            "%02d:%02d",
            state.elapsedSeconds / 60,
            state.elapsedSeconds % 60
        )
        val formattedDist = String.format("%.2f km", state.distanceKm)
        val titleText = if (state.isPaused) "⏸️ FitPulse Run Paused" else "🏃 FitPulse AI Active Run"
        val contentText = "$formattedDist  •  ${state.caloriesBurned} kcal  •  $formattedTime  •  Pace ${state.currentPaceMinPerKm}"

        // Main app open intent
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPendingIntent = PendingIntent.getActivity(
            this, 0, openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Ask AI Assistant directly from lock screen / notification tray
        val askAiIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("EXTRA_OPEN_AI_COACH", true)
        }
        val askAiPendingIntent = PendingIntent.getActivity(
            this, 1, askAiIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Pause / Resume intent
        val pauseResumeIntent = Intent(this, WorkoutTrackingService::class.java).apply {
            action = ACTION_PAUSE_RESUME
        }
        val pauseResumePendingIntent = PendingIntent.getService(
            this, 2, pauseResumeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Stop intent
        val stopIntent = Intent(this, WorkoutTrackingService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this, 3, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val pauseResumeIcon = if (state.isPaused) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause
        val pauseResumeLabel = if (state.isPaused) "Resume" else "Pause"

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(titleText)
            .setContentText(contentText)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentIntent(openAppPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(pauseResumeIcon, pauseResumeLabel, pauseResumePendingIntent)
            .addAction(android.R.drawable.ic_btn_speak_now, "Ask AI Coach", askAiPendingIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopPendingIntent)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText("$contentText\n\n💬 Tap 'Ask AI Coach' to get live advice or voice assistance directly!")
            )
            .build()
    }

    private fun updateNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun stopTracking() {
        timerJob?.cancel()
        locationManager?.removeUpdates(this)
        voiceManager?.speak("Workout completed. Fantastic effort today!")
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        super.onDestroy()
        timerJob?.cancel()
        serviceJob.cancel()
        locationManager?.removeUpdates(this)
        voiceManager?.shutdown()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
