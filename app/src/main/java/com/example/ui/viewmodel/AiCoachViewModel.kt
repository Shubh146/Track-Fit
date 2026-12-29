package com.example.ui.viewmodel

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AiCoachRepository
import com.example.data.FirestoreRepository
import com.example.data.MealNutritionResult
import com.example.model.ChatMessage
import com.example.model.MealLog
import com.example.service.WorkoutTrackerManager
import com.example.util.VoiceManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class AiCoachViewModel(
    private val aiCoachRepository: AiCoachRepository,
    private val firestoreRepository: FirestoreRepository,
    private val voiceManager: VoiceManager
) : ViewModel() {

    private val _messages = MutableStateFlow<List<ChatMessage>>(
        listOf(
            ChatMessage(
                sender = "coach",
                text = "Namaste! Mai hu aapka FitPulse AI Coach. Aap mujhse bol kar ya likh kar runs, pace, calories burned, ya diet ke baare me kuch bhi pooch sakte hain!"
            )
        )
    )
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    private val _voiceOutputEnabled = MutableStateFlow(true)
    val voiceOutputEnabled: StateFlow<Boolean> = _voiceOutputEnabled.asStateFlow()

    // Meal Scanning State
    private val _isAnalyzingMeal = MutableStateFlow(false)
    val isAnalyzingMeal: StateFlow<Boolean> = _isAnalyzingMeal.asStateFlow()

    private val _lastAnalyzedMeal = MutableStateFlow<MealNutritionResult?>(null)
    val lastAnalyzedMeal: StateFlow<MealNutritionResult?> = _lastAnalyzedMeal.asStateFlow()

    fun toggleVoiceOutput() {
        _voiceOutputEnabled.value = !_voiceOutputEnabled.value
        if (!_voiceOutputEnabled.value) {
            voiceManager.stop()
        }
    }

    fun stopSpeaking() {
        voiceManager.stop()
    }

    fun sendMessage(userText: String) {
        if (userText.isBlank()) return

        val userMsg = ChatMessage(sender = "user", text = userText.trim())
        _messages.value = _messages.value + userMsg

        val activeState = WorkoutTrackerManager.workoutState.value
        val contextInfo = "Distance: ${String.format("%.2f", activeState.distanceKm)} km, Calories: ${activeState.caloriesBurned} kcal, Elapsed: ${activeState.elapsedSeconds}s, Pace: ${activeState.currentPaceMinPerKm} min/km"

        _isGenerating.value = true
        val coachMsgId = java.util.UUID.randomUUID().toString()
        val initialCoachMsg = ChatMessage(id = coachMsgId, sender = "coach", text = "")
        _messages.value = _messages.value + initialCoachMsg

        viewModelScope.launch {
            val responseBuffer = StringBuilder()
            try {
                aiCoachRepository.chatStream(userText, contextInfo).collect { chunk ->
                    responseBuffer.append(chunk)
                    _messages.value = _messages.value.map { msg ->
                        if (msg.id == coachMsgId) msg.copy(text = responseBuffer.toString()) else msg
                    }
                }
                val finalText = responseBuffer.toString()
                if (_voiceOutputEnabled.value && finalText.isNotBlank()) {
                    // Speak coach response
                    voiceManager.speak(finalText)
                }
            } catch (e: Exception) {
                Log.e("AiCoachVM", "Error in chat stream", e)
            } finally {
                _isGenerating.value = false
            }
        }
    }

    fun analyzeMealPhoto(bitmap: Bitmap, photoUriString: String? = null) {
        _isAnalyzingMeal.value = true
        _lastAnalyzedMeal.value = null

        viewModelScope.launch {
            try {
                val result = aiCoachRepository.analyzeMealPhoto(bitmap)
                _lastAnalyzedMeal.value = result

                // Save to Firestore meals
                val mealLog = MealLog(
                    userId = firestoreRepository.currentUserId ?: "",
                    foodName = result.foodName,
                    calories = result.calories,
                    proteinGrams = result.proteinGrams,
                    carbsGrams = result.carbsGrams,
                    fatGrams = result.fatGrams,
                    aiAnalysis = result.aiAnalysis,
                    photoUri = photoUriString
                )
                firestoreRepository.saveMeal(mealLog)

                // Also notify in chat
                val mealChatMsg = ChatMessage(
                    sender = "coach",
                    text = "🥗 Meal Logged: ${result.foodName} (~${result.calories} kcal). Protein: ${result.proteinGrams}g, Carbs: ${result.carbsGrams}g, Fats: ${result.fatGrams}g.\n\n${result.aiAnalysis}"
                )
                _messages.value = _messages.value + mealChatMsg

                if (_voiceOutputEnabled.value) {
                    voiceManager.speak("Meal analyzed: ${result.foodName}, approximately ${result.calories} calories.")
                }
            } catch (e: Exception) {
                Log.e("AiCoachVM", "Meal analysis failed", e)
            } finally {
                _isAnalyzingMeal.value = false
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        voiceManager.shutdown()
    }
}
