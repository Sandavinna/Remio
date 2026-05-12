package com.remio.app

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.remio.app.auth.AuthOutcome
import com.remio.app.auth.FirebaseEmailAuth
import com.remio.app.data.FirestoreTask
import com.remio.app.data.FirestoreTaskRepository
import com.remio.app.data.PasswordHasher
import com.remio.app.data.SessionStore
import com.remio.app.data.UserEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.UUID

@Composable
fun RemioApp() {
    val appContext = LocalContext.current
    val application = remember { appContext.applicationContext as RemioApplication }
    val database = remember { application.database }
    val sessionStore = remember { SessionStore(application) }
    val scope = rememberCoroutineScope()

    var sessionUserId by remember { mutableStateOf<Long?>(null) }
    var currentUser by remember { mutableStateOf<UserEntity?>(null) }

    var profilePhotoPath by rememberSaveable { mutableStateOf<String?>(null) }
    var profilePhotoNonce by rememberSaveable { mutableStateOf(0) }

    LaunchedEffect(Unit) {
        launch {
            sessionStore.sessionUserIdFlow.collect { sessionUserId = it }
        }
    }

    LaunchedEffect(sessionUserId) {
        val uid = sessionUserId
        currentUser = if (uid == null || uid <= 0L) {
            null
        } else {
            withContext(Dispatchers.IO) { database.userDao().getById(uid) }
        }
        if (uid == null || uid <= 0L) {
            profilePhotoPath = null
        } else if (ProfilePhotoStore.hasPhoto(appContext, uid)) {
            profilePhotoPath = ProfilePhotoStore.absolutePath(appContext, uid)
        } else {
            profilePhotoPath = null
        }
        profilePhotoNonce++
    }

    // -------------------------------------------------------------------------
    // Load tasks in real-time from Firestore.
    // We use the Firebase UID (string) as the Firestore document key.
    // produceState re-runs whenever firebaseUid changes (login / logout).
    // -------------------------------------------------------------------------
    val firebaseUid = FirebaseEmailAuth.currentFirebaseUser()?.uid

    val tasks by produceState<List<TaskItem>>(initialValue = emptyList(), firebaseUid) {
        val uid = firebaseUid
        if (uid.isNullOrBlank()) {
            value = emptyList()
            return@produceState
        }
        // Firestore real-time listener — updates UI whenever a task is added/changed/deleted.
        FirestoreTaskRepository.observeTasks(uid).collect { firestoreTasks ->
            value = firestoreTasks.map { t ->
                // Build the "date | time" display string the existing TaskCard already shows.
                val schedule = listOf(t.date, t.time).filter { it.isNotBlank() }.joinToString(" | ")
                TaskItem(
                    id          = t.id,
                    title       = t.title,
                    description = t.description,
                    schedule    = schedule,
                    completed   = t.isCompleted
                )
            }
        }
    }

    var currentScreen by rememberSaveable { mutableStateOf(AppScreen.Splash) }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var helperText by rememberSaveable { mutableStateOf("") }
    var signUpName by rememberSaveable { mutableStateOf("") }
    var signUpEmail by rememberSaveable { mutableStateOf("") }
    var signUpPassword by rememberSaveable { mutableStateOf("") }
    var signUpHelperText by rememberSaveable { mutableStateOf("") }
    var forgotPasswordEmail by rememberSaveable { mutableStateOf("") }
    var forgotPasswordHelperText by rememberSaveable { mutableStateOf("") }
    var currentTab by rememberSaveable { mutableStateOf(HomeTab.Home) }
    var taskSearch by rememberSaveable { mutableStateOf("") }
    /** True while email/password or Google auth is talking to Firebase — blocks double taps. */
    var authBusy by remember { mutableStateOf(false) }

    // Keep one place for "firebase user -> local Room user" mapping.
    // IMPORTANT: FirebaseAuth completion often runs on the main thread — Room must NEVER run there.
    // Always read/write Room inside withContext(IO) so the coroutine does not crash with no UI feedback.
    suspend fun syncFirebaseUserToLocalAndOpenHome(emailFallback: String) {
        val fbUser = FirebaseEmailAuth.currentFirebaseUser()
        val mail = fbUser?.email?.trim()?.lowercase(Locale.getDefault()) ?: emailFallback
        val displayName = fbUser?.displayName?.trim().orEmpty()
        val localUser = withContext(Dispatchers.IO) {
            var u = database.userDao().getByEmail(mail)
            if (u == null) {
                val fallbackName =
                    if (displayName.isNotBlank()) displayName
                    else mail.substringBefore('@').replaceFirstChar {
                        if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString()
                    }
                val newId = database.userDao().insertUser(
                    UserEntity(
                        fullName = fallbackName,
                        email = mail,
                        passwordHash = ""
                    )
                )
                u = database.userDao().getById(newId)
            }
            u!!
        }
        withContext(Dispatchers.Main) {
            sessionStore.setCurrentUserId(localUser.id)
            email = mail
            currentScreen = AppScreen.Home
            currentTab = HomeTab.Home
        }
    }

    // Google Sign-In client (uses OAuth client id generated from google-services.json).
    val googleSignInClient = remember(appContext) {
        val webClientIdRes = appContext.resources.getIdentifier(
            "default_web_client_id",
            "string",
            appContext.packageName
        )
        val webClientId = if (webClientIdRes != 0) appContext.getString(webClientIdRes) else ""
        val options = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .apply {
                if (webClientId.isNotBlank()) {
                    requestIdToken(webClientId)
                }
            }
            .build()
        GoogleSignIn.getClient(appContext, options)
    }

    val googleSignInLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
        try {
            val account = task.getResult(ApiException::class.java)
            val idToken = account.idToken
            if (idToken.isNullOrBlank()) {
                helperText = "Google Sign-In is not fully configured. Add Web client ID in Firebase."
                signUpHelperText = helperText
                return@rememberLauncherForActivityResult
            }
            helperText = ""
            signUpHelperText = ""
            authBusy = true
            scope.launch(Dispatchers.IO) {
                try {
                    withTimeout(60_000L) {
                        when (val outcome = FirebaseEmailAuth.signInWithGoogleIdToken(idToken)) {
                            is AuthOutcome.Error -> withContext(Dispatchers.Main) {
                                helperText = outcome.message
                                signUpHelperText = outcome.message
                            }

                            AuthOutcome.Success -> {
                                syncFirebaseUserToLocalAndOpenHome(
                                    account.email?.lowercase(Locale.getDefault()).orEmpty()
                                )
                            }
                        }
                    }
                } catch (e: TimeoutCancellationException) {
                    withContext(Dispatchers.Main) {
                        helperText = "Sign-in timed out. Check internet and try again."
                        signUpHelperText = helperText
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        helperText = e.message?.takeIf { it.isNotBlank() }
                            ?: "Google sign in failed. Please try again."
                        signUpHelperText = helperText
                    }
                } finally {
                    withContext(Dispatchers.Main) { authBusy = false }
                }
            }
        } catch (_: ApiException) {
            helperText = "Google sign in failed. Please try again."
            signUpHelperText = helperText
        }
    }

    LaunchedEffect(Unit) {
        delay(1400)
        val uid = withContext(Dispatchers.IO) { sessionStore.readCurrentUserId() }
        currentScreen = if (uid != null) AppScreen.Home else AppScreen.SignIn
        if (uid != null) {
            currentTab = HomeTab.Home
        }
    }

    when (currentScreen) {
        AppScreen.Splash -> SplashScreen()
        AppScreen.SignIn -> SignInScreen(
            email = email,
            password = password,
            helperText = helperText,
            isBusy = authBusy,
            onEmailChange = { if (!authBusy) email = it },
            onPasswordChange = { if (!authBusy) password = it },
            onSignIn = signIn@{
                // --- Validation (same UX as before: show text under the fields) ---
                if (authBusy) return@signIn
                if (email.isBlank() || password.isBlank()) {
                    helperText = "Please enter e-mail and password"
                } else {
                    helperText = ""
                    authBusy = true
                    // Run Firebase + Room off the UI thread (more reliable on real devices).
                    scope.launch(Dispatchers.IO) {
                        try {
                            val normalized = email.trim().lowercase(Locale.getDefault())
                            // If this hangs >60s (weak network / Play Services), user gets an error instead of silence.
                            withTimeout(60_000L) {
                                when (val outcome = FirebaseEmailAuth.signInWithEmail(normalized, password)) {
                                    is AuthOutcome.Error -> withContext(Dispatchers.Main) {
                                        helperText = outcome.message
                                    }

                                    AuthOutcome.Success -> {
                                        syncFirebaseUserToLocalAndOpenHome(normalized)
                                    }
                                }
                            }
                        } catch (_: TimeoutCancellationException) {
                            withContext(Dispatchers.Main) {
                                helperText =
                                    "Sign-in timed out. Check Wi‑Fi/mobile data, then try again."
                            }
                        } catch (e: Exception) {
                            withContext(Dispatchers.Main) {
                                helperText = e.message?.takeIf { it.isNotBlank() }
                                    ?: "Sign in failed. Please try again."
                            }
                        } finally {
                            withContext(Dispatchers.Main) { authBusy = false }
                        }
                    }
                }
            },
            onForgotPassword = forgot@{
                if (authBusy) return@forgot
                forgotPasswordEmail = email
                forgotPasswordHelperText = ""
                currentScreen = AppScreen.ForgotPasswordPlaceholder
            },
            onSignUp = { if (!authBusy) currentScreen = AppScreen.SignUp },
            onGoogleSignIn = {
                if (!authBusy) googleSignInLauncher.launch(googleSignInClient.signInIntent)
            }
        )
        AppScreen.SignUp -> SignUpScreen(
            name = signUpName,
            email = signUpEmail,
            password = signUpPassword,
            helperText = signUpHelperText,
            isBusy = authBusy,
            onNameChange = { if (!authBusy) signUpName = it },
            onEmailChange = { if (!authBusy) signUpEmail = it },
            onPasswordChange = { if (!authBusy) signUpPassword = it },
            onSignUp = signUpBtn@{
                if (authBusy) return@signUpBtn
                if (
                    signUpName.isBlank() ||
                    signUpEmail.isBlank() ||
                    signUpPassword.isBlank()
                ) {
                    signUpHelperText = "Please fill all fields"
                } else {
                    signUpHelperText = ""
                    authBusy = true
                    scope.launch(Dispatchers.IO) {
                        try {
                            val mail = signUpEmail.trim().lowercase(Locale.getDefault())

                            withTimeout(60_000L) {
                                // --- Step 1: Firebase creates the account (duplicate / weak password handled here) ---
                                when (val outcome = FirebaseEmailAuth.signUpWithEmail(mail, signUpPassword)) {
                                    is AuthOutcome.Error -> withContext(Dispatchers.Main) {
                                        signUpHelperText = outcome.message
                                    }

                                    AuthOutcome.Success -> {
                                        // --- Step 2: Mirror user into Room (same IO context) ---
                                        val existing = database.userDao().getByEmail(mail)
                                        if (existing == null) {
                                            database.userDao().insertUser(
                                                UserEntity(
                                                    fullName = signUpName.trim(),
                                                    email = mail,
                                                    passwordHash = ""
                                                )
                                            )
                                        } else {
                                            database.userDao().updateUser(
                                                existing.copy(fullName = signUpName.trim())
                                            )
                                        }
                                        withContext(Dispatchers.Main) {
                                            signUpPassword = ""
                                            email = mail
                                            currentScreen = AppScreen.SignIn
                                        }
                                    }
                                }
                            }
                        } catch (_: TimeoutCancellationException) {
                            withContext(Dispatchers.Main) {
                                signUpHelperText =
                                    "Sign-up timed out. Check Wi‑Fi/mobile data, then try again."
                            }
                        } catch (e: Exception) {
                            withContext(Dispatchers.Main) {
                                signUpHelperText = e.message?.takeIf { it.isNotBlank() }
                                    ?: "Sign up failed. Please try again."
                            }
                        } finally {
                            withContext(Dispatchers.Main) { authBusy = false }
                        }
                    }
                }
            },
            onSignIn = { if (!authBusy) currentScreen = AppScreen.SignIn },
            onGoogleSignUp = {
                if (!authBusy) googleSignInLauncher.launch(googleSignInClient.signInIntent)
            }
        )
        AppScreen.ForgotPasswordPlaceholder -> ForgotPasswordScreen(
            email = forgotPasswordEmail,
            helperText = forgotPasswordHelperText,
            onEmailChange = { forgotPasswordEmail = it },
            onBack = { currentScreen = AppScreen.SignIn },
            onSendReset = {
                if (forgotPasswordEmail.isBlank()) {
                    forgotPasswordHelperText = "Please enter your e-mail"
                } else {
                    forgotPasswordHelperText = ""
                    scope.launch(Dispatchers.IO) {
                        val normalized = forgotPasswordEmail.trim().lowercase(Locale.getDefault())
                        when (val outcome = FirebaseEmailAuth.sendPasswordReset(normalized)) {
                            is AuthOutcome.Error -> withContext(Dispatchers.Main) {
                                forgotPasswordHelperText = outcome.message
                            }
                            AuthOutcome.Success -> withContext(Dispatchers.Main) {
                                forgotPasswordHelperText =
                                    "Password reset link sent. Check your e-mail inbox."
                            }
                        }
                    }
                }
            }
        )
        AppScreen.Settings -> SettingsScreen(
            onBack = {
                currentScreen = AppScreen.Home
                currentTab = HomeTab.Home
            },
            onLogout = {
                scope.launch(Dispatchers.IO) {
                    FirebaseEmailAuth.signOutOfFirebase()
                    sessionStore.clearSession()
                }
                currentScreen = AppScreen.SignIn
            },
            onEditProfile = { currentScreen = AppScreen.EditProfile },
            onAboutDeveloper = { currentScreen = AppScreen.AboutDeveloper }
        )
        AppScreen.EditProfile -> {
            val uid = sessionUserId
            if (uid == null) {
                Box(modifier = Modifier.fillMaxSize()) {
                    LaunchedEffect(Unit) { currentScreen = AppScreen.SignIn }
                }
            } else {
                EditProfileScreen(
                    initialUsername = currentUser?.fullName.orEmpty(),
                    initialEmail = currentUser?.email.orEmpty(),
                    userId = uid,
                    profilePhotoPath = profilePhotoPath,
                    profilePhotoNonce = profilePhotoNonce,
                    onBack = { currentScreen = AppScreen.Settings },
                    onPhotoPicked = {
                        profilePhotoPath = ProfilePhotoStore.absolutePath(appContext, uid)
                        profilePhotoNonce++
                    },
                    onPhotoRemoved = {
                        ProfilePhotoStore.clear(appContext, uid)
                        profilePhotoPath = null
                        profilePhotoNonce++
                    },
                    onUpdate = { name, mail, newPassword ->
                        scope.launch(Dispatchers.IO) {
                            val u = database.userDao().getById(uid) ?: return@launch
                            val emailLower = mail.trim().lowercase(Locale.getDefault())
                            val other = database.userDao().getByEmail(emailLower)
                            if (other != null && other.id != uid) {
                                withContext(Dispatchers.Main) {
                                    Toast.makeText(
                                        appContext,
                                        "That email is already used by another account",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                                return@launch
                            }
                            val hash =
                                if (newPassword.isNotBlank()) PasswordHasher.hash(newPassword) else u.passwordHash
                            database.userDao().updateUser(
                                u.copy(fullName = name.trim(), email = emailLower, passwordHash = hash)
                            )
                            withContext(Dispatchers.Main) {
                                email = emailLower
                                currentScreen = AppScreen.Settings
                            }
                        }
                    }
                )
            }
        }
        AppScreen.AboutDeveloper -> AboutDeveloperScreen(
            profilePhotoPath = profilePhotoPath,
            profilePhotoNonce = profilePhotoNonce,
            onBack = { currentScreen = AppScreen.Settings }
        )
        AppScreen.Home -> HomeTasksScreen(
            userName = currentUser?.fullName.orEmpty().ifBlank { "User" },
            userEmail = currentUser?.email.orEmpty(),
            profilePhotoPath = profilePhotoPath,
            profilePhotoNonce = profilePhotoNonce,
            currentTab = currentTab,
            searchQuery = taskSearch,
            tasks = tasks,
            onTabChange = { tab ->
                if (tab == HomeTab.Settings) {
                    currentScreen = AppScreen.Settings
                } else {
                    currentTab = tab
                }
            },
            onSearchQueryChange = { taskSearch = it },
            onAddTask = { title, description, date, time ->
                // Save a new task to Firestore under users/{uid}/tasks/{taskId}
                val uid = FirebaseEmailAuth.currentFirebaseUser()?.uid ?: return@HomeTasksScreen
                scope.launch(Dispatchers.IO) {
                    FirestoreTaskRepository.addTask(
                        uid  = uid,
                        task = FirestoreTask(
                            id          = UUID.randomUUID().toString(),
                            title       = title,
                            description = description,
                            date        = date,
                            time        = time,
                            isCompleted = false,
                            createdAt   = System.currentTimeMillis()
                        )
                    )
                }
            },
            onToggleCompleted = { taskId ->
                // Flip the isCompleted flag in Firestore.
                val uid = FirebaseEmailAuth.currentFirebaseUser()?.uid ?: return@HomeTasksScreen
                val currentValue = tasks.find { it.id == taskId }?.completed ?: return@HomeTasksScreen
                scope.launch(Dispatchers.IO) {
                    FirestoreTaskRepository.toggleCompleted(uid, taskId, currentValue)
                }
            },
            onDeleteTask = { taskId ->
                val uid = FirebaseEmailAuth.currentFirebaseUser()?.uid ?: return@HomeTasksScreen
                scope.launch(Dispatchers.IO) {
                    FirestoreTaskRepository.deleteTask(uid, taskId)
                }
            },
            onLogout = {
                scope.launch(Dispatchers.IO) {
                    FirebaseEmailAuth.signOutOfFirebase()
                    sessionStore.clearSession()
                }
                currentScreen = AppScreen.SignIn
            }
        )
    }
}

@Composable
private fun SplashScreen() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF1A57B6),
                        Color(0xFF022A4A)
                    )
                )
            )
    ) {
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(116.dp)
                    .clip(RoundedCornerShape(30.dp))
                    .background(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF6D6BFF),
                                Color(0xFF5A55EA)
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "\uD83D\uDD14",
                    fontSize = 42.sp
                )
            }
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = "Remio",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 40.sp
            )
        }
        Text(
            text = "v 1.0.0",
            color = Color.White,
            fontSize = 34.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 92.dp)
        )
    }
}

