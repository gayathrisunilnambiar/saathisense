package com.saathisense.app.auth

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import com.google.zxing.common.BitMatrix
import com.saathisense.app.R
import com.saathisense.app.core.theme.*
import com.saathisense.app.core.ui.*

private val LANGUAGES  = listOf("Kannada", "Tamil", "Hindi", "Telugu", "English")
private val INTERESTS  = listOf("Chess", "Morning walks", "Bhajans", "Gardening", "Cooking", "Reading", "TV/Movies", "Other")
private val MOBILITIES = listOf("Mobile", "Needs support", "Limited mobility")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingScreen(
    onFamilyOnboarded: () -> Unit,
    onGoToElderJoin: () -> Unit,
    viewModel: OnboardingViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    var currentStep by remember { mutableIntStateOf(1) }

    LaunchedEffect(uiState) {
        when (uiState) {
            is OnboardingUiState.Step2 -> currentStep = 2
            is OnboardingUiState.Step3 -> currentStep = 3
            is OnboardingUiState.Done  -> onFamilyOnboarded()
            else -> {}
        }
    }

    when (currentStep) {
        1 -> Step1Splash(
            isLoading = uiState is OnboardingUiState.Loading,
            error = (uiState as? OnboardingUiState.Error)?.message,
            onGoToElderJoin = onGoToElderJoin,
            onCreate = { email, password -> viewModel.createFamilyAccount(email, password) }
        )
        2 -> {
            val familyUid = (uiState as? OnboardingUiState.Step2)?.familyUid ?: ""
            Step2ElderProfile(
                isLoading = uiState is OnboardingUiState.Loading,
                error = (uiState as? OnboardingUiState.Error)?.message,
                onContinue = { profile -> viewModel.registerElderAndGenerateCode(familyUid, profile) }
            )
        }
        3 -> {
            val s = uiState as? OnboardingUiState.Step3
            Step3QrCode(
                joinCode = s?.joinCode ?: "",
                elderName = s?.elderName ?: "",
                onDone = { viewModel.completeOnboarding() }
            )
        }
    }
}

// ── Step 1: Dark green splash + bottom sheet ──────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Step1Splash(
    isLoading: Boolean,
    error: String?,
    onGoToElderJoin: () -> Unit,
    onCreate: (String, String) -> Unit
) {
    var showSheet by remember { mutableStateOf(false) }
    var email    by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkGreen)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.weight(0.12f))

            // Illustration
            Icon(
                painter = painterResource(R.drawable.ic_elder_family),
                contentDescription = null,
                tint = Color.Unspecified,
                modifier = Modifier
                    .size(220.dp)
                    .padding(bottom = 32.dp)
            )

            Spacer(Modifier.weight(0.05f))

            Text(
                text = "Everyone starts from\ntheir own baseline",
                style = MaterialTheme.typography.displayMedium.copy(
                    color = Color.White, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center
                ),
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(16.dp))

            Text(
                text = "What matters is progress",
                style = MaterialTheme.typography.bodyLarge.copy(
                    color = MintGreen, textAlign = TextAlign.Center
                ),
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.weight(1f))

            SaathiPrimaryButton(
                label = "Get Started →",
                onClick = { showSheet = true },
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(16.dp))

            TextButton(onClick = onGoToElderJoin) {
                Text(
                    "I'm the elderly person — join with a code",
                    color = SageGreen,
                    fontSize = 16.sp,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(Modifier.height(24.dp))
        }
    }

    if (showSheet) {
        ModalBottomSheet(
            onDismissRequest = { if (!isLoading) showSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Color.White
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "Create your account",
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.padding(bottom = 4.dp)
                )

                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Email") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = DarkGreen,
                        focusedLabelColor = DarkGreen
                    )
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = DarkGreen,
                        focusedLabelColor = DarkGreen
                    )
                )

                error?.let {
                    Text(it, color = RedAlert, style = MaterialTheme.typography.bodyMedium)
                }

                SaathiPrimaryButton(
                    label = if (isLoading) "Creating account…" else "Continue",
                    onClick = { onCreate(email, password) },
                    enabled = !isLoading && email.isNotBlank() && password.length >= 6,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

// ── Step 2: Mint background + white card form ─────────────────────────────────

@Composable
private fun Step2ElderProfile(
    isLoading: Boolean,
    error: String?,
    onContinue: (ElderProfile) -> Unit
) {
    var name                by remember { mutableStateOf("") }
    var age                 by remember { mutableStateOf("") }
    var phone               by remember { mutableStateOf("") }
    var neighbourhood       by remember { mutableStateOf("") }
    var selectedLanguages   by remember { mutableStateOf(setOf<String>()) }
    var selectedInterests   by remember { mutableStateOf(setOf<String>()) }
    var mobilityLevel       by remember { mutableStateOf("Mobile") }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BackgroundMint)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            // Progress bar
            Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 24.dp)) {
                Text(
                    "Step 2 of 3",
                    style = MaterialTheme.typography.labelMedium
                )
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { 2f / 3f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp),
                    color = DarkGreen,
                    trackColor = SageGreen.copy(alpha = 0.3f),
                )
                Spacer(Modifier.height(16.dp))
                Text("About your elder", style = MaterialTheme.typography.headlineLarge)
            }

            // White form card
            SaathiCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    FormSectionHeader("Basic details")

                    SaathiTextField(value = name, onValueChange = { name = it }, label = "Elder's name")
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SaathiTextField(value = age, onValueChange = { age = it.filter(Char::isDigit) },
                            label = "Age", keyboardType = KeyboardType.Number, modifier = Modifier.weight(1f))
                        SaathiTextField(value = phone, onValueChange = { phone = it },
                            label = "Phone (WhatsApp)", keyboardType = KeyboardType.Phone, modifier = Modifier.weight(1f))
                    }
                    SaathiTextField(value = neighbourhood, onValueChange = { neighbourhood = it }, label = "Neighbourhood")

                    FormSectionHeader("Languages spoken")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        LANGUAGES.forEach { lang ->
                            SelectableChip(label = lang, selected = lang in selectedLanguages) {
                                selectedLanguages = if (lang in selectedLanguages) selectedLanguages - lang else selectedLanguages + lang
                            }
                        }
                    }

                    FormSectionHeader("Interests")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        INTERESTS.forEach { interest ->
                            SelectableChip(label = interest, selected = interest in selectedInterests) {
                                selectedInterests = if (interest in selectedInterests) selectedInterests - interest else selectedInterests + interest
                            }
                        }
                    }

                    FormSectionHeader("Mobility")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MOBILITIES.forEach { level ->
                            SelectableChip(label = level, selected = mobilityLevel == level) { mobilityLevel = level }
                        }
                    }

                    error?.let {
                        Text(it, color = RedAlert, style = MaterialTheme.typography.bodyMedium)
                    }

                    SaathiPrimaryButton(
                        label = if (isLoading) "Saving…" else "Continue →",
                        onClick = {
                            onContinue(ElderProfile(
                                name = name,
                                age = age.toIntOrNull() ?: 0,
                                languages = selectedLanguages.toList(),
                                neighbourhood = neighbourhood,
                                interests = selectedInterests.toList(),
                                mobilityLevel = mobilityLevel,
                                phone = phone
                            ))
                        },
                        enabled = !isLoading && name.isNotBlank() && age.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Spacer(Modifier.height(32.dp))
        }
    }
}

