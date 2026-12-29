package com.example.data

import android.content.Context
import android.util.Log
import com.example.R
import com.example.model.Friendship
import com.example.model.MealLog
import com.example.model.UserProfile
import com.example.model.Workout
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

class FirestoreRepository(context: Context) {
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(
        context.getString(R.string.firestore_database_id)
    )

    val currentUserId: String?
        get() = Firebase.auth.currentUser?.uid

    // --- User Profile ---

    fun observeUserProfile(userId: String): Flow<UserProfile?> = callbackFlow {
        val listener = db.collection("users").document(userId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.e("FirestoreRepo", "Error observing user profile", error)
                    trySend(null)
                    return@addSnapshotListener
                }
                val profile = snapshot?.toObject(UserProfile::class.java)
                trySend(profile)
            }
        awaitClose { listener.remove() }
    }

    suspend fun saveUserProfile(profile: UserProfile): Result<Unit> {
        return try {
            val uid = profile.userId.ifBlank { currentUserId ?: return Result.failure(Exception("Not authenticated")) }
            val map = mutableMapOf<String, Any?>(
                "userId" to uid,
                "displayName" to profile.displayName,
                "photoUrl" to profile.photoUrl,
                "bio" to profile.bio,
                "totalDistanceKm" to profile.totalDistanceKm,
                "totalCalories" to profile.totalCalories,
                "totalWorkouts" to profile.totalWorkouts,
                "weeklyDistanceKm" to profile.weeklyDistanceKm,
                "streakDays" to profile.streakDays,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val docRef = db.collection("users").document(uid)
            val doc = docRef.get().await()
            if (!doc.exists()) {
                map["createdAt"] = FieldValue.serverTimestamp()
                docRef.set(map.filterValues { it != null }).await()
            } else {
                docRef.update(map.filterValues { it != null }).await()
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e("FirestoreRepo", "Error saving user profile", e)
            Result.failure(e)
        }
    }

    suspend fun addCompletedWorkoutToStats(distanceKm: Double, calories: Int): Result<Unit> {
        val uid = currentUserId ?: return Result.failure(Exception("Not authenticated"))
        return try {
            val docRef = db.collection("users").document(uid)
            db.runTransaction { transaction ->
                val snapshot = transaction.get(docRef)
                val currentDist = (snapshot.get("totalDistanceKm") as? Number)?.toDouble() ?: 0.0
                val currentCal = (snapshot.get("totalCalories") as? Number)?.toInt() ?: 0
                val currentCount = (snapshot.get("totalWorkouts") as? Number)?.toInt() ?: 0
                val currentWeekly = (snapshot.get("weeklyDistanceKm") as? Number)?.toDouble() ?: 0.0

                transaction.update(
                    docRef,
                    mapOf(
                        "totalDistanceKm" to (currentDist + distanceKm),
                        "totalCalories" to (currentCal + calories),
                        "totalWorkouts" to (currentCount + 1),
                        "weeklyDistanceKm" to (currentWeekly + distanceKm),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e("FirestoreRepo", "Error updating user workout stats", e)
            Result.failure(e)
        }
    }

    // --- Workouts ---

    fun observeUserWorkouts(userId: String): Flow<List<Workout>> = callbackFlow {
        val listener = db.collection("workouts")
            .whereEqualTo("userId", userId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.e("FirestoreRepo", "Error observing workouts", error)
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                val list = snapshot?.documents?.mapNotNull { it.toObject(Workout::class.java) } ?: emptyList()
                val sorted = list.sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                trySend(sorted)
            }
        awaitClose { listener.remove() }
    }

    fun observeSocialFeedWorkouts(): Flow<List<Workout>> = callbackFlow {
        val listener = db.collection("workouts")
            .limit(50)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.e("FirestoreRepo", "Error observing social workouts", error)
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                val list = snapshot?.documents?.mapNotNull { it.toObject(Workout::class.java) } ?: emptyList()
                val sorted = list.sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                trySend(sorted)
            }
        awaitClose { listener.remove() }
    }

    suspend fun saveWorkout(workout: Workout): Result<Unit> {
        return try {
            val uid = currentUserId ?: return Result.failure(Exception("Not authenticated"))
            val docRef = if (workout.workoutId.isNotBlank()) {
                db.collection("workouts").document(workout.workoutId)
            } else {
                db.collection("workouts").document()
            }
            val map = mapOf(
                "workoutId" to docRef.id,
                "userId" to uid,
                "userName" to workout.userName,
                "userPhotoUrl" to workout.userPhotoUrl,
                "title" to workout.title,
                "distanceKm" to workout.distanceKm,
                "durationSeconds" to workout.durationSeconds,
                "caloriesBurned" to workout.caloriesBurned,
                "avgPace" to workout.avgPace,
                "routePointsJson" to workout.routePointsJson,
                "aiCoachFeedback" to workout.aiCoachFeedback,
                "likesCount" to workout.likesCount,
                "likedByUserIds" to workout.likedByUserIds,
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            docRef.set(map).await()
            // Also update total stats in user profile
            addCompletedWorkoutToStats(workout.distanceKm, workout.caloriesBurned)
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e("FirestoreRepo", "Error saving workout", e)
            Result.failure(e)
        }
    }

    suspend fun toggleWorkoutLike(workoutId: String, currentLikes: Int, likedUsers: List<String>): Result<Unit> {
        val uid = currentUserId ?: return Result.failure(Exception("Not authenticated"))
        return try {
            val docRef = db.collection("workouts").document(workoutId)
            val alreadyLiked = likedUsers.contains(uid)
            val updatedList = if (alreadyLiked) likedUsers - uid else likedUsers + uid
            val newCount = if (alreadyLiked) (currentLikes - 1).coerceAtLeast(0) else currentLikes + 1

            docRef.update(
                mapOf(
                    "likesCount" to newCount,
                    "likedByUserIds" to updatedList
                )
            ).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e("FirestoreRepo", "Error toggling like", e)
            Result.failure(e)
        }
    }

    // --- Meals ---

    fun observeUserMeals(userId: String): Flow<List<MealLog>> = callbackFlow {
        val listener = db.collection("meals")
            .whereEqualTo("userId", userId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.e("FirestoreRepo", "Error observing meals", error)
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                val list = snapshot?.documents?.mapNotNull { it.toObject(MealLog::class.java) } ?: emptyList()
                val sorted = list.sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                trySend(sorted)
            }
        awaitClose { listener.remove() }
    }

    suspend fun saveMeal(meal: MealLog): Result<Unit> {
        val uid = currentUserId ?: return Result.failure(Exception("Not authenticated"))
        return try {
            val docRef = if (meal.mealId.isNotBlank()) {
                db.collection("meals").document(meal.mealId)
            } else {
                db.collection("meals").document()
            }
            val map = mapOf(
                "mealId" to docRef.id,
                "userId" to uid,
                "foodName" to meal.foodName,
                "calories" to meal.calories,
                "proteinGrams" to meal.proteinGrams,
                "carbsGrams" to meal.carbsGrams,
                "fatGrams" to meal.fatGrams,
                "aiAnalysis" to meal.aiAnalysis,
                "photoUri" to meal.photoUri,
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            docRef.set(map).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e("FirestoreRepo", "Error saving meal", e)
            Result.failure(e)
        }
    }

    // --- Friends & Leaderboard ---

    fun observeLeaderboard(): Flow<List<UserProfile>> = callbackFlow {
        val listener = db.collection("users")
            .orderBy("totalDistanceKm", Query.Direction.DESCENDING)
            .limit(25)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.e("FirestoreRepo", "Error observing leaderboard", error)
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                val list = snapshot?.documents?.mapNotNull { it.toObject(UserProfile::class.java) } ?: emptyList()
                trySend(list)
            }
        awaitClose { listener.remove() }
    }

    fun observeFriends(userId: String): Flow<List<Friendship>> = callbackFlow {
        val listener = db.collection("friends")
            .whereEqualTo("userId", userId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.e("FirestoreRepo", "Error observing friends", error)
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                val list = snapshot?.documents?.mapNotNull { it.toObject(Friendship::class.java) } ?: emptyList()
                trySend(list)
            }
        awaitClose { listener.remove() }
    }

    suspend fun addFriend(targetUser: UserProfile): Result<Unit> {
        val uid = currentUserId ?: return Result.failure(Exception("Not authenticated"))
        return try {
            val docRef = db.collection("friends").document()
            val map = mapOf(
                "friendshipId" to docRef.id,
                "userId" to uid,
                "friendId" to targetUser.userId,
                "friendName" to targetUser.displayName,
                "friendPhotoUrl" to targetUser.photoUrl,
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            docRef.set(map).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e("FirestoreRepo", "Error adding friend", e)
            Result.failure(e)
        }
    }
}
