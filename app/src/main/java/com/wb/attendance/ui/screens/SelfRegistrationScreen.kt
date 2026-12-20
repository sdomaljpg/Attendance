package com.wb.attendance.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusEvent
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
import com.wb.attendance.security.DeviceBindingManager
import com.wb.attendance.ui.components.MunicipalityWatermarkBackground
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Employee self-registration screen with the same official fields used by the
 * Executive Officer, IME keyboard auto-lift, live ML Kit photo enrollment,
 * and automatic hardware device binding.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun SelfRegistrationScreen(
    repository: AttendanceRepository,
    deviceBindingManager: DeviceBindingManager,
    onRegistered: (UserProfile, String, String) -> Unit,
    onBackToLogin: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    var fullName by remember { mutableStateOf("") }
    var employeeCode by remember { mutableStateOf("") }
    var department by remember { mutableStateOf("") }
    var designation by remember { mutableStateOf("") }
    var mobileNumber by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }

    var showFaceSheet by remember { mutableStateOf(false) }
    var isSubmitting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val deviceModel = remember { deviceBindingManager.getDeviceModel() }
    val fingerprintPrefix = remember { deviceBindingManager.getDeviceFingerprint().take(12) }

    val submitBringIntoView = remember { BringIntoViewRequester() }

    fun validateStepOne(): String? {
        if (fullName.isBlank()) return "Enter your Full Name."
        if (employeeCode.isBlank()) return "Enter your Employee Code."
        if (email.isBlank() || !email.contains("@")) return "Enter a valid Official Email."
        if (password.length < 6) return "Password must be at least 6 characters."
        if (password != confirmPassword) return "Passwords do not match."
        return null
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Employee Self-Registration") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                navigationIcon = {
                    IconButton(onClick = onBackToLogin, enabled = !isSubmitting) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to Login"
                        )
                    }
                }
            )
        }
    ) { padding ->
        MunicipalityWatermarkBackground(modifier = Modifier.padding(padding)) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding()
                    .verticalScroll(scrollState)
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_mal_municipality_logo),
                    contentDescription = "Mal Municipality Crest",
                    modifier = Modifier.size(64.dp)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Register Your Staff Account",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "Step 1 of 2: Enter official details. Step 2 captures your live face photo and binds this phone.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(12.dp))

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "This Phone Will Be Bound",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = "$deviceModel · ID: $fingerprintPrefix...",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                @Composable
                fun ScrollAwareField(
                    value: String,
                    onValueChange: (String) -> Unit,
                    label: String,
                    keyboardType: KeyboardType = KeyboardType.Text,
                    imeAction: ImeAction = ImeAction.Next,
                    isPassword: Boolean = false
                ) {
                    val requester = remember { BringIntoViewRequester() }
                    var passwordVisible by remember { mutableStateOf(false) }
                    OutlinedTextField(
                        value = value,
                        onValueChange = {
                            onValueChange(it)
                            errorMessage = null
                        },
                        label = { Text(label) },
                        singleLine = true,
                        visualTransformation = if (isPassword && !passwordVisible) {
                            PasswordVisualTransformation()
                        } else {
                            VisualTransformation.None
                        },
                        trailingIcon = if (isPassword) {
                            {
                                IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                    Icon(
                                        imageVector = if (passwordVisible) {
                                            Icons.Default.VisibilityOff
                                        } else {
                                            Icons.Default.Visibility
                                        },
                                        contentDescription = if (passwordVisible) {
                                            "Hide password"
                                        } else {
                                            "Show password"
                                        }
                                    )
                                }
                            }
                        } else {
                            null
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = keyboardType,
                            imeAction = imeAction
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .bringIntoViewRequester(requester)
                            .onFocusEvent { state ->
                                if (state.isFocused) {
                                    scope.launch {
                                        delay(220)
                                        requester.bringIntoView()
                                    }
                                }
                            }
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ScrollAwareField(
                        value = fullName,
                        onValueChange = { fullName = it },
                        label = "Full Name *"
                    )
                    ScrollAwareField(
                        value = employeeCode,
                        onValueChange = { employeeCode = it.uppercase() },
                        label = "Employee Code *"
                    )
                    ScrollAwareField(
                        value = department,
                        onValueChange = { department = it },
                        label = "Department (e.g. General Administration)"
                    )
                    ScrollAwareField(
                        value = designation,
                        onValueChange = { designation = it },
                        label = "Designation (e.g. Assistant)"
                    )
                    ScrollAwareField(
                        value = mobileNumber,
                        onValueChange = { mobileNumber = it.filter { ch -> ch.isDigit() || ch == '+' || ch == '-' || ch == ' ' }.take(20) },
                        label = "Mobile No. (10-digit)",
                        keyboardType = KeyboardType.Phone
                    )
                    ScrollAwareField(
                        value = email,
                        onValueChange = { email = it },
                        label = "Official Email *",
                        keyboardType = KeyboardType.Email
                    )
                    ScrollAwareField(
                        value = password,
                        onValueChange = { password = it },
                        label = "Password (min 6 chars) *",
                        keyboardType = KeyboardType.Password,
                        isPassword = true
                    )
                    ScrollAwareField(
                        value = confirmPassword,
                        onValueChange = { confirmPassword = it },
                        label = "Confirm Password *",
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                        isPassword = true
                    )
                }

                if (errorMessage != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = errorMessage!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                Button(
                    enabled = !isSubmitting,
                    onClick = {
                        val validationError = validateStepOne()
                        if (validationError != null) {
                            errorMessage = validationError
                        } else {
                            showFaceSheet = true
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .bringIntoViewRequester(submitBringIntoView)
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text("Next: Capture Live Photo & Register")
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                TextButton(enabled = !isSubmitting, onClick = onBackToLogin) {
                    Text("Already registered? Back to Sign In")
                }

                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }

    if (showFaceSheet) {
        val faceSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showFaceSheet = false },
            sheetState = faceSheetState
        ) {
            FaceVerificationSheet(
                title = "Live Registration Photo: ${fullName.trim()}",
                enrolledVectorCsv = null,
                enrollmentMode = true,
                onVerified = { _, vectorCsv ->
                    showFaceSheet = false
                    scope.launch {
                        isSubmitting = true
                        errorMessage = null
                        val result = repository.selfRegisterEmployee(
                            fullName = fullName.trim(),
                            employeeCode = employeeCode.trim().uppercase(),
                            department = department.trim().ifBlank { "General Administration" },
                            designation = designation.trim().ifBlank { "Assistant" },
                            email = email.trim(),
                            password = password,
                            faceVector = vectorCsv,
                            mobileNumber = mobileNumber.trim()
                        )
                        isSubmitting = false
                        if (result.isSuccess) {
                            onRegistered(result.getOrThrow(), email.trim(), password)
                        } else {
                            val rawMsg = result.exceptionOrNull()?.localizedMessage.orEmpty()
                            errorMessage = if (rawMsg.contains("PERMISSION_DENIED", ignoreCase = true) ||
                                rawMsg.contains("Missing or insufficient permissions", ignoreCase = true)
                            ) {
                                "Self-registration is paused while the app is locked by the Administrator (sdomaljpg@gmail.com)."
                            } else {
                                rawMsg.ifBlank {
                                    "Registration failed. Please check your details and try again."
                                }
                            }
                        }
                    }
                },
                onCancel = { showFaceSheet = false }
            )
        }
    }
}
