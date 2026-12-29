package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val userId: String = "",
    val displayName: String = "Runner",
    val photoUrl: String? = null,
    val bio: String? = null,
    val totalDistanceKm: Double = 0.0,
    val totalCalories: Int = 0,
    val totalWorkouts: Int = 0,
    val weeklyDistanceKm: Double = 0.0,
    val streakDays: Int = 1,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Workout(
    @DocumentId val workoutId: String = "",
    val userId: String = "",
    val userName: String = "Athlete",
    val userPhotoUrl: String? = null,
    val title: String = "Outdoor Run",
    val distanceKm: Double = 0.0,
    val durationSeconds: Long = 0L,
    val caloriesBurned: Int = 0,
    val avgPace: String = "0:00",
    val routePointsJson: String? = null,
    val aiCoachFeedback: String? = null,
    val likesCount: Int = 0,
    val likedByUserIds: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MealLog(
    @DocumentId val mealId: String = "",
    val userId: String = "",
    val foodName: String = "",
    val calories: Int = 0,
    val proteinGrams: Int = 0,
    val carbsGrams: Int = 0,
    val fatGrams: Int = 0,
    val aiAnalysis: String = "",
    val photoUri: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Friendship(
    @DocumentId val friendshipId: String = "",
    val userId: String = "",
    val friendId: String = "",
    val friendName: String = "",
    val friendPhotoUrl: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null
)

data class LatLngPoint(
    val latitude: Double,
    val longitude: Double,
    val timestamp: Long = System.currentTimeMillis()
)

data class ChatMessage(
    val id: String = java.util.UUID.randomUUID().toString(),
    val sender: String, // "user" or "coach"
    val text: String,
    val timestamp: Long = System.currentTimeMillis(),
    val isVoice: Boolean = false,
    val imageUrl: String? = null
)
