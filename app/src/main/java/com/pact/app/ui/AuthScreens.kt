package com.pact.app.ui

import android.app.Activity
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pact.app.R
import com.pact.app.auth.AuthManager
import com.pact.app.auth.GoogleSignInHelper
import com.pact.app.data.PactPrefs
import kotlinx.coroutines.launch

@Composable
fun PactLogo(size: Dp) {
    Image(painter = painterResource(R.drawable.pact_icon_foreground), contentDescription = "PACT logo", modifier = Modifier.size(size))
}

private enum class AuthScreen { Welcome, CreateChoice, SignIn, Register, Forgot }

/** Account screens. [onFinished] is called when the user signs in OR chooses to continue without an account. */
@Composable
fun AuthFlow(onFinished: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { PactPrefs.get(ctx) }
    val scope = rememberCoroutineScope()
    var screen by remember { mutableStateOf(AuthScreen.Welcome) }
    var busy by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }

    fun say(msg: String) { scope.launch { snackbar.showSnackbar(msg) } }

    fun google() {
        val activity = ctx as? Activity ?: return
        if (busy) return
        busy = true
        scope.launch {
            val t = GoogleSignInHelper.getIdToken(activity)
            val r = t.fold({ AuthManager.signInWithGoogleIdToken(ctx, it) }, { Result.failure(it) })
            busy = false
            r.fold({ onFinished() }, { say(it.message ?: "Google sign-in failed.") })
        }
    }

    fun skip() { prefs.accountSkipped = true; onFinished() }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }, containerColor = PactColors.Navy) { pad ->
        PactBackground {
            Box(Modifier.padding(pad).fillMaxSize()) {
                when (screen) {
                    AuthScreen.Welcome -> Welcome(
                        onCreate = { screen = AuthScreen.CreateChoice }, onSignIn = { screen = AuthScreen.SignIn },
                        onGoogle = { google() }, onEmail = { screen = AuthScreen.Register }, onSkip = { skip() })
                    AuthScreen.CreateChoice -> CreateChoice(
                        onBack = { screen = AuthScreen.Welcome }, onGoogle = { google() }, onEmail = { screen = AuthScreen.Register })
                    AuthScreen.SignIn -> SignInScreen(
                        busy = busy, onBack = { screen = AuthScreen.Welcome }, onGoogle = { google() },
                        onForgot = { screen = AuthScreen.Forgot }, onCreate = { screen = AuthScreen.CreateChoice },
                        onSubmit = { e, p ->
                            busy = true
                            scope.launch {
                                val r = AuthManager.signIn(ctx, e, p); busy = false
                                r.fold({ onFinished() }, { say(it.message ?: "Sign-in failed.") })
                            }
                        })
                    AuthScreen.Register -> RegisterScreen(
                        busy = busy, onBack = { screen = AuthScreen.CreateChoice },
                        onSubmit = { e, p, c ->
                            if (p != c) say("Passwords do not match.")
                            else {
                                busy = true
                                scope.launch {
                                    val r = AuthManager.register(ctx, e, p); busy = false
                                    r.fold({ onFinished() }, { say(it.message ?: "Could not create the account.") })
                                }
                            }
                        })
                    AuthScreen.Forgot -> ForgotScreen(
                        busy = busy, onBack = { screen = AuthScreen.SignIn },
                        onSubmit = { e ->
                            busy = true
                            scope.launch {
                                val r = AuthManager.sendPasswordReset(e); busy = false
                                r.fold({ say(it); screen = AuthScreen.SignIn }, { say(it.message ?: "Could not send the reset email.") })
                            }
                        })
                }
            }
        }
    }
}

