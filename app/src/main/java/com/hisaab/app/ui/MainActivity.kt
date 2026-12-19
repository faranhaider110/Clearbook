package com.hisaab.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.mutableStateOf
import com.hisaab.app.HisaabApp
import java.io.File
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {
    private val notifEnabled = mutableStateOf(false)
    private val smsGranted = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        refresh()
        val crashFile = File(filesDir, HisaabApp.CRASH_FILE)
        val crash = mutableStateOf(if (crashFile.exists()) crashFile.readText() else null)
        setContent {
            // The status bar and gesture bar icons must follow the app's light/dark choice, not just the phone's,
            // otherwise white icons end up on a light screen (or the reverse).
            val dark = isDark()
            androidx.compose.runtime.SideEffect {
                val transparent = android.graphics.Color.TRANSPARENT
                val style = if (dark) SystemBarStyle.dark(transparent) else SystemBarStyle.light(transparent, transparent)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            HisaabTheme {
              // Base layer: correct background + text colour on every screen, in light and dark mode
              androidx.compose.material3.Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.background,
                  contentColor = androidx.compose.material3.MaterialTheme.colorScheme.onBackground) {
                HisaabRoot(Perms(notifEnabled.value, smsGranted.value) { refresh() })
              }
                crash.value?.let { trace ->
                    val clipboard = LocalClipboardManager.current
                    AlertDialog(
                        onDismissRequest = { crashFile.delete(); crash.value = null },
                        title = { Text("Money Trail closed unexpectedly") },
                        text = {
                            Column(Modifier.verticalScroll(rememberScrollState())) {
                                Text("Copy this and send it to the developer:")
                                Text(trace, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = { clipboard.setText(AnnotatedString(trace)) }) { Text("Copy") }
                        },
                        dismissButton = {
                            TextButton(onClick = { crashFile.delete(); crash.value = null }) { Text("Close") }
                        },
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        notifEnabled.value = NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)
        smsGranted.value = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_SMS) ==
            PackageManager.PERMISSION_GRANTED
    }
}
