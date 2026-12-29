package com.example.ui.viewmodel

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.FirestoreRepository
import com.example.model.UserProfile
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

fun Context.findActivity(): Activity? {
    var current = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

class AuthViewModel(private val repository: FirestoreRepository) : ViewModel() {
    private val auth: FirebaseAuth = Firebase.auth

    private val _currentUser = MutableStateFlow<FirebaseUser?>(auth.currentUser)
    val currentUser: StateFlow<FirebaseUser?> = _currentUser.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    init {
        auth.addAuthStateListener { firebaseAuth ->
            _currentUser.value = firebaseAuth.currentUser
        }
    }

    fun clearError() {
        _errorMessage.value = null
    }

    fun attemptAutoSignIn(context: Context) {
        if (auth.currentUser != null) return

        val webClientId = try {
            context.getString(R.string.default_web_client_id)
        } catch (e: Exception) {
            Log.w("AuthViewModel", "default_web_client_id not found")
            return
        }

        viewModelScope.launch {
            try {
                val credentialManager = CredentialManager.create(context)
                val googleIdOption = GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(true)
                    .setServerClientId(webClientId)
                    .setAutoSelectEnabled(true)
                    .build()

                val request = GetCredentialRequest.Builder()
                    .addCredentialOption(googleIdOption)
                    .build()

                val activity = context.findActivity() ?: return@launch
                val result = credentialManager.getCredential(activity, request)
                handleCredential(result.credential)
            } catch (e: Exception) {
                // Silent auto sign-in failure is expected if no prior session
                Log.d("AuthViewModel", "Auto sign-in silent pass: ${e.message}")
            }
        }
    }

    fun signInWithGoogle(context: Context) {
        _isLoading.value = true
        _errorMessage.value = null

        val webClientId = try {
            context.getString(R.string.default_web_client_id)
        } catch (e: Exception) {
            _isLoading.value = false
            _errorMessage.value = "Google Web Client ID missing from configuration."
            return
        }

        viewModelScope.launch {
            try {
                val activity = context.findActivity()
                if (activity == null) {
                    _isLoading.value = false
                    _errorMessage.value = "Activity context required for sign-in."
                    return@launch
                }

                val credentialManager = CredentialManager.create(context)
                val signInOption = GetSignInWithGoogleOption.Builder(webClientId)
                    .build()

                val request = GetCredentialRequest.Builder()
                    .addCredentialOption(signInOption)
                    .build()

                val result = credentialManager.getCredential(activity, request)
                handleCredential(result.credential)
            } catch (e: GetCredentialCancellationException) {
                Log.w("AuthViewModel", "User cancelled Google sign in", e)
                _isLoading.value = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("AuthViewModel", "Sign in failed", e)
                _isLoading.value = false
                _errorMessage.value = "Sign in failed: ${e.localizedMessage ?: "Unknown error"}"
            }
        }
    }

    private suspend fun handleCredential(credential: androidx.credentials.Credential) {
        if (credential is androidx.credentials.CustomCredential &&
            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            val googleIdToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
            val firebaseCred = GoogleAuthProvider.getCredential(googleIdToken, null)
            val authResult = auth.signInWithCredential(firebaseCred).await()
            val user = authResult.user

            if (user != null) {
                // Initialize user profile in Firestore
                val initialProfile = UserProfile(
                    userId = user.uid,
                    displayName = user.displayName ?: "Runner",
                    photoUrl = user.photoUrl?.toString(),
                    bio = "Ready to run & beat goals with FitPulse AI!"
                )
                repository.saveUserProfile(initialProfile)
            }
        }
        _isLoading.value = false
    }

    fun signOut() {
        viewModelScope.launch {
            withContext(NonCancellable + Dispatchers.IO) {
                auth.signOut()
            }
            _currentUser.value = null
        }
    }
}
