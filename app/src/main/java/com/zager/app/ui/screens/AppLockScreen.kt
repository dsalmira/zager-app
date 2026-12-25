package com.zager.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.zager.app.util.BiometricHelper

@Composable
fun AppLockScreen(
    onUnlock: (String) -> Unit,
    onBiometricUnlock: () -> Unit = {}
) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val hasBio = remember(context) { BiometricHelper.canUseBiometric(context) }
    var pin by remember { mutableStateOf("") }

    LaunchedEffect(hasBio, activity) {
        if (hasBio && activity != null) {
            BiometricHelper.prompt(
                activity = activity,
                title = "Mở khóa Zager",
                subtitle = "Chạm vân tay hoặc quét khuôn mặt",
                negativeText = "Dùng mã PIN",
                onSuccess = onBiometricUnlock
            )
        }
    }

    val zc = com.zager.app.ui.theme.LocalZagerColors.current
    SoftGlassBackdrop {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            SoftGlassCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(28.dp)
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    ZagerBrandMark(size = 62.dp)
                    Spacer(Modifier.height(14.dp))
                    Text(
                        "Khóa Zager",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (hasBio) "Xác thực vân tay / khuôn mặt hoặc nhập mã PIN" else "Nhập mã PIN để mở khóa",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(20.dp))
                    OutlinedTextField(
                        value = pin,
                        onValueChange = { pin = it.filter(Char::isDigit).take(8) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Mã PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        shape = RoundedCornerShape(16.dp)
                    )
                    Spacer(Modifier.height(14.dp))
                    ZagerGradientButton(
                        text = "Mở khóa bằng PIN",
                        enabled = pin.isNotEmpty(),
                        onClick = { onUnlock(pin) },
                        modifier = Modifier.fillMaxWidth(),
                        height = 50.dp,
                        cornerRadius = 16.dp
                    )
                    if (hasBio && activity != null) {
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = {
                                BiometricHelper.prompt(
                                    activity = activity,
                                    title = "Mở khóa Zager",
                                    subtitle = "Chạm vân tay hoặc quét khuôn mặt",
                                    negativeText = "Dùng mã PIN",
                                    onSuccess = onBiometricUnlock
                                )
                            },
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(Icons.Rounded.Fingerprint, contentDescription = null, modifier = Modifier.size(20.dp), tint = zc.accentText)
                            Spacer(Modifier.width(8.dp))
                            Text("Vân tay / Khuôn mặt", color = zc.accentText)
                        }
                    }
                }
            }
        }
    }
}