// ── Step 3: White QR screen ───────────────────────────────────────────────────

@Composable
private fun Step3QrCode(
    joinCode: String,
    elderName: String,
    onDone: () -> Unit
) {
    val qrBitmap = remember(joinCode) { generateQrBitmap(joinCode) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp)
                .padding(top = 56.dp, bottom = 32.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Text(
                "Set up $elderName's phone",
                style = MaterialTheme.typography.headlineLarge,
                textAlign = TextAlign.Center
            )

            // Numbered instruction steps
            StepInstruction(1, "Install SaathiSense on $elderName's phone")
            StepInstruction(2, "Open the app and tap 'I'm the elderly person'")
            StepInstruction(3, "Enter the code below or scan the QR")

            // Large code display
            SaathiCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("Join code", style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = joinCode.chunked(3).joinToString(" "),
                        style = MaterialTheme.typography.displayMedium.copy(
                            letterSpacing = 8.sp, color = DarkGreen
                        ),
                        textAlign = TextAlign.Center
                    )
                }
            }

            qrBitmap?.let { bmp ->
                Box(
                    modifier = Modifier
                        .size(200.dp)
                        .border(2.dp, MintGreen, RoundedCornerShape(12.dp))
                        .padding(8.dp)
                ) {
                    val qrPainter = remember(bmp) {
                        androidx.compose.ui.graphics.painter.BitmapPainter(bmp.asImageBitmap())
                    }
                    Icon(
                        painter = qrPainter,
                        contentDescription = "QR code",
                        tint = Color.Unspecified,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Text(
                    "Or scan this QR code",
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(Modifier.weight(1f))

            SaathiSecondaryButton(
                label = "Done — I'll set up their phone now",
                onClick = onDone,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

// ── Shared small composables used within this screen ─────────────────────────

@Composable
private fun FormSectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium.copy(
            fontWeight = FontWeight.Bold, color = DarkGreen, fontSize = 18.sp
        )
    )
}

@Composable
private fun SaathiTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    keyboardType: KeyboardType = KeyboardType.Text,
    modifier: Modifier = Modifier.fillMaxWidth()
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = DarkGreen,
            focusedLabelColor = DarkGreen
        ),
        textStyle = MaterialTheme.typography.bodyLarge
    )
}

@Composable
private fun SelectableChip(label: String, selected: Boolean, onToggle: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onToggle,
        label = { Text(label, style = MaterialTheme.typography.bodyMedium) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = DarkGreen,
            selectedLabelColor = Color.White,
            containerColor = Color.White,
            labelColor = DarkGreen
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true, selected = selected,
            borderColor = DarkGreen,
            selectedBorderColor = DarkGreen
        )
    )
}

@Composable
private fun StepInstruction(number: Int, text: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .background(DarkGreen, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text("$number", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
    }
}

private fun generateQrBitmap(content: String, size: Int = 512): Bitmap? {
    return try {
        val bitMatrix: BitMatrix = MultiFormatWriter().encode(content, BarcodeFormat.QR_CODE, size, size)
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565)
        for (x in 0 until size) for (y in 0 until size) {
            bmp.setPixel(x, y, if (bitMatrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
        }
        bmp
    } catch (e: Exception) { null }
}