@Composable
private fun SignInScreen(
    email: String,
    password: String,
    helperText: String,
    isBusy: Boolean,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onSignIn: () -> Unit,
    onForgotPassword: () -> Unit,
    onSignUp: () -> Unit,
    onGoogleSignIn: () -> Unit
) {
    val scrollState = rememberScrollState()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF1A57B6),
                        Color(0xFF022A4A)
                    )
                )
            )
            .imePadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 26.dp)
                .padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(50.dp))
            TopLogoBlock()
            Spacer(modifier = Modifier.height(62.dp))
            Text(
                text = "Have an other productive day !",
                color = Color.White,
                fontSize = 24.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Start
            )
            Spacer(modifier = Modifier.height(32.dp))

            InputWithLeadingIcon(
                value = email,
                placeholder = "E-mail",
                icon = "\u2709",
                onValueChange = onEmailChange,
                keyboardType = KeyboardType.Email
            )

            Spacer(modifier = Modifier.height(26.dp))

            InputWithLeadingIcon(
                value = password,
                placeholder = "Password",
                icon = "\uD83D\uDD12",
                onValueChange = onPasswordChange,
                keyboardType = KeyboardType.Password,
                isPassword = true
            )

            Spacer(modifier = Modifier.height(14.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "forget password?",
                    color = Color(0xFFCCD4E7),
                    fontSize = 15.sp,
                    textDecoration = TextDecoration.Underline,
                    modifier = Modifier.clickable(enabled = !isBusy, onClick = onForgotPassword)
                )
            }

            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = onSignIn,
                enabled = !isBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1FA8E8))
            ) {
                Text(
                    text = if (isBusy) "Signing in…" else "sign in",
                    color = Color.White,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            if (helperText.isNotBlank()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = helperText,
                    color = Color(0xFFFFD4A8),
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Don’t have an account? ",
                    color = Color.White,
                    fontSize = 17.sp
                )
                Text(
                    text = "sign up",
                    color = Color(0xFF29B8FF),
                    fontSize = 17.sp,
                    modifier = Modifier.clickable(enabled = !isBusy, onClick = onSignUp)
                )
            }

            Spacer(modifier = Modifier.height(48.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center
            ) {
                Text(text = "Sign In with:", color = Color.White, fontSize = 18.sp)
                Spacer(modifier = Modifier.width(18.dp))
                SocialButton(label = "G", enabled = !isBusy, onClick = onGoogleSignIn)
            }
        }
    }
}

