package com.hisaab.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * Hisaab's standard dialog: icon badge, centred title and message, optional content,
 * and two full-width buttons. Use [destructive] for delete-style actions.
 */
@Composable
fun AppDialog(
    onDismiss: () -> Unit,
    title: String,
    confirmText: String,
    onConfirm: () -> Unit,
    icon: String? = null,
    message: String? = null,
    confirmEnabled: Boolean = true,
    destructive: Boolean = false,
    dismissText: String = "Cancel",
    /** If set, the left button runs this instead of just closing (tapping outside still closes). */
    onDismissButton: (() -> Unit)? = null,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val c = MaterialTheme.colorScheme
    val accent = if (destructive) c.error else c.primary
    val window: @Composable (@Composable () -> Unit) -> Unit = { body ->
        if (DialogPreview.inline) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { body() }
        else Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) { body() }
    }
    val screenH = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
    val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    val compact = screenH / fontScale < 700
    val contentMax = ((screenH - (if (compact) 250 else 330) * fontScale)).coerceIn(140f, 460f).dp
    window {
        Surface(
            shape = RoundedCornerShape(30.dp),
            color = c.surfaceContainerHigh,
            tonalElevation = 6.dp,
            modifier = Modifier.fillMaxWidth(0.9f).widthIn(max = 480.dp),
        ) {
            Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (icon != null && !compact) {
                    Surface(shape = CircleShape, color = accent.copy(alpha = 0.16f), modifier = Modifier.size(60.dp)) {
                        Box(contentAlignment = Alignment.Center) { Text(icon, style = MaterialTheme.typography.headlineSmall) }
                    }
                    Spacer(Modifier.height(16.dp))
                }
                Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                if (message != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(message, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, textAlign = TextAlign.Center)
                }
                if (content != null) {
                    Spacer(Modifier.height(16.dp))
                    Column(
                        // Leave room for the title and buttons, so they're always on screen even on small phones
                        Modifier.fillMaxWidth().heightIn(max = contentMax).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        content = content,
                    )
                }
                Spacer(Modifier.height(22.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FilledTonalButton(onClick = onDismissButton ?: onDismiss, modifier = Modifier.weight(1f).height(52.dp)) { Text(dismissText) }
                    Button(
                        onClick = onConfirm, enabled = confirmEnabled, modifier = Modifier.weight(1f).height(52.dp),
                        colors = if (destructive) ButtonDefaults.buttonColors(containerColor = c.error, contentColor = c.onError)
                        else ButtonDefaults.buttonColors(),
                    ) { Text(confirmText, maxLines = 1) }
                }
            }
        }
    }
}

@Suppress("unused") private val keep = Color.Unspecified

/** Screenshot tests draw dialogs in place, since they can't open a separate window. */
object DialogPreview { var inline = false; var apps: List<Pair<String, String>>? = null }
