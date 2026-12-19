@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.hisaab.app.ui

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.hisaab.app.data.Settings

@Composable
fun AppearanceScreen(onBack: () -> Unit) {
    val dark = isDark()
    val c = MaterialTheme.colorScheme
    Scaffold(topBar = { SubScreenBar("Appearance", onBack) }) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            LivePreview()

            // Theme presets
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Heading("Theme", "Each theme has its own light and dark version")
                PALETTES.groupBy { it.group }.forEach { (group, list) ->
                    Text(group, style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        list.forEach { p ->
                            ThemeTile(p.name, buildScheme(p, dark, null, Settings.pureBlack), Settings.palette == p.id) {
                                Settings.updatePalette(p.id); Settings.updateAccent(0L)
                            }
                        }
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        ThemeTile("Wallpaper", currentScheme("DYNAMIC", dark), Settings.palette == "DYNAMIC", badge = "✨") {
                            Settings.updatePalette("DYNAMIC"); Settings.updateAccent(0L)
                        }
                    }
                }
            }

            // Mode
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Heading("Mode", null)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    val modes = listOf("SYSTEM" to "Auto", "LIGHT" to "Light", "DARK" to "Dark")
                    modes.forEachIndexed { i, (k, l) ->
                        SegmentedButton(selected = Settings.themeMode == k, onClick = { Settings.updateThemeMode(k) },
                            shape = SegmentedButtonDefaults.itemShape(i, modes.size)) { Text(l) }
                    }
                }
                Surface(shape = MaterialTheme.shapes.large, color = c.surfaceContainerLow) {
                    ListItem(
                        headlineContent = { Text("Pure black in dark mode") },
                        supportingContent = { Text("Deeper blacks, easier on OLED screens and battery") },
                        trailingContent = { Switch(Settings.pureBlack, { Settings.updatePureBlack(it) }) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    )
                }
            }

            // Accent
            if (Settings.palette != "DYNAMIC") Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Heading("Accent colour", "Changes buttons, highlights and charts. Green still means money in and red money out.")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val preset = PALETTES.firstOrNull { it.id == Settings.palette }?.accent ?: c.primary
                    Swatch(preset, Settings.accent == 0L, label = "Theme") { Settings.updateAccent(0L) }
                    ACCENTS.forEach { col ->
                        Swatch(Color(col), Settings.accent == col) { Settings.updateAccent(col) }
                    }
                }
            }

            TextButton(onClick = {
                Settings.updatePalette("EVERGREEN"); Settings.updateAccent(0L)
                Settings.updateThemeMode("SYSTEM"); Settings.updatePureBlack(false)
            }) { Text("Reset to default") }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Heading(title: String, sub: String?) {
    Column {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Mini dashboard rendered with the live theme. */
@Composable
private fun LivePreview() {
    val c = MaterialTheme.colorScheme
    val p by animateColorAsState(c.primary, label = "p")
    val t by animateColorAsState(c.tertiary, label = "t")
    Surface(shape = MaterialTheme.shapes.extraLarge, color = c.surfaceContainerLow, tonalElevation = 0.dp) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
                    .background(Brush.linearGradient(listOf(p, t))).padding(18.dp)
            ) {
                Column {
                    Text("Spent this month", style = MaterialTheme.typography.labelMedium, color = c.onPrimary.copy(alpha = 0.85f))
                    Text(money(18_425_000), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = c.onPrimary)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill("+ " + money(9_200_000), c.onPrimary.copy(alpha = 0.18f), c.onPrimary)
                        Pill("− " + money(3_745_000), c.onPrimary.copy(alpha = 0.18f), c.onPrimary)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CategoryBadge("🛒", 0xFF2A9D8F, 36)
                Column(Modifier.weight(1f)) {
                    Text("Groceries", style = MaterialTheme.typography.bodyMedium)
                    Text("Today · HBL", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
                }
                Text("−" + money(345_000), color = c.error, fontWeight = FontWeight.SemiBold)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = {}) { Text("Approve") }
                Surface(shape = CircleShape, color = c.secondaryContainer) {
                    Text("Chip", Modifier.padding(horizontal = 14.dp, vertical = 8.dp), color = c.onSecondaryContainer,
                        style = MaterialTheme.typography.labelLarge)
                }
                Spacer(Modifier.weight(1f))
                Box(Modifier.size(28.dp).clip(CircleShape).background(IncomeColor))
                Box(Modifier.size(28.dp).clip(CircleShape).background(c.error))
            }
        }
    }
}

@Composable
private fun ThemeTile(name: String, s: ColorScheme, selected: Boolean, badge: String? = null, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(112.dp)) {
        Box(
            Modifier.size(112.dp, 132.dp).clip(RoundedCornerShape(20.dp)).background(s.background)
                .border(if (selected) BorderStroke(3.dp, s.primary) else BorderStroke(1.dp, s.outlineVariant), RoundedCornerShape(20.dp))
                .clickable(onClick = onClick).padding(10.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Box(Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(12.dp))
                    .background(Brush.linearGradient(listOf(s.primary, s.tertiary))))
                Box(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(6.dp)).background(s.surfaceContainerHigh))
                Box(Modifier.fillMaxWidth(0.7f).height(14.dp).clip(RoundedCornerShape(6.dp)).background(s.surfaceContainerHigh))
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.size(14.dp).clip(CircleShape).background(s.primary))
                    Box(Modifier.size(14.dp).clip(CircleShape).background(s.secondary))
                    Box(Modifier.size(14.dp).clip(CircleShape).background(s.tertiary))
                }
            }
            if (selected) Box(Modifier.align(Alignment.BottomEnd).size(22.dp).clip(CircleShape).background(s.primary),
                contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Check, null, tint = s.onPrimary, modifier = Modifier.size(15.dp))
            }
            if (badge != null) Text(badge, Modifier.align(Alignment.TopEnd))
        }
        Spacer(Modifier.height(6.dp))
        Text(name, style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
    }
}

@Composable
private fun Swatch(color: Color, selected: Boolean, label: String? = null, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(44.dp).clip(CircleShape)
                .border(if (selected) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                .padding(if (selected) 5.dp else 0.dp).clip(CircleShape).background(color).clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { if (selected) Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
        if (label != null) Text(label, style = MaterialTheme.typography.labelSmall)
    }
}