@Composable
private fun ForgotPasswordScreen(
    email: String,
    helperText: String,
    onEmailChange: (String) -> Unit,
    onBack: () -> Unit,
    onSendReset: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF1A57B6),
                        Color(0xFF022A4A)
                    )
                )
            )
            .imePadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(50.dp))
            TopLogoBlock()
            Spacer(modifier = Modifier.height(46.dp))
            Text(
                text = "Forgot Password",
                color = Color.White,
                fontSize = 34.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Start
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Enter your account e-mail. We will send a reset link.",
                color = Color(0xFFCCD9EE),
                fontSize = 16.sp,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Start
            )
            Spacer(modifier = Modifier.height(30.dp))

            InputWithLeadingIcon(
                value = email,
                placeholder = "E-mail",
                icon = "\u2709",
                onValueChange = onEmailChange,
                keyboardType = KeyboardType.Email
            )

            Spacer(modifier = Modifier.height(24.dp))
            Button(
                onClick = onSendReset,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1FA8E8))
            ) {
                Text(
                    text = "send reset link",
                    color = Color.White,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "Back to sign in",
                color = Color(0xFF29B8FF),
                fontSize = 16.sp,
                textDecoration = TextDecoration.Underline,
                modifier = Modifier.clickable(onClick = onBack)
            )

            if (helperText.isNotBlank()) {
                Spacer(modifier = Modifier.height(18.dp))
                Text(
                    text = helperText,
                    color = Color(0xFFC9E9FF),
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun SignUpScreen(
    name: String,
    email: String,
    password: String,
    helperText: String,
    isBusy: Boolean,
    onNameChange: (String) -> Unit,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onSignUp: () -> Unit,
    onSignIn: () -> Unit,
    onGoogleSignUp: () -> Unit
) {
    val scrollState = rememberScrollState()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF1A57B6),
                        Color(0xFF022A4A)
                    )
                )
            )
            .imePadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(44.dp))
            TopLogoBlock()
            Spacer(modifier = Modifier.height(34.dp))
            Text(
                text = "Welcome to Remio",
                color = Color.White,
                fontSize = 42.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Start
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "create an account and Join us now!",
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Start
            )
            Spacer(modifier = Modifier.height(30.dp))

            InputWithLeadingIcon(
                value = name,
                placeholder = "Full Name",
                icon = "\uD83D\uDC64",
                onValueChange = onNameChange,
                keyboardType = KeyboardType.Text,
                isPassword = false
            )
            Spacer(modifier = Modifier.height(16.dp))
            InputWithLeadingIcon(
                value = email,
                placeholder = "E-mail",
                icon = "\u2709",
                onValueChange = onEmailChange,
                keyboardType = KeyboardType.Email
            )
            Spacer(modifier = Modifier.height(16.dp))
            InputWithLeadingIcon(
                value = password,
                placeholder = "Password",
                icon = "\uD83D\uDD12",
                onValueChange = onPasswordChange,
                keyboardType = KeyboardType.Password,
                isPassword = true
            )
            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = onSignUp,
                enabled = !isBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1FA8E8))
            ) {
                Text(
                    text = if (isBusy) "Creating account…" else "sign up",
                    color = Color.White,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            if (helperText.isNotBlank()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = helperText,
                    color = Color(0xFFFFD4A8),
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Already have an account? ",
                    color = Color.White,
                    fontSize = 17.sp
                )
                Text(
                    text = "sign in",
                    color = Color(0xFF29B8FF),
                    fontSize = 17.sp,
                    modifier = Modifier.clickable(enabled = !isBusy, onClick = onSignIn)
                )
            }

            Spacer(modifier = Modifier.height(44.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center
            ) {
                Text(text = "Sign Up with:", color = Color.White, fontSize = 18.sp)
                Spacer(modifier = Modifier.width(18.dp))
                SocialButton(label = "G", enabled = !isBusy, onClick = onGoogleSignUp)
            }
        }
    }
}

