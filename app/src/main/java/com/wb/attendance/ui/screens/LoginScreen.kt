package com.wb.attendance.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import android.content.Intent
import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wb.attendance.R
import com.wb.attendance.data.model.UserProfile
import com.wb.attendance.data.repository.AttendanceRepository
import com.wb.attendance.data.repository.LoginOutcome
import com.wb.attendance.security.DeviceBindingManager
import com.wb.attendance.ui.components.MunicipalityWatermarkBackground
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LoginScreen(
    repository: AttendanceRepository,
    deviceBindingManager: DeviceBindingManager,
    onAuthenticated: (UserProfile) -> Unit,
    onOpenRegister: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val focusManager = LocalFocusManager.current
    val density = LocalDensity.current

    val emailBringIntoView = remember { BringIntoViewRequester() }
    val passwordBringIntoView = remember { BringIntoViewRequester() }
    val signInBringIntoView = remember { BringIntoViewRequester() }

    val isKeyboardOpen = WindowInsets.ime.getBottom(density) > 0

    val remembered = remember { deviceBindingManager.loadRememberedCredentials() }
    var email by remember { mutableStateOf(remembered.second) }
    var password by remember { mutableStateOf(remembered.third) }
    var passwordVisible by remember { mutableStateOf(false) }
    var rememberMe by remember { mutableStateOf(remembered.first) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var deviceLockMessage by remember { mutableStateOf<String?>(null) }

    val deviceModel = remember { deviceBindingManager.getDeviceModel() }
    val fingerprintPrefix = remember { deviceBindingManager.getDeviceFingerprint().take(12) }

    fun performLogin() {
        focusManager.clearFocus()
        if (email.isBlank() || password.isBlank()) {
            errorMessage = "Enter both email and password."
            return
        }
        scope.launch {
            isLoading = true
            errorMessage = null
            when (val outcome = repository.loginAndVerifyDevice(email, password)) {
                is LoginOutcome.Success -> {
                    if (rememberMe) {
                        deviceBindingManager.saveRememberedCredentials(email, password)
                    } else {
                        deviceBindingManager.clearRememberedCredentials()
                    }
                    onAuthenticated(outcome.profile)
                }
                is LoginOutcome.DeviceLockedOut -> deviceLockMessage = outcome.message
                is LoginOutcome.Error -> errorMessage = outcome.message
            }
            isLoading = false
        }
    }

    // Automatically scroll fields up whenever keyboard animates open
    LaunchedEffect(isKeyboardOpen) {
        if (isKeyboardOpen) {
            delay(180)
            signInBringIntoView.bringIntoView()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        MunicipalityWatermarkBackground(modifier = Modifier.padding(padding)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(scrollState)
                .padding(horizontal = 24.dp, vertical = if (isKeyboardOpen) 12.dp else 24.dp),
            verticalArrangement = if (isKeyboardOpen) Arrangement.Top else Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_mal_municipality_logo),
                contentDescription = "Mal Municipality Crest",
                modifier = Modifier.size(if (isKeyboardOpen) 54.dp else 92.dp)
            )
            Spacer(modifier = Modifier.height(if (isKeyboardOpen) 6.dp else 12.dp))
            Text(
                text = "Staff Attendance, Mal Municipality",
                style = if (isKeyboardOpen) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                textAlign = TextAlign.Center
            )
            if (!isKeyboardOpen) {
                Text(
                    text = "Office of the Mal Municipality, Mal, Jalpaiguri",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "মাল পৌরসভা - ১৯৮৯",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )

                Spacer(modifier = Modifier.height(20.dp))

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "Hardware Device Identity",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Device: $deviceModel",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = "Binding ID: $fingerprintPrefix...",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(if (isKeyboardOpen) 14.dp else 20.dp))

            OutlinedTextField(
                value = email,
                onValueChange = { email = it; errorMessage = null },
                label = { Text("Official Email") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Next
                ),
                keyboardActions = KeyboardActions(
                    onNext = { focusManager.moveFocus(FocusDirection.Down) }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .bringIntoViewRequester(emailBringIntoView)
                    .onFocusEvent { state ->
                        if (state.isFocused) {
                            scope.launch {
                                delay(220)
                                emailBringIntoView.bringIntoView()
                            }
                        }
                    }
            )
            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = password,
                onValueChange = { password = it; errorMessage = null },
                label = { Text("Password") },
                singleLine = true,
                visualTransformation = if (passwordVisible) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                trailingIcon = {
                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                        Icon(
                            imageVector = if (passwordVisible) {
                                Icons.Default.VisibilityOff
                            } else {
                                Icons.Default.Visibility
                            },
                            contentDescription = if (passwordVisible) "Hide password" else "Show password"
                        )
                    }
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(
                    onDone = { performLogin() }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .bringIntoViewRequester(passwordBringIntoView)
                    .onFocusEvent { state ->
                        if (state.isFocused) {
                            scope.launch {
                                delay(220)
                                passwordBringIntoView.bringIntoView()
                            }
                        }
                    }
            )

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = rememberMe,
                    onCheckedChange = { checked ->
                        rememberMe = checked
                        if (!checked) {
                            deviceBindingManager.clearRememberedCredentials()
                        }
                    }
                )
                Text(
                    text = "Remember me (save Email & Password)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (errorMessage != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = errorMessage!!,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Button(
                onClick = { performLogin() },
                enabled = !isLoading,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .bringIntoViewRequester(signInBringIntoView)
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                } else {
                    Text("Sign In & Verify Device")
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedButton(
                onClick = onOpenRegister,
                enabled = !isLoading,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text("Register as New Employee")
            }

            Spacer(modifier = Modifier.height(6.dp))

            TextButton(
                enabled = !isLoading,
                onClick = {
                    if (email.isBlank()) {
                        errorMessage = "Enter your Official Email first to receive a password link."
                        return@TextButton
                    }
                    scope.launch {
                        isLoading = true
                        val res = repository.sendPasswordResetEmail(email)
                        errorMessage = if (res.isSuccess) {
                            "Password setup/reset email sent to ${email.trim()}."
                        } else {
                            res.exceptionOrNull()?.localizedMessage ?: "Failed to send reset email."
                        }
                        isLoading = false
                    }
                }
            ) {
                Text("Forgot / Set Password via Email")
            }

            Spacer(modifier = Modifier.height(6.dp))

            TextButton(
                enabled = !isLoading,
                onClick = {
                    scope.launch {
                        isLoading = true
                        val latest = repository.getLatestAppReleaseUrl()
                        isLoading = false
                        if (latest != null) {
                            errorMessage = "Opening latest app APK (v${latest.first})..."
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(latest.second))
                            context.startActivity(intent)
                        } else {
                            errorMessage = "No APK update is published yet. Ask your Executive Officer to upload one from the desktop console."
                        }
                    }
                }
            ) {
                Icon(
                    imageVector = Icons.Default.Download,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.size(6.dp))
                Text("Download Latest App (.apk)")
            }

            if (isKeyboardOpen) {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
        }
    }

    if (deviceLockMessage != null) {
        AlertDialog(
            onDismissRequest = { deviceLockMessage = null },
            icon = {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = "Locked",
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text("Access Blocked") },
            text = { Text(deviceLockMessage!!) },
            confirmButton = {
                TextButton(onClick = { deviceLockMessage = null }) {
                    Text("OK")
                }
            }
        )
    }
}