@Composable
private fun Welcome(onCreate: () -> Unit, onSignIn: () -> Unit, onGoogle: () -> Unit, onEmail: () -> Unit, onSkip: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Spacer(Modifier.height(24.dp))
        PactLogo(150.dp)
        Text("PACT", color = PactColors.White, fontSize = 42.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 5.sp)
        Spacer(Modifier.height(8.dp))
        Text("Keep me true to my word.", color = PactColors.White, fontSize = 17.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(10.dp))
        Text("Discipline  •  Focus  •  Self-control", color = PactColors.Muted, fontSize = 13.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(40.dp))
        PrimaryButton("Create Account", onClick = onCreate)
        Spacer(Modifier.height(12.dp))
        OutlineButton("Continue with Google", onClick = onGoogle)
        Spacer(Modifier.height(12.dp))
        OutlineButton("Continue with Email", onClick = onEmail)
        Spacer(Modifier.height(20.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Already have an account? ", color = PactColors.Muted, fontSize = 13.sp)
            TextButton(onClick = onSignIn, contentPadding = PaddingValues(0.dp)) {
                Text("Sign in", color = PactColors.Cyan, fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.height(6.dp))
        TextButton(onClick = onSkip) { Text("Continue without an account", color = PactColors.Silver) }
        Text(
            "You do not need an account. All blocking works on your phone, offline. An account only adds optional cloud backup.",
            color = PactColors.Muted, fontSize = 12.sp, textAlign = TextAlign.Center, lineHeight = 18.sp
        )
        Spacer(Modifier.height(28.dp))
    }
}

@Composable
private fun CreateChoice(onBack: () -> Unit, onGoogle: () -> Unit, onEmail: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        ScreenHeader("Create Account", onBack)
        Spacer(Modifier.height(48.dp))
        Text("Join PACT", color = PactColors.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Text("Join PACT and take control of your focus.", color = PactColors.Muted, textAlign = TextAlign.Center, fontSize = 15.sp)
        Spacer(Modifier.height(40.dp))
        OutlineButton("Continue with Google", onClick = onGoogle)
        Spacer(Modifier.height(16.dp))
        Text("OR", color = PactColors.Muted, fontSize = 12.sp)
        Spacer(Modifier.height(16.dp))
        PrimaryButton("Create with Email", onClick = onEmail)
        Spacer(Modifier.weight(1f))
        Text(
            "Your focus plan and blocking rules stay on your device. Account sync is optional.",
            color = PactColors.Muted, textAlign = TextAlign.Center, fontSize = 12.sp, lineHeight = 18.sp
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SignInScreen(
    busy: Boolean, onBack: () -> Unit, onGoogle: () -> Unit, onForgot: () -> Unit, onCreate: () -> Unit,
    onSubmit: (String, String) -> Unit
) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        ScreenHeader("Sign In", onBack)
        Spacer(Modifier.height(28.dp))
        Text("Welcome Back", color = PactColors.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text("Continue your focus journey with PACT.", color = PactColors.Muted, textAlign = TextAlign.Center)
        Spacer(Modifier.height(30.dp))
        OutlinedTextField(
            value = email, onValueChange = { email = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("Email address") }, leadingIcon = { Icon(Icons.Default.Email, contentDescription = null) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), colors = fieldColors()
        )
        Spacer(Modifier.height(14.dp))
        OutlinedTextField(
            value = password, onValueChange = { password = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("Password") }, leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
            trailingIcon = {
                IconButton(onClick = { show = !show }) {
                    Icon(if (show) Icons.Default.VisibilityOff else Icons.Default.Visibility, contentDescription = "Show or hide password")
                }
            },
            visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), colors = fieldColors()
        )
        TextButton(onClick = onForgot, modifier = Modifier.align(Alignment.End)) { Text("Forgot password?", color = PactColors.Cyan) }
        Spacer(Modifier.height(8.dp))
        PrimaryButton(if (busy) "Signing in..." else "Sign In", enabled = !busy) { onSubmit(email, password) }
        Spacer(Modifier.height(16.dp))
        Text("OR", color = PactColors.Muted, fontSize = 12.sp)
        Spacer(Modifier.height(16.dp))
        OutlineButton("Continue with Google", enabled = !busy, onClick = onGoogle)
        Spacer(Modifier.height(20.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Don't have an account? ", color = PactColors.Muted, fontSize = 13.sp)
            TextButton(onClick = onCreate, contentPadding = PaddingValues(0.dp)) { Text("Create account", color = PactColors.Cyan) }
        }
    }
}

@Composable
private fun RegisterScreen(busy: Boolean, onBack: () -> Unit, onSubmit: (String, String, String) -> Unit) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        ScreenHeader("Create Account", onBack)
        Spacer(Modifier.height(24.dp))
        Text("Join PACT", color = PactColors.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text("Create your account with email.", color = PactColors.Muted)
        Spacer(Modifier.height(20.dp))
        if (!AuthManager.cloudConfigured) {
            InfoNote(
                "Cloud accounts are not set up in this build, so this creates an OFFLINE account stored only on this phone " +
                    "(no sync, no password-reset email). Blocking works either way.", Level.WARN
            )
            Spacer(Modifier.height(14.dp))
        }
        OutlinedTextField(
            value = email, onValueChange = { email = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Email address") },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), colors = fieldColors()
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = password, onValueChange = { password = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Password (6+ characters)") },
            singleLine = true, visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = { TextButton(onClick = { show = !show }) { Text(if (show) "Hide" else "Show") } },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), colors = fieldColors()
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = confirm, onValueChange = { confirm = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Confirm password") },
            singleLine = true, visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), colors = fieldColors()
        )
        Spacer(Modifier.height(24.dp))
        PrimaryButton(if (busy) "Creating..." else "Create Account", enabled = !busy) { onSubmit(email, password, confirm) }
    }
}

@Composable
private fun ForgotScreen(busy: Boolean, onBack: () -> Unit, onSubmit: (String) -> Unit) {
    var email by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        ScreenHeader("Reset Password", onBack)
        Spacer(Modifier.height(32.dp))
        Text("Forgot your password?", color = PactColors.White, fontSize = 26.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(10.dp))
        Text("Enter your email and we will send you a reset link.", color = PactColors.Muted, textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        if (!AuthManager.cloudConfigured) {
            InfoNote("Password-reset emails need the optional cloud account service, which is not set up in this build. Offline accounts cannot be reset by email.", Level.WARN)
            Spacer(Modifier.height(14.dp))
        }
        OutlinedTextField(
            value = email, onValueChange = { email = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Email address") },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), colors = fieldColors()
        )
        Spacer(Modifier.height(20.dp))
        PrimaryButton(if (busy) "Sending..." else "Send reset link", enabled = !busy) { onSubmit(email) }
    }
}