@Composable
private fun TopLogoBlock() {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(116.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color(0xFF6F6CFF), Color(0xFF5B55EA))
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(text = "\uD83D\uDD14", fontSize = 42.sp)
        }
    }
}

@Composable
private fun InputWithLeadingIcon(
    value: String,
    placeholder: String,
    icon: String,
    onValueChange: (String) -> Unit,
    keyboardType: KeyboardType,
    isPassword: Boolean = false
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp),
        singleLine = true,
        placeholder = {
            Text(text = placeholder, color = Color(0xFF9D9D9D), fontSize = 19.sp)
        },
        leadingIcon = {
            Text(text = icon, fontSize = 19.sp, color = Color.Black)
        },
        visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        shape = RoundedCornerShape(10.dp),
        textStyle = TextStyle(fontSize = 19.sp, color = Color.Black),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Color.Transparent,
            unfocusedBorderColor = Color.Transparent,
            focusedContainerColor = Color(0xFFF4F4F4),
            unfocusedContainerColor = Color(0xFFF4F4F4),
            cursorColor = Color(0xFF004875)
        )
    )
}

@Composable
private fun SocialButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White)
            .border(1.dp, Color(0xFFE2E2E2), RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = if (label == "G") 28.sp else 24.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (label == "G") Color(0xFF4285F4) else Color(0xFF404040)
        )
    }
}

