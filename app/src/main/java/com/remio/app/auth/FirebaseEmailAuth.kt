package com.remio.app.auth

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.FirebaseNetworkException
import kotlinx.coroutines.tasks.await

/**
 * Small wrapper around [FirebaseAuth] so the rest of the app can call
 * **suspend** functions from a coroutine (good for Android + Compose).
 *
 * Presentation idea: *“We ask Firebase to create or verify the account;
 * Firebase runs on Google’s servers and tells us success or failure.”*
 */
object FirebaseEmailAuth {

    /**
     * Lazy so FirebaseAuth.getInstance() is only called AFTER FirebaseApp has been
     * initialised by the google-services plugin (which happens inside Application.onCreate).
     * Calling getInstance() too early — at class-load time — throws:
     *   "Default FirebaseApp is not initialized in this process"
     * and crashes the whole app before the first screen is shown.
     */
    private val auth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }

    /**
     * **Sign Up** — registers a new user with email + password on Firebase.
     *
     * - On **Success**, the user is created in the cloud.
     * - We then **sign out** locally so the next screen (Sign In) starts “logged out”
     *   until the user signs in on purpose (matches your navigation flow).
     */
    suspend fun signUpWithEmail(email: String, password: String): AuthOutcome =
        try {
            auth.createUserWithEmailAndPassword(email, password).await()
            // New account exists in Firebase; clear local session so Sign In is required.
            auth.signOut()
            AuthOutcome.Success
        } catch (e: Exception) {
            AuthOutcome.Error(e.toUserMessage())
        }

    /**
     * **Sign In** — checks email + password against Firebase.
     *
     * On **Success**, [FirebaseAuth.getCurrentUser] is set until you call [signOutOfFirebase].
     */
    suspend fun signInWithEmail(email: String, password: String): AuthOutcome =
        try {
            auth.signInWithEmailAndPassword(email, password).await()
            AuthOutcome.Success
        } catch (e: Exception) {
            AuthOutcome.Error(e.toUserMessage())
        }

    /**
     * Google sign-in using an ID token from GoogleSignInAccount.
     */
    suspend fun signInWithGoogleIdToken(idToken: String): AuthOutcome =
        try {
            val credential = GoogleAuthProvider.getCredential(idToken, null)
            auth.signInWithCredential(credential).await()
            AuthOutcome.Success
        } catch (e: Exception) {
            AuthOutcome.Error(e.toUserMessage())
        }

    /**
     * Sends Firebase password reset email to the given address.
     */
    suspend fun sendPasswordReset(email: String): AuthOutcome =
        try {
            auth.sendPasswordResetEmail(email).await()
            AuthOutcome.Success
        } catch (e: Exception) {
            AuthOutcome.Error(e.toUserMessage())
        }

    /** Call this on **Logout** so Firebase also forgets the active user on this device. */
    fun signOutOfFirebase() {
        auth.signOut()
    }

    /** Use after Sign In if you need the logged-in Firebase user (email, uid, etc.). */
    fun currentFirebaseUser() = auth.currentUser
}

/** Simple result type for the UI: either it worked, or show one error string. */
sealed class AuthOutcome {
    data object Success : AuthOutcome()
    data class Error(val message: String) : AuthOutcome()
}

/**
 * Map exceptions from [Task.await] / Firebase into user-visible strings.
 * Walks `.cause` because Firebase often wraps the real [FirebaseAuth*Exception].
 */
private fun Exception.toUserMessage(): String {
    var e: Throwable? = this
    while (e != null) {
        when (e) {
            is FirebaseNetworkException ->
                return "No internet connection. Check Wi‑Fi / mobile data."
            is FirebaseAuthWeakPasswordException ->
                return "Password is too weak. Use at least 6 characters."
            is FirebaseAuthUserCollisionException ->
                return "This email is already registered."
            is FirebaseAuthInvalidUserException ->
                return "No account found for this email."
            is FirebaseAuthInvalidCredentialsException ->
                return "Invalid email or password."
            else -> { /* walk chain */ }
        }
        e = e.cause
    }
    return localizedMessage?.takeIf { it.isNotBlank() } ?: "Something went wrong. Try again."
}
