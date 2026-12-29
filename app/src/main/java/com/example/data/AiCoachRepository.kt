package com.example.data

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

data class MealNutritionResult(
    val foodName: String,
    val calories: Int,
    val proteinGrams: Int,
    val carbsGrams: Int,
    val fatGrams: Int,
    val aiAnalysis: String
)

class AiCoachRepository {
    private val TAG = "AiCoachRepo"
    private val PRIMARY_TIMEOUT_MS = 25_000L
    private val FALLBACK_TIMEOUT_MS = 35_000L

    private val coachSystemInstruction = """
        You are FitPulse AI Coach, a supportive, elite running coach and sports nutritionist.
        You communicate warmly and clearly in Hindi, Hinglish, or English depending on how the user addresses you.
        You understand workout telemetry (distance, pace, calories burned, heart rate) and provide encouraging, actionable advice.
        If the user asks questions about their run, diet, nutrition, hydration, or recovery, provide accurate, evidence-grounded answers.
        Keep responses concise and easy to listen to or read on the go.
    """.trimIndent()

    private fun createCoachModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = content { text(coachSystemInstruction) },
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryChatModel by lazy {
        createCoachModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackChatModel by lazy {
        createCoachModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    // Meal analysis model with structured schema
    private val mealSchema = Schema.obj(
        properties = mapOf(
            "foodName" to Schema.string(description = "Identified food or meal name"),
            "calories" to Schema.integer(description = "Total estimated calories in kcal"),
            "proteinGrams" to Schema.integer(description = "Total estimated protein in grams"),
            "carbsGrams" to Schema.integer(description = "Total estimated carbohydrates in grams"),
            "fatGrams" to Schema.integer(description = "Total estimated fats in grams"),
            "aiAnalysis" to Schema.string(description = "Nutritional breakdown, health benefits, and fitness impact")
        )
    )

    private fun mealConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = mealSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryMealModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = mealConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackMealModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = mealConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || msg.contains(Regex("\\b(?:400|401|403)\\b"))) return false
            return msg.contains(Regex("\\b(?:429|503|504)\\b")) ||
                   listOf("unavailable", "overloaded", "quota", "rate limit").any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; trying fallback", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "Primary model transient error; trying fallback", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    fun chatStream(userMessage: String, workoutContext: String): Flow<String> = flow {
        val prompt = if (workoutContext.isNotBlank()) {
            "Current Workout & User Context: [$workoutContext]\nUser Question: $userMessage"
        } else {
            userMessage
        }

        try {
            runWithFallback(primaryChatModel, fallbackChatModel) { model ->
                model.generateContentStream(prompt).collect { chunk ->
                    val text = chunk.text
                    if (!text.isNullOrEmpty()) {
                        emit(text)
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Chat generation error", e)
            emit("FitPulse AI: Mai abhi aapke sawal par connect nahi kar pa raha hu (${e.localizedMessage}). Please check your connection aur dobara try karein!")
        }
    }

    suspend fun analyzeMealPhoto(bitmap: Bitmap): MealNutritionResult {
        return runWithFallback(primaryMealModel, fallbackMealModel) { model ->
            val prompt = content {
                image(bitmap)
                text("Analyze this meal photo carefully. Identify the food items, estimate the total calories, protein, carbohydrates, fats, and provide nutritional advice for a runner.")
            }
            val response = model.generateContent(prompt)
            val jsonText = response.text.orEmpty()
            if (jsonText.isBlank()) {
                throw Exception("Model returned empty nutrition response")
            }
            val json = JSONObject(jsonText)
            MealNutritionResult(
                foodName = json.optString("foodName", "Healthy Meal"),
                calories = json.optInt("calories", 350),
                proteinGrams = json.optInt("proteinGrams", 15),
                carbsGrams = json.optInt("carbsGrams", 45),
                fatGrams = json.optInt("fatGrams", 10),
                aiAnalysis = json.optString("aiAnalysis", "Nutritious meal to fuel your athletic activities.")
            )
        }
    }
}