@Composable
private fun HomeTasksScreen(
    userName: String,
    userEmail: String,
    profilePhotoPath: String?,
    profilePhotoNonce: Int,
    currentTab: HomeTab,
    searchQuery: String,
    tasks: List<TaskItem>,
    onTabChange: (HomeTab) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    // title, description, date, time
    onAddTask: (String, String, String, String) -> Unit,
    onToggleCompleted: (String) -> Unit,
    onDeleteTask: (String) -> Unit,
    onLogout: () -> Unit
) {
    var showAddTask by rememberSaveable { mutableStateOf(false) }
    val filteredTasks = tasks.filter { it.title.contains(searchQuery, ignoreCase = true) }
    val incompleteTasks = filteredTasks.filter { !it.completed }
    val completedTasks = filteredTasks.filter { it.completed }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(colors = listOf(Color(0xFF1A57B6), Color(0xFF022A4A))))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(top = 12.dp, bottom = 86.dp)
        ) {
            when (currentTab) {
                HomeTab.Home -> {
                    UserHeader(
                        userName = userName,
                        userEmail = userEmail,
                        profilePhotoPath = profilePhotoPath,
                        profilePhotoNonce = profilePhotoNonce,
                        onLogout = onLogout
                    )
                    Spacer(modifier = Modifier.height(22.dp))
                    SectionTitle("Incomplete Tasks")
                    Spacer(modifier = Modifier.height(10.dp))
                    if (incompleteTasks.isEmpty()) {
                        EmptyTasksHint("No tasks yet. Go to Tasks tab and tap + to add one.")
                    } else {
                        incompleteTasks.forEach { task ->
                            TaskCard(
                                task = task,
                                onToggleCompleted = { onToggleCompleted(task.id) },
                                onDelete = { onDeleteTask(task.id) }
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    SectionTitle("Completed Tasks")
                    Spacer(modifier = Modifier.height(10.dp))
                    if (completedTasks.isEmpty()) {
                        EmptyTasksHint("No completed tasks yet.")
                    } else {
                        completedTasks.forEach { task ->
                            TaskCard(
                                task = task,
                                onToggleCompleted = { onToggleCompleted(task.id) },
                                onDelete = { onDeleteTask(task.id) }
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                        }
                    }
                }

                HomeTab.Tasks -> {
                    SearchBar(searchQuery = searchQuery, onSearchQueryChange = onSearchQueryChange)
                    Spacer(modifier = Modifier.height(22.dp))
                    SectionTitle("Tasks List")
                    Spacer(modifier = Modifier.height(12.dp))
                    if (filteredTasks.isEmpty()) {
                        EmptyTasksHint("No tasks found. Tap + to create one.")
                    } else {
                        filteredTasks.forEach { task ->
                            TaskCard(
                                task = task,
                                onToggleCompleted = { onToggleCompleted(task.id) },
                                onDelete = { onDeleteTask(task.id) }
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                        }
                    }
                }

                HomeTab.Settings -> { /* Navigates to AppScreen.Settings */ }
            }
        }

        if (currentTab == HomeTab.Tasks) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = 96.dp, end = 18.dp)
                    .size(58.dp)
                    .clip(RoundedCornerShape(29.dp))
                    .background(Color(0xFF53DBFF))
                    .clickable { showAddTask = true },
                contentAlignment = Alignment.Center
            ) {
                Text("+", fontSize = 30.sp, color = Color.White, fontWeight = FontWeight.Bold)
            }
        }

        BottomBar(
            currentTab = currentTab,
            onTabChange = onTabChange,
            modifier = Modifier.align(Alignment.BottomCenter)
        )

        if (showAddTask) {
            AddTaskDialog(
                onDismiss = { showAddTask = false },
                // Pass all four fields up to RemioApp which sends them to Firestore.
                onAdd = { title, description, date, time ->
                    onAddTask(title, description, date, time)
                    showAddTask = false
                    onTabChange(HomeTab.Home)
                }
            )
        }
    }
}

