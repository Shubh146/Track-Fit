package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.FirestoreRepository
import com.example.model.Friendship
import com.example.model.MealLog
import com.example.model.UserProfile
import com.example.model.Workout
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SocialViewModel(
    private val firestoreRepository: FirestoreRepository
) : ViewModel() {

    val currentUserId: String?
        get() = firestoreRepository.currentUserId

    val leaderboard: StateFlow<List<UserProfile>> = firestoreRepository.observeLeaderboard()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val socialFeed: StateFlow<List<Workout>> = firestoreRepository.observeSocialFeedWorkouts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val userWorkouts: StateFlow<List<Workout>> = firestoreRepository.observeUserWorkouts(currentUserId ?: "")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val userMeals: StateFlow<List<MealLog>> = firestoreRepository.observeUserMeals(currentUserId ?: "")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val friends: StateFlow<List<Friendship>> = firestoreRepository.observeFriends(currentUserId ?: "")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val userProfile: StateFlow<UserProfile?> = firestoreRepository.observeUserProfile(currentUserId ?: "")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _addFriendSuccess = MutableStateFlow<String?>(null)
    val addFriendSuccess: StateFlow<String?> = _addFriendSuccess.asStateFlow()

    fun toggleLike(workout: Workout) {
        viewModelScope.launch {
            firestoreRepository.toggleWorkoutLike(
                workoutId = workout.workoutId,
                currentLikes = workout.likesCount,
                likedUsers = workout.likedByUserIds
            )
        }
    }

    fun addFriend(targetUser: UserProfile) {
        viewModelScope.launch {
            val res = firestoreRepository.addFriend(targetUser)
            if (res.isSuccess) {
                _addFriendSuccess.value = "Added ${targetUser.displayName} to friends!"
            }
        }
    }

    fun clearAddFriendMessage() {
        _addFriendSuccess.value = null
    }

    fun updateProfileBio(newBio: String) {
        val current = userProfile.value ?: return
        viewModelScope.launch {
            firestoreRepository.saveUserProfile(current.copy(bio = newBio))
        }
    }
}
