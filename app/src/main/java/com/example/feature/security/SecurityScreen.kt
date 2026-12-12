package com.example.feature.security

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Password
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.security.AppLockManager
import com.example.core.security.SecuritySettings
import com.example.ui.theme.CyanViewfinder
import com.example.ui.theme.MonoLabelStyle
import com.example.ui.theme.ObsidianBg
import kotlinx.coroutines.launch

@Composable
fun SecurityScreen(
    appLockManager: AppLockManager,
    onLockNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val settings by appLockManager.settingsFlow.collectAsStateWithLifecycle(initialValue = SecuritySettings())
    val biometricSupported = remember { appLockManager.isBiometricAvailable() }
    var showPinDialog by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Vault Privacy & Lock",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Protect local documents with Android Keystore biometric unlock and a 4-digit PIN fallback.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Shield, null, tint = MaterialTheme.colorScheme.primary)
                            Column {
                                Text("Require App Lock", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    if (settings.hasPinSet) "PIN configured" else "Set a 4-digit PIN to enable",
                                    style = MonoLabelStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = settings.appLockEnabled,
                            onCheckedChange = { wantEnable ->
                                if (wantEnable && !settings.hasPinSet) {
                                    showPinDialog = true
                                } else {
                                    scope.launch { appLockManager.setAppLockEnabled(wantEnable) }
                                }
                            },
                            modifier = Modifier.testTag("security_lock_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Fingerprint, null, tint = MaterialTheme.colorScheme.primary)
                            Column {
                                Text("Biometric Unlock", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    if (biometricSupported) "Fingerprint / Device credential ready"
                                    else "Unavailable on this device — PIN will be used",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = settings.biometricEnabled && biometricSupported,
                            enabled = biometricSupported,
                            onCheckedChange = { enabled ->
                                scope.launch { appLockManager.setBiometricEnabled(enabled) }
                            }
                        )
                    }

                    OutlinedButton(
                        onClick = { showPinDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("security_set_pin_button")
                    ) {
                        Icon(Icons.Filled.Password, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (settings.hasPinSet) "Change 4-Digit PIN" else "Set 4-Digit PIN")
                    }

                    if (settings.appLockEnabled) {
                        Button(
                            onClick = onLockNow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("security_lock_now_button")
                        ) {
                            Icon(Icons.Filled.Lock, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Lock ScanForge Now")
                        }
                    }
                }
            }
        }
    }

    if (showPinDialog) {
        var pinInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPinDialog = false },
            title = { Text("Configure 4-Digit PIN") },
            text = {
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) pinInput = it },
                    label = { Text("4-Digit Numeric PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            appLockManager.savePin(pinInput)
                            showPinDialog = false
                        }
                    },
                    enabled = pinInput.length == 4
                ) { Text("Save PIN") }
            },
            dismissButton = {
                TextButton(onClick = { showPinDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun AppLockGateOverlay(
    appLockManager: AppLockManager,
    settings: SecuritySettings,
    onUnlocked: () -> Unit
) {
    val context = LocalContext.current
    var pinInput by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun triggerBio() {
        val activity = context.findFragmentActivity() ?: return
        if (settings.biometricEnabled && appLockManager.isBiometricAvailable()) {
            appLockManager.showBiometricPrompt(
                activity = activity,
                onSuccess = onUnlocked,
                onError = { err -> errorMsg = err }
            )
        }
    }

    LaunchedEffect(Unit) {
        triggerBio()
    }

    Surface(
        color = ObsidianBg,
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(CyanViewfinder.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Lock, contentDescription = "Locked", tint = CyanViewfinder, modifier = Modifier.size(34.dp))
            }
            Spacer(Modifier.height(18.dp))
            Text("ScanForge Locked", style = MaterialTheme.typography.headlineSmall, color = Color.White, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text("Enter your 4-digit PIN or use biometrics", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.72f))
            Spacer(Modifier.height(20.dp))

            OutlinedTextField(
                value = pinInput,
                onValueChange = { next ->
                    if (next.length <= 4 && next.all(Char::isDigit)) {
                        pinInput = next
                        errorMsg = null
                        if (next.length == 4) {
                            if (appLockManager.verifyPin(next, settings.pinHash)) {
                                onUnlocked()
                            } else {
                                errorMsg = "Incorrect PIN. Try again."
                                pinInput = ""
                            }
                        }
                    }
                },
                label = { Text("4-Digit PIN") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("lock_gate_pin_input")
            )

            errorMsg?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = Color(0xFFF87171), style = MaterialTheme.typography.bodySmall)
            }

            if (settings.biometricEnabled && appLockManager.isBiometricAvailable()) {
                Spacer(Modifier.height(16.dp))
                OutlinedButton(onClick = ::triggerBio, modifier = Modifier.height(48.dp)) {
                    Icon(Icons.Filled.Fingerprint, null, tint = CyanViewfinder)
                    Spacer(Modifier.width(8.dp))
                    Text("Use Biometrics", color = Color.White)
                }
            }
        }
    }
}

private tailrec fun Context?.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}