@Composable
private fun SettingsScreen(
    onBack: () -> Unit,
    onLogout: () -> Unit,
    onEditProfile: () -> Unit,
    onAboutDeveloper: () -> Unit
) {
    val accentBlue = Color(0xFF53DBFF)
    val logoutPink = Color(0xFFE85D75)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(colors = listOf(Color(0xFF1A57B6), Color(0xFF022A4A))))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 20.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 28.dp)
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .size(44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(accentBlue)
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = "<", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Medium)
                }
                Text(
                    text = "Settings",
                    modifier = Modifier.align(Alignment.Center),
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            SettingsMenuRow(
                leading = {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .border(2.dp, Color.White, RoundedCornerShape(20.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("\uD83D\uDC64", fontSize = 18.sp)
                    }
                },
                label = "Edit Profile",
                onClick = onEditProfile
            )
            Spacer(modifier = Modifier.height(18.dp))
            SettingsMenuRow(
                leading = {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(accentBlue),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("i", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                },
                label = "Dev. Info",
                onClick = onAboutDeveloper
            )

            Spacer(modifier = Modifier.weight(1f))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 36.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(Color.White)
                    .clickable(onClick = onLogout)
                    .padding(vertical = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("\u2190", color = logoutPink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("Logout", color = logoutPink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun ProfileSubScreenHeader(title: String, onBack: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 20.dp)
    ) {
        Text(
            text = "<",
            color = Color.White,
            fontSize = 28.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .clickable(onClick = onBack)
                .padding(4.dp)
        )
        Text(
            text = title,
            modifier = Modifier.align(Alignment.Center),
            color = Color.White,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun ProfileAvatarImage(
    photoPath: String?,
    loadNonce: Int,
    initials: String,
    size: Dp,
    borderWidth: Dp = 0.dp,
    borderColor: Color = Color.White,
    fallbackBackground: Color = Color(0xFFE8E8E8),
    initialsColor: Color = Color(0xFF9E9E9E),
    initialsSp: TextUnit = 40.sp
) {
    var bitmap by remember(photoPath, loadNonce) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(photoPath, loadNonce) {
        bitmap = withContext(Dispatchers.IO) {
            if (photoPath.isNullOrBlank()) return@withContext null
            val file = File(photoPath)
            if (!file.exists()) return@withContext null
            runCatching { BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() }.getOrNull()
        }
    }
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .then(
                if (borderWidth > 0.dp) {
                    Modifier.border(borderWidth, borderColor, CircleShape)
                } else {
                    Modifier
                }
            )
            .background(fallbackBackground),
        contentAlignment = Alignment.Center
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else {
            Text(
                text = initials,
                color = initialsColor,
                fontSize = initialsSp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun EditProfileScreen(
    initialUsername: String,
    initialEmail: String,
    userId: Long,
    profilePhotoPath: String?,
    profilePhotoNonce: Int,
    onBack: () -> Unit,
    onPhotoPicked: () -> Unit,
    onPhotoRemoved: () -> Unit,
    onUpdate: (username: String, email: String, password: String) -> Unit
) {
    val context = LocalContext.current
    var username by rememberSaveable { mutableStateOf(initialUsername) }
    var mail by rememberSaveable { mutableStateOf(initialEmail) }
    var pwd by rememberSaveable { mutableStateOf("") }
    var confirmPwd by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf("") }
    val scroll = rememberScrollState()

    val pickImage = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null && ProfilePhotoStore.saveFromUri(context, userId, uri)) {
            onPhotoPicked()
        } else if (uri != null) {
            error = "Could not save image. Try another photo."
        }
    }

    LaunchedEffect(initialUsername, initialEmail) {
        username = initialUsername
        mail = initialEmail
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(colors = listOf(Color(0xFF1A57B6), Color(0xFF022A4A))))
            .imePadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 20.dp)
                .verticalScroll(scroll)
        ) {
            ProfileSubScreenHeader(title = "Edit Profile", onBack = onBack)

            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                ProfileAvatarImage(
                    photoPath = profilePhotoPath,
                    loadNonce = profilePhotoNonce,
                    initials = username.firstOrNull()?.uppercase() ?: "U",
                    size = 118.dp,
                    borderWidth = 4.dp,
                    borderColor = Color.White,
                    fallbackBackground = Color(0xFFE8E8E8),
                    initialsColor = Color(0xFF9E9E9E),
                    initialsSp = 44.sp
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Change Picture",
                color = Color.White,
                fontSize = 16.sp,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .clickable {
                        error = ""
                        pickImage.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }
            )
            if (profilePhotoPath != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Remove picture",
                    color = Color(0xFFFFB4B4),
                    fontSize = 14.sp,
                    textDecoration = TextDecoration.Underline,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .clickable {
                            error = ""
                            onPhotoRemoved()
                        }
                )
            }

            Spacer(modifier = Modifier.height(28.dp))

            ProfileLabeledField(
                label = "Username",
                value = username,
                placeholder = "Full Name",
                icon = "\uD83D\uDC64",
                onValueChange = { username = it; error = "" },
                keyboardType = KeyboardType.Text
            )
            Spacer(modifier = Modifier.height(18.dp))
            ProfileLabeledField(
                label = "Email",
                value = mail,
                placeholder = "E-mail",
                icon = "\u2709",
                onValueChange = { mail = it; error = "" },
                keyboardType = KeyboardType.Email
            )
            Spacer(modifier = Modifier.height(18.dp))
            ProfileLabeledField(
                label = "Password",
                value = pwd,
                placeholder = "Password",
                icon = "\uD83D\uDD12",
                onValueChange = { pwd = it; error = "" },
                keyboardType = KeyboardType.Password,
                isPassword = true
            )
            Spacer(modifier = Modifier.height(18.dp))
            ProfileLabeledField(
                label = "Confirm Password",
                value = confirmPwd,
                placeholder = "Confirm Password",
                icon = "\uD83D\uDD12",
                onValueChange = { confirmPwd = it; error = "" },
                keyboardType = KeyboardType.Password,
                isPassword = true
            )

            if (error.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(error, color = Color(0xFFFFB4B4), fontSize = 14.sp)
            }

            Spacer(modifier = Modifier.height(28.dp))
            Button(
                onClick = {
                    when {
                        username.isBlank() || mail.isBlank() -> error = "Please fill username and email"
                        pwd.isNotBlank() && pwd != confirmPwd -> error = "Passwords do not match"
                        else -> onUpdate(username.trim(), mail.trim(), pwd)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF53DBFF))
            ) {
                Text("Update", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}

@Composable
private fun ProfileLabeledField(
    label: String,
    value: String,
    placeholder: String,
    icon: String,
    onValueChange: (String) -> Unit,
    keyboardType: KeyboardType,
    isPassword: Boolean = false
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(label, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            singleLine = true,
            placeholder = { Text(placeholder, color = Color(0xFF9D9D9D), fontSize = 17.sp) },
            leadingIcon = { Text(icon, fontSize = 18.sp, color = Color.Black) },
            visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            shape = RoundedCornerShape(12.dp),
            textStyle = TextStyle(fontSize = 17.sp, color = Color.Black),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = Color.White,
                unfocusedContainerColor = Color.White,
                focusedBorderColor = Color.Transparent,
                unfocusedBorderColor = Color.Transparent,
                cursorColor = Color(0xFF1FA8E8)
            )
        )
    }
}

@Composable
private fun AboutDeveloperScreen(
    profilePhotoPath: String?,
    profilePhotoNonce: Int,
    onBack: () -> Unit
) {
    val scroll = rememberScrollState()
    val slate600 = Color(0xFF475569)
    val slateTitle = Color(0xFF0F172A)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(colors = listOf(Color(0xFF1A57B6), Color(0xFF022A4A))))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(scroll)
                .padding(horizontal = 20.dp)
        ) {
            ProfileSubScreenHeader(title = "About Developer", onBack = onBack)

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = Color.White.copy(alpha = 0.12f)
            ) {
                Column(
                    modifier = Modifier.padding(vertical = 20.dp, horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    ProfileAvatarImage(
                        photoPath = profilePhotoPath,
                        loadNonce = profilePhotoNonce,
                        initials = "S",
                        size = 96.dp,
                        borderWidth = 3.dp,
                        borderColor = Color.White,
                        fallbackBackground = Color(0xFFE8E8E8),
                        initialsColor = Color(0xFF64748B),
                        initialsSp = 36.sp
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        "Sandavinna",
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Developer",
                        color = Color(0xFFE2E8F0),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "Remio · Product & engineering",
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 13.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = Color.White,
                tonalElevation = 2.dp
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    AboutSectionCaption("Contact")
                    Spacer(modifier = Modifier.height(10.dp))
                    AboutContactCard(
                        icon = "\u2709",
                        label = "Website",
                        value = "www.remio.com"
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    AboutContactCard(
                        icon = "\u260E",
                        label = "Phone",
                        value = "+94 768 723 722"
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    AboutContactCard(
                        icon = "\uD83D\uDCCD",
                        label = "Location",
                        value = "No: 360/B, Polgasowita, Piliyandala"
                    )

                    Spacer(modifier = Modifier.height(20.dp))
                    HorizontalDivider(color = Color(0xFFE2E8F0))
                    Spacer(modifier = Modifier.height(20.dp))

                    AboutSectionCaption("About us")
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFFF8FAFC),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0))
                    ) {
                        Text(
                            text = "Remio is a modern task management application designed to help users organize daily activities efficiently. With a clean and user-friendly interface, it enhances productivity and simplifies reminder management.",
                            style = TextStyle(
                                color = slateTitle,
                                fontSize = 15.sp,
                                lineHeight = 23.sp
                            ),
                            modifier = Modifier.padding(14.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(20.dp))
                    AboutSectionCaption("App information")
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Version", color = slate600, fontSize = 14.sp)
                        Text("1.0.0", color = slateTitle, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Designed by", color = slate600, fontSize = 14.sp)
                        Text("Remio Team", color = slateTitle, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }

                    Spacer(modifier = Modifier.height(18.dp))
                    Text(
                        text = "\u00A9 ${Calendar.getInstance().get(Calendar.YEAR)} Remio. All rights reserved.",
                        color = slate600,
                        fontSize = 12.sp,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
            Spacer(modifier = Modifier.height(28.dp))
        }
    }
}

@Composable
private fun AboutSectionCaption(text: String) {
    Text(
        text = text.uppercase(Locale.getDefault()),
        style = TextStyle(
            color = Color(0xFF64748B),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.1.sp
        )
    )
}

@Composable
private fun AboutContactCard(icon: String, label: String, value: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFFF1F5F9)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White),
                contentAlignment = Alignment.Center
            ) {
                Text(icon, fontSize = 18.sp, color = Color(0xFF0F172A))
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(label, color = Color(0xFF64748B), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Spacer(modifier = Modifier.height(2.dp))
                Text(value, color = Color(0xFF0F172A), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun SettingsMenuRow(
    leading: @Composable () -> Unit,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        leading()
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = label,
            color = Color.White,
            fontSize = 18.sp,
            modifier = Modifier.weight(1f)
        )
        Text("›", color = Color(0xFF53DBFF), fontSize = 26.sp)
    }
}

@Composable
private fun UserHeader(
    userName: String,
    userEmail: String,
    profilePhotoPath: String?,
    profilePhotoNonce: Int,
    onLogout: () -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        ProfileAvatarImage(
            photoPath = profilePhotoPath,
            loadNonce = profilePhotoNonce,
            initials = userName.firstOrNull()?.uppercase() ?: "U",
            size = 46.dp,
            borderWidth = 0.dp,
            borderColor = Color.White,
            fallbackBackground = Color(0xFFD46B76),
            initialsColor = Color.White,
            initialsSp = 24.sp
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(userName, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 24.sp)
            Text(userEmail, color = Color(0xFFC9D9EF), fontSize = 16.sp)
        }
        Text(
            text = "logout",
            color = Color(0xFF53DBFF),
            fontSize = 14.sp,
            modifier = Modifier.clickable(onClick = onLogout)
        )
    }
}

@Composable
private fun SearchBar(searchQuery: String, onSearchQueryChange: (String) -> Unit) {
    OutlinedTextField(
        value = searchQuery,
        onValueChange = onSearchQueryChange,
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text("Search by task title", color = Color(0xFF8AA2C6), fontSize = 17.sp) },
        singleLine = true,
        trailingIcon = { Text("⌕", color = Color(0xFF8AA2C6), fontSize = 18.sp) },
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = Color(0xFF123F7A),
            unfocusedContainerColor = Color(0xFF123F7A),
            focusedBorderColor = Color.Transparent,
            unfocusedBorderColor = Color.Transparent,
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White
        )
    )
}

@Composable
private fun SectionTitle(title: String) {
    Text(text = title, color = Color.White, fontSize = 38.sp, fontWeight = FontWeight.Medium)
}

@Composable
private fun EmptyTasksHint(text: String) {
    Text(text = text, color = Color(0xFFBDD1EC), fontSize = 16.sp)
}

@Composable
private fun TaskCard(
    task: TaskItem,
    onToggleCompleted: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFF4F4F4))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (task.completed) Icons.Outlined.CheckBox else Icons.Outlined.CheckBoxOutlineBlank,
                contentDescription = if (task.completed) "Mark task as incomplete" else "Mark task as completed",
                tint = if (task.completed) Color(0xFF16A34A) else Color(0xFF1FA8E8),
                modifier = Modifier
                    .size(24.dp)
                    .clickable(onClick = onToggleCompleted)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(task.title, color = Color(0xFF232323), fontSize = 23.sp, fontWeight = FontWeight.SemiBold)
                if (task.description.isNotBlank()) {
                    Text(task.description, color = Color(0xFF3A4555), fontSize = 14.sp)
                }
                Text(task.schedule, color = Color(0xFF5D6673), fontSize = 16.sp)
            }
            if (task.completed) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "Delete completed task",
                    tint = Color(0xFFD14343),
                    modifier = Modifier
                        .size(22.dp)
                        .clickable(onClick = onDelete)
                )
            } else {
                Text("›", color = Color(0xFF1FA8E8), fontSize = 38.sp)
            }
        }
    }
}

