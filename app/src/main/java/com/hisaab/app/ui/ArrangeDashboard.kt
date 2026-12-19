package com.hisaab.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.round
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.hisaab.app.data.Settings
import kotlin.math.roundToInt

object Dashboard {
    val ALL = listOf("HERO", "TREND", "SPENDING", "RECENT")
    val names = mapOf(
        "HERO" to ("💰" to "Monthly summary"),
        "TREND" to ("📈" to "Income vs spending chart"),
        "SPENDING" to ("🍩" to "Spending by category"),
        "RECENT" to ("🧾" to "Recent transactions"),
    )

    /** Saved order, with any new sections appended. */
    fun order(saved: String): List<String> {
        val s = saved.split(",").filter { it in ALL }
        return s + ALL.filter { it !in s }
    }
}

/** Smoothly slides a row to its new place when the order changes (instead of jumping). */
fun Modifier.animatePlacement(): Modifier = composed {
    val scope = rememberCoroutineScope()
    var target by remember { mutableStateOf(IntOffset.Zero) }
    var anim by remember { mutableStateOf<Animatable<IntOffset, AnimationVector2D>?>(null) }
    this
        .onPlaced { target = it.positionInParent().round() }
        .offset {
            val a = anim ?: Animatable(target, IntOffset.VectorConverter).also { anim = it }
            if (a.targetValue != target) scope.launch { a.animateTo(target, spring(stiffness = Spring.StiffnessMediumLow)) }
            a.value - target
        }
}

/** Drag a card (by ☰, or long-press anywhere on it) to reorder; switches show/hide. */
@Composable
fun ArrangeDashboard(onDone: () -> Unit) {
    val items = remember { mutableStateListOf<String>().apply { addAll(Dashboard.order(Settings.dashOrder)) } }
    var hidden by remember { mutableStateOf(Settings.dashHidden) }
    var dragging by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val haptic = LocalHapticFeedback.current
    val rowH = 64.dp
    val gap = 10.dp
    val stepPx = with(LocalDensity.current) { (rowH + gap).toPx() }

    fun start(id: String) { dragging = id; dragOffset = 0f; haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
    fun move(id: String, dy: Float) {
        dragOffset += dy
        val from = items.indexOf(id)
        // One step at a time, once the card is past halfway into its neighbour
        if (dragOffset > stepPx / 2 && from < items.lastIndex) {
            items.removeAt(from); items.add(from + 1, id); dragOffset -= stepPx
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        } else if (dragOffset < -stepPx / 2 && from > 0) {
            items.removeAt(from); items.add(from - 1, id); dragOffset += stepPx
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        val i = items.indexOf(id)
        // Don't let the card float past the ends of the list
        dragOffset = dragOffset.coerceIn(if (i == 0) 0f else -stepPx, if (i == items.lastIndex) 0f else stepPx)
    }
    fun end() { dragging = null; dragOffset = 0f; Settings.updateDashOrder(items.toList()) }
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        Text("Arrange your dashboard", style = MaterialTheme.typography.titleMedium)
        Text("Drag ☰, or press and hold a card, to move it. Use the switch to hide it.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(2.dp))
        items.forEach { id ->
            key(id) {
                val isDragging = dragging == id
                val (emoji, name) = Dashboard.names[id] ?: ("" to id)
                val scale by animateFloatAsState(if (isDragging) 1.03f else 1f, label = "lift")
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = if (isDragging) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                    shadowElevation = if (isDragging) 10.dp else 0.dp,
                    modifier = Modifier
                        .then(if (isDragging) Modifier else Modifier.animatePlacement())
                        .zIndex(if (isDragging) 1f else 0f)
                        .offset { IntOffset(0, if (isDragging) dragOffset.roundToInt() else 0) }
                        .graphicsLayer { scaleX = scale; scaleY = scale }
                        .fillMaxWidth()
                        .height(rowH)
                        .pointerInput(id) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { start(id) }, onDragEnd = { end() }, onDragCancel = { end() },
                            ) { change, amount -> change.consume(); move(id, amount.y) }
                        },
                ) {
                    Row(Modifier.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .height(rowH).width(52.dp)
                                .pointerInput(id) {
                                    detectVerticalDragGestures(
                                        onDragStart = { start(id) }, onDragEnd = { end() }, onDragCancel = { end() },
                                    ) { change, dy -> change.consume(); move(id, dy) }
                                },
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Filled.Menu, "Drag to reorder") }
                        Text(emoji, style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.width(12.dp))
                        FitText(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, minScale = 0.75f)
                        Switch(id !in hidden, { show ->
                            hidden = if (show) hidden - id else hidden + id
                            Settings.updateDashHidden(hidden)
                        })
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = {
                items.clear(); items.addAll(Dashboard.ALL); hidden = emptySet()
                Settings.updateDashOrder(Dashboard.ALL); Settings.updateDashHidden(emptySet())
            }) { Text("Reset") }
            Spacer(Modifier.weight(1f))
            Button(onClick = { Settings.updateDashOrder(items.toList()); onDone() }) { Text("Done") }
        }
    }
}
