@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.hisaab.app.ui

import android.Manifest
import android.content.Intent
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.hisaab.app.R
import com.hisaab.app.data.Settings

private const val STEPS = 4

/**
 * First-run starter, four steps: Welcome, What it reads (with permission asks), Basics, Ready.
 * Every permission is optional: the app works without SMS or notification access.
 */
@Composable
fun OnboardingScreen(perms: Perms, startStep: Int = 0, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val c = MaterialTheme.colorScheme
    var step by rememberSaveable { mutableIntStateOf(startStep) }
    val smsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        perms.refresh()
        if (res.values.all { it }) Settings.updateSmsCapture(true)
    }
    if (perms.notifEnabled && !Settings.notifCapture) Settings.updateNotifCapture(true)
    BackHandler(enabled = step > 0) { step-- }
    val finish = { Settings.updateOnboarded(true); Settings.finishTour(); onDone() }

    Surface(color = c.background, contentColor = c.onBackground, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().background(appGradient()).statusBarsPadding().navigationBarsPadding()) {
            StepDots(step)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Crossfade(step, label = "step") { s ->
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        when (s) {
                            0 -> WelcomeStep()
                            1 -> ReadsStep(perms,
                                onSms = {
                                    if (perms.smsGranted) Settings.updateSmsCapture(true)
                                    else smsLauncher.launch(arrayOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS))
                                },
                                onNotif = {
                                    Settings.updateNotifCapture(true)
                                    ctx.startActivity(Intent(AndroidSettings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                                })
                            2 -> BasicsStep()
                            else -> ReadyStep(perms)
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (step in 1 until STEPS) FilledTonalButton(onClick = { step-- }, modifier = Modifier.height(56.dp)) { Text("Back") }
                Button(
                    onClick = { if (step == STEPS - 1) finish() else step++ },
                    modifier = Modifier.weight(1f).height(56.dp),
                ) {
                    Text(when (step) { 0 -> "Start Setup"; STEPS - 1 -> "Open Money Trail"; else -> "Continue" },
                        style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.width(10.dp))
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
private fun StepDots(step: Int) {
    Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 6.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        repeat(STEPS) { i ->
            val on = i == step
            val w by animateDpAsState(if (on) 30.dp else 10.dp, label = "dot")
            val col by animateColorAsState(
                when { on -> MaterialTheme.colorScheme.primary; i < step -> MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                       else -> MaterialTheme.colorScheme.outlineVariant }, label = "dotc")
            Box(Modifier.padding(horizontal = 4.dp).height(10.dp).width(w).clip(CircleShape).background(col))
        }
    }
}

// ---------------- Step 1: Welcome ----------------

@Composable
private fun WelcomeStep() {
    val c = MaterialTheme.colorScheme
    Spacer(Modifier.height(10.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp))) {
            Image(painterResource(R.drawable.ic_launcher_background), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
            Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        }
        Spacer(Modifier.width(14.dp))
        Text("Money Trail", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
    }
    Spacer(Modifier.height(20.dp))

    // Preview card
    Surface(shape = RoundedCornerShape(28.dp), color = Color.Transparent, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.background(Brush.linearGradient(listOf(c.primaryContainer, c.secondaryContainer))).padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Pill("🔒  100% On-Device & Private")
                Pill("●  Offline")
            }
            Spacer(Modifier.height(12.dp))
            SampleRow("💬", "Instant Auto-Log", "Bank SMS read on this phone", "−Rs 2,450")
            Spacer(Modifier.height(8.dp))
            SampleRow("📄", "Statement reader", "PDF statement, duplicates skipped", "38 rows")
        }
    }
    Spacer(Modifier.height(26.dp))
    Text(buildAnnotatedString {
        append("Take control of ")
        withStyle(SpanStyle(color = c.primary)) { append("your money") }
    }, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    Spacer(Modifier.height(10.dp))
    Text("Effortless expense tracking from your bank messages and statements, completely private on your device.",
        style = MaterialTheme.typography.bodyLarge, color = c.onSurfaceVariant, textAlign = TextAlign.Center)
    Spacer(Modifier.height(22.dp))
    Feature("📲", "Automatic SMS & alert tracking", "Debits, credits and ATM withdrawals are logged from bank messages and wallet alerts, offline.")
    Spacer(Modifier.height(10.dp))
    Feature("📄", "Bank statement reader", "Import a PDF statement. Rows you already have are recognised and skipped.")
    Spacer(Modifier.height(10.dp))
    Feature("🔒", "100% private & on-device", "No logins, no cloud, no internet permission. Your data stays on this phone.")
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun Pill(text: String) {
    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f)) {
        Text(text, Modifier.padding(horizontal = 12.dp, vertical = 7.dp), style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
    }
}

@Composable
private fun SampleRow(emoji: String, title: String, sub: String, trailing: String) {
    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(emoji, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(trailing, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun Feature(emoji: String, title: String, body: String) {
    val c = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(22.dp), color = c.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(14.dp), color = c.primary.copy(alpha = 0.15f), modifier = Modifier.size(48.dp)) {
                Box(contentAlignment = Alignment.Center) { Text(emoji, style = MaterialTheme.typography.titleLarge) }
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(body, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
            }
        }
    }
}

// ---------------- Step 2: What it reads ----------------

@Composable
private fun ReadsStep(perms: Perms, onSms: () -> Unit, onNotif: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Spacer(Modifier.height(12.dp))
    StepIcon("👁️")
    Spacer(Modifier.height(16.dp))
    Text("What Money Trail reads", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    Spacer(Modifier.height(8.dp))
    Text("Everything is optional. You choose what to switch on, and you can change it later in Settings.",
        style = MaterialTheme.typography.bodyLarge, color = c.onSurfaceVariant, textAlign = TextAlign.Center)
    Spacer(Modifier.height(18.dp))

    // Plain-language disclosure shown before any permission is asked
    Surface(shape = RoundedCornerShape(22.dp), color = c.primaryContainer.copy(alpha = 0.7f), border = BorderStroke(1.dp, c.primary.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("How your messages are used", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = c.onPrimaryContainer)
            Spacer(Modifier.height(6.dp))
            Text("Money Trail looks at bank SMS and app notifications on this phone to find payments and build your expense list. " +
                "Messages that are not transactions are ignored. Nothing is uploaded, shared or sold: the app has no internet permission at all, and your data is stored encrypted on this device.",
                style = MaterialTheme.typography.bodyMedium, color = c.onPrimaryContainer)
        }
    }
    Spacer(Modifier.height(14.dp))
    ReadCard("💬", "Bank SMS", "Debit, credit and ATM messages from your banks.", granted = perms.smsGranted && Settings.smsCapture, onClick = onSms)
    Spacer(Modifier.height(10.dp))
    ReadCard("🔔", "App alerts", "JazzCash, Easypaisa and bank apps, plus bank emails that show as Gmail notifications.", granted = perms.notifEnabled, onClick = onNotif)
    Spacer(Modifier.height(10.dp))
    ReadCard("📄", "Bank statements (PDF)", "Import one any time from Settings. It is read on this phone and needs no permission.", granted = true, onClick = {}, grantedLabel = "None needed")
    Text("If a switch is greyed out, open App info → ⋮ → Allow restricted settings, then try again.",
        Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, textAlign = TextAlign.Center)
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun StepIcon(emoji: String) {
    Surface(shape = RoundedCornerShape(26.dp), color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f), modifier = Modifier.size(84.dp)) {
        Box(contentAlignment = Alignment.Center) { Text(emoji, style = MaterialTheme.typography.displaySmall) }
    }
}

@Composable
private fun ReadCard(emoji: String, title: String, body: String, granted: Boolean, onClick: () -> Unit, grantedLabel: String? = null) {
    val c = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(22.dp), color = if (granted) c.primaryContainer else c.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(emoji, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(body, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
            }
            Spacer(Modifier.width(10.dp))
            if (granted) {
                if (grantedLabel != null) Text(grantedLabel, style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant, textAlign = TextAlign.End, modifier = Modifier.width(84.dp))
                else Surface(shape = CircleShape, color = c.primary, modifier = Modifier.size(36.dp)) {
                    Box(contentAlignment = Alignment.Center) { Icon(Icons.Filled.Check, "On", tint = c.onPrimary) }
                }
            } else FilledTonalButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 14.dp)) {
                Text("Allow", maxLines = 1, softWrap = false)
            }
        }
    }
}

// ---------------- Step 3: Basics ----------------

@Composable
private fun BasicsStep() {
    val c = MaterialTheme.colorScheme
    var name by rememberSaveable { mutableStateOf(Settings.userName) }
    Spacer(Modifier.height(12.dp))
    StepIcon("👤")
    Spacer(Modifier.height(16.dp))
    Text("Set up your basics", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    Spacer(Modifier.height(8.dp))
    Text("Your name, currency and look. All of it can be changed later.",
        style = MaterialTheme.typography.bodyLarge, color = c.onSurfaceVariant, textAlign = TextAlign.Center)
    Spacer(Modifier.height(18.dp))

    Section("What should we call you?") {
        OutlinedTextField(name, { name = it.take(30); Settings.updateUserName(it.take(30)) }, Modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text("Your name or nickname (optional)") }, shape = RoundedCornerShape(16.dp))
        Text("Shown as a greeting on your home screen. It stays on this phone.", Modifier.padding(top = 6.dp),
            style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
    }
    Spacer(Modifier.height(12.dp))
    Section("Currency") {
        Text("${Settings.currencyCode} · ${CURRENCY_NAMES[Settings.currencyCode] ?: ""}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CURRENCIES.forEach { (code, sym) ->
                FilterChip(Settings.currencyCode == code, { Settings.updateCurrencyCode(code) }, { Text("$code ($sym)") })
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    Section("Appearance") {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            val modes = listOf("SYSTEM" to "Auto", "LIGHT" to "☀ Light", "DARK" to "☾ Dark")
            modes.forEachIndexed { i, (k, l) ->
                SegmentedButton(selected = Settings.themeMode == k, onClick = { Settings.updateThemeMode(k) },
                    shape = SegmentedButtonDefaults.itemShape(i, modes.size)) { Text(l) }
            }
        }
    }
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    val c = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(24.dp), color = c.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title.uppercase(), style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

// ---------------- Step 4: Ready ----------------

@Composable
private fun ReadyStep(perms: Perms) {
    val c = MaterialTheme.colorScheme
    Spacer(Modifier.height(24.dp))
    StepIcon("✅")
    Spacer(Modifier.height(16.dp))
    Text("You're all set", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    Spacer(Modifier.height(8.dp))
    Text("Here is what is switched on. Change any of it in Settings.", style = MaterialTheme.typography.bodyLarge,
        color = c.onSurfaceVariant, textAlign = TextAlign.Center)
    Spacer(Modifier.height(20.dp))
    Surface(shape = RoundedCornerShape(24.dp), color = c.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SummaryRow("Bank SMS", if (perms.smsGranted && Settings.smsCapture) "On" else "Off")
            SummaryRow("App alerts", if (perms.notifEnabled) "On" else "Off")
            SummaryRow("Currency", Settings.currencyCode)
            SummaryRow("Appearance", when (Settings.themeMode) { "LIGHT" -> "Light"; "DARK" -> "Dark"; else -> "Auto" })
        }
    }
    Spacer(Modifier.height(14.dp))
    val none = !(perms.smsGranted && Settings.smsCapture) && !perms.notifEnabled
    Text(if (none) "Nothing is being tracked automatically yet. You can add transactions by hand, import a PDF statement from Settings, or switch tracking on later."
         else "New transactions will appear as they arrive. Anything unclear waits for you in Review.",
        style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, textAlign = TextAlign.Center)
}

@Composable
private fun SummaryRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold,
            color = if (value == "Off") MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary)
    }
}