@Composable
private fun BottomBar(currentTab: HomeTab, onTabChange: (HomeTab) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 30.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        BottomItem(symbol = "⌂", selected = currentTab == HomeTab.Home) { onTabChange(HomeTab.Home) }
        BottomItem(symbol = "☰", selected = currentTab == HomeTab.Tasks) { onTabChange(HomeTab.Tasks) }
        BottomItem(symbol = "⚙", selected = currentTab == HomeTab.Settings) { onTabChange(HomeTab.Settings) }
    }
}

@Composable
private fun BottomItem(symbol: String, selected: Boolean, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Text(
            text = symbol,
            fontSize = 30.sp,
            color = if (selected) Color(0xFF53DBFF) else Color.White
        )
        Spacer(modifier = Modifier.height(2.dp))
        Box(
            modifier = Modifier
                .height(3.dp)
                .width(20.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(if (selected) Color(0xFF53DBFF) else Color.Transparent)
        )
    }
}

@Composable
// title, description, date, time — all passed up to Firestore
private fun AddTaskDialog(onDismiss: () -> Unit, onAdd: (String, String, String, String) -> Unit) {
    val context = LocalContext.current
    var title by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var dateText by rememberSaveable { mutableStateOf("") }
    var timeText by rememberSaveable { mutableStateOf("") }
    var errorText by rememberSaveable { mutableStateOf("") }
    val calendar = remember { Calendar.getInstance() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent),
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
            color = Color(0xFFF1F1F1),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 120.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 22.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    singleLine = true,
                    placeholder = { Text("task", color = Color(0xFFC9D2DF), fontSize = 17.sp) },
                    leadingIcon = { Text("☑", color = Color.White, fontSize = 18.sp) },
                    textStyle = TextStyle(fontSize = 20.sp, color = Color.White),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedPlaceholderColor = Color(0xFFC9D2DF),
                        unfocusedPlaceholderColor = Color(0xFFC9D2DF),
                        focusedBorderColor = Color(0xFF6AB8FF),
                        unfocusedBorderColor = Color(0xFF0B3153),
                        focusedContainerColor = Color(0xFF032B4C),
                        unfocusedContainerColor = Color(0xFF032B4C),
                        cursorColor = Color(0xFF8BD3FF)
                    )
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    placeholder = { Text("Description", color = Color(0xFFC9D2DF), fontSize = 17.sp) },
                    leadingIcon = { Text("☰", color = Color.White, fontSize = 20.sp) },
                    textStyle = TextStyle(fontSize = 18.sp, color = Color.White),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(165.dp),
                    shape = RoundedCornerShape(8.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedPlaceholderColor = Color(0xFFC9D2DF),
                        unfocusedPlaceholderColor = Color(0xFFC9D2DF),
                        focusedBorderColor = Color(0xFF6AB8FF),
                        unfocusedBorderColor = Color(0xFF0B3153),
                        focusedContainerColor = Color(0xFF032B4C),
                        unfocusedContainerColor = Color(0xFF032B4C),
                        cursorColor = Color(0xFF8BD3FF)
                    )
                )

                Spacer(modifier = Modifier.height(14.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF032B4C))
                            .border(1.dp, Color(0xFF0B3153), RoundedCornerShape(8.dp))
                            .clickable {
                                DatePickerDialog(
                                    context,
                                    { _, y, m, d ->
                                        calendar.set(y, m, d)
                                        val sdf = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
                                        dateText = sdf.format(calendar.time)
                                        errorText = ""
                                    },
                                    calendar.get(Calendar.YEAR),
                                    calendar.get(Calendar.MONTH),
                                    calendar.get(Calendar.DAY_OF_MONTH)
                                ).show()
                            },
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text(
                            text = if (dateText.isBlank()) "🗓  Date" else "🗓  $dateText",
                            color = if (dateText.isBlank()) Color(0xFFC9D2DF) else Color.White,
                            fontSize = 16.sp,
                            modifier = Modifier.padding(start = 12.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF032B4C))
                            .border(1.dp, Color(0xFF0B3153), RoundedCornerShape(8.dp))
                            .clickable {
                                TimePickerDialog(
                                    context,
                                    { _, h, min ->
                                        val hour12 = if (h % 12 == 0) 12 else h % 12
                                        val amPm = if (h >= 12) "PM" else "AM"
                                        timeText = String.format(Locale.getDefault(), "%d:%02d %s", hour12, min, amPm)
                                        errorText = ""
                                    },
                                    calendar.get(Calendar.HOUR_OF_DAY),
                                    calendar.get(Calendar.MINUTE),
                                    false
                                ).show()
                            },
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text(
                            text = if (timeText.isBlank()) "⏰  Time" else "⏰  $timeText",
                            color = if (timeText.isBlank()) Color(0xFFC9D2DF) else Color.White,
                            fontSize = 16.sp,
                            modifier = Modifier.padding(start = 12.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        border = androidx.compose.foundation.BorderStroke(2.dp, Color(0xFF1FA8E8))
                    ) {
                        Text("cancel", color = Color(0xFF032B4C), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    }

                    Button(
                        onClick = {
                            if (title.isBlank()) {
                                errorText = "Please enter task title"
                            } else if (dateText.isBlank() || timeText.isBlank()) {
                                errorText = "Please select both date and time"
                            } else {
                                errorText = ""
                                // Pass title, description, date, and time separately.
                                // FirestoreTaskRepository stores them as individual fields.
                                onAdd(title.trim(), description.trim(), dateText, timeText)
                            }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1FA8E8))
                    ) {
                        Text("create", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                if (errorText.isNotBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(text = errorText, color = Color(0xFFB94343), fontSize = 14.sp)
                }

            }
        }
    }
}

@Composable
private fun PlaceholderScreen(title: String, onBack: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF032D50)),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text = "$title screen (next step)", color = Color.White, fontSize = 26.sp)
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = "Back to sign in",
                color = Color(0xFF4FC3FF),
                fontSize = 24.sp,
                modifier = Modifier.clickable(onClick = onBack)
            )
        }
    }
}

private enum class AppScreen {
    Splash,
    SignIn,
    SignUp,
    ForgotPasswordPlaceholder,
    Home,
    Settings,
    EditProfile,
    AboutDeveloper
}

private enum class HomeTab {
    Home,
    Tasks,
    Settings
}

private data class TaskItem(
    val id: String,
    val title: String,
    val description: String,  // new – from Firestore
    val schedule: String,     // "date | time" display string
    val completed: Boolean
)
