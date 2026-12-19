package com.hisaab.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hisaab.app.data.Settings
import kotlinx.coroutines.launch

// ---------------- Welcome tour: four short cards shown once after setup ----------------

private class TourPage(val title: String, val body: String, val art: @Composable () -> Unit)

private val pages = listOf(
    TourPage("Your money, sorted by itself",
        "Bank SMS, wallet alerts and bank emails turn into a clean record as they arrive. It all stays on this phone: Money Trail has no internet access at all.") { MessageToRow() },
    TourPage("Review in a swipe",
        "New transactions wait in Review. Swipe right to approve, left to ignore, or tap one to fix the amount, shop, category or account.") { SwipeDemo() },
    TourPage("Teach it once",
        "Change a shop's category and Money Trail remembers it, so next time it's sorted for you. Rules & matching in Settings shows everything it has learned.") { TeachDemo() },
    TourPage("See where it goes",
        "Overview shows this month at a glance. Tap any slice or category to see its transactions, and use Insights to compare months.") { DonutDemo() },
)

@Composable
fun WelcomeTour(startPage: Int = 0, onDone: () -> Unit) {
    val pager = rememberPagerState(startPage) { pages.size }
    val scope = rememberCoroutineScope()
    val last = pager.currentPage == pages.lastIndex
    val done = { Settings.finishTour(); onDone() }
    androidx.activity.compose.BackHandler { if (pager.currentPage > 0) scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } else done() }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().background(appGradient()).systemBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${pager.currentPage + 1} of ${pages.size}", Modifier.padding(start = 12.dp).weight(1f),
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!last) TextButton(onClick = done) { Text("Skip") }
            }
            HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { i ->
                val p = pages[i]
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val compact = maxHeight < 520.dp
                    Column(Modifier.fillMaxSize().padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center) {
                        Box(Modifier.fillMaxWidth().heightIn(max = if (compact) 190.dp else 260.dp).height(if (compact) 190.dp else 260.dp),
                            contentAlignment = Alignment.Center) { p.art() }
                        Spacer(Modifier.height(if (compact) 18.dp else 32.dp))
                        Text(p.title, style = if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(10.dp))
                        Text(p.body, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.widthIn(max = 420.dp))
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.Center) {
                repeat(pages.size) { i ->
                    val on = i == pager.currentPage
                    val w by animateDpAsState(if (on) 22.dp else 8.dp, label = "dot")
                    val c by animateColorAsState(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, label = "dotc")
                    Box(Modifier.padding(horizontal = 4.dp).height(8.dp).width(w).clip(CircleShape).background(c))
                }
            }
            Button(onClick = { if (last) done() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 20.dp).height(54.dp)) {
                Text(if (last) "Get started" else "Next", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

// ---------------- Little animated pictures for the tour ----------------

@Composable
private fun MockRow(icon: String, title: String, sub: String, amount: String, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.primary) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 3.dp) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(tint.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                Text(icon, style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            Text(amount, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun MessageToRow() {
    val t = rememberInfiniteTransition(label = "msg")
    val k by t.animateFloat(0f, 1f, infiniteRepeatable(tween(3200, easing = FastOutSlowInEasing), RepeatMode.Restart), label = "k")
    // Fades in, stays, then fades out just before the loop starts again
    val rowIn = minOf(((k - 0.2f) / 0.2f).coerceIn(0f, 1f), ((1f - k) / 0.1f).coerceIn(0f, 1f))
    Column(Modifier.widthIn(max = 340.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Surface(shape = RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest,
            modifier = Modifier.fillMaxWidth(0.9f)) {
            Text("PKR 2,450.00 spent on your card ··4417 at ARAMCO DHA on 15-Nov. Avl Limit PKR 48,200",
                Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("⬇", Modifier.fillMaxWidth().graphicsLayer { alpha = 0.4f + 0.6f * rowIn }, textAlign = TextAlign.Center,
            style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
        MockRow("⛽", "Aramco", "Fuel · Card ··4417", "PKR 2,450",
            Modifier.graphicsLayer { alpha = rowIn; translationY = (1 - rowIn) * 30f })
    }
}

@Composable
private fun SwipeDemo() {
    val t = rememberInfiniteTransition(label = "swipe")
    val x by t.animateFloat(0f, 0f, infiniteRepeatable(keyframes {
        durationMillis = 4200
        0f at 0; 0f at 500; 0.42f at 1300 using FastOutSlowInEasing; 0.42f at 1700; 0f at 2200
        0f at 2600; -0.42f at 3300 using FastOutSlowInEasing; -0.42f at 3700; 0f at 4200
    }), label = "x")
    BoxWithConstraints(Modifier.widthIn(max = 340.dp).fillMaxWidth().height(72.dp)) {
        val w = maxWidth
        val right = x > 0.02f
        val left = x < -0.02f
        Surface(Modifier.fillMaxSize(), shape = RoundedCornerShape(18.dp),
            color = when { right -> IncomeColor.copy(alpha = 0.85f); left -> MaterialTheme.colorScheme.error.copy(alpha = 0.85f); else -> Color.Transparent }) {
            Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                if (right) Text("✓  Approve", color = Color.White, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                if (left) Text("Ignore  ✕", color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
        MockRow("🍦", "Frozen yogurt", "Dining · just now", "PKR 850", Modifier.offset(x = w * x))
    }
}

@Composable
private fun TeachDemo() {
    val t = rememberInfiniteTransition(label = "teach")
    val k by t.animateFloat(0f, 1f, infiniteRepeatable(tween(3600), RepeatMode.Restart), label = "k")
    val taught = k > 0.4f
    val c = MaterialTheme.colorScheme
    Column(Modifier.widthIn(max = 340.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        MockRow("🛢️", "Bhai Bhai Oil", if (taught) "Car maintenance" else "Other", "PKR 1,500", tint = if (taught) Color(0xFF4F8BD6) else c.outline)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Other", "Fuel", "Car maintenance").forEach { name ->
                val on = if (taught) name == "Car maintenance" else name == "Other"
                Surface(shape = CircleShape, color = if (on) c.primary else c.surfaceContainerHigh) {
                    Text(name, Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium,
                        color = if (on) c.onPrimary else c.onSurfaceVariant)
                }
            }
        }
        Text("✨ Remembered for next time", Modifier.graphicsLayer { alpha = if (k > 0.55f) 1f else 0f },
            style = MaterialTheme.typography.labelLarge, color = c.primary)
    }
}

@Composable
private fun DonutDemo() {
    val t = rememberInfiniteTransition(label = "donut")
    val k by t.animateFloat(0f, 1f, infiniteRepeatable(tween(3000), RepeatMode.Restart), label = "k")
    val pop = if (k in 0.3f..0.85f) 1f else 0f
    val pull by animateDpAsState((pop * 8).dp, label = "pull")
    val cols = listOf(Color(0xFF2FB58A), Color(0xFF6AA4F2), Color(0xFFF0B455), Color(0xFFA990F7))
    val parts = listOf(0.38f, 0.27f, 0.2f, 0.15f)
    val labels = listOf("🛒 Groceries", "⛽ Fuel", "🍽️ Dining", "📱 Bills")
    Row(Modifier.widthIn(max = 360.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(150.dp)) {
            val stroke = size.minDimension * 0.17f
            var start = -90f
            parts.forEachIndexed { i, f ->
                val sweep = f * 360f - 2f
                val sel = i == 1 && pop > 0
                val mid = Math.toRadians((start + sweep / 2).toDouble())
                val off = if (sel) Offset((pull.toPx() * kotlin.math.cos(mid)).toFloat(), (pull.toPx() * kotlin.math.sin(mid)).toFloat()) else Offset.Zero
                val inset = stroke / 2 + 10f
                drawArc(cols[i].copy(alpha = if (pop > 0 && !sel) 0.35f else 1f), start, sweep, false,
                    topLeft = Offset(inset, inset) + off, size = Size(size.width - inset * 2, size.height - inset * 2),
                    style = Stroke(if (sel) stroke * 1.15f else stroke))
                start += f * 360f
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            labels.forEachIndexed { i, l ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.graphicsLayer { alpha = if (pop > 0 && i != 1) 0.4f else 1f }) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(cols[i]))
                    Spacer(Modifier.width(8.dp))
                    Text(l, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false, fontWeight = if (i == 1 && pop > 0) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
    }
}

// ---------------- One-time tips on the screens ----------------

/** Ids of the one-time tips. */
object Tips {
    const val REVIEW = "review"
    const val OVERVIEW = "overview"
    const val TXNS = "txns"
    const val INSIGHTS = "insights"
    const val EDIT = "edit"
    /** Screenshot tests only: show every tip. */
    var preview = false
}

fun showTip(id: String) = Tips.preview || (Settings.tourDone && id !in Settings.tipsSeen)

/** A friendly card that explains the screen once; "Got it" hides it for good. */
@Composable
fun TipCard(id: String, icon: String, text: String, modifier: Modifier = Modifier) {
    AnimatedVisibility(showTip(id), modifier, enter = fadeIn(), exit = fadeOut() + shrinkVertically()) {
        val c = MaterialTheme.colorScheme
        Surface(shape = RoundedCornerShape(18.dp), color = c.primaryContainer.copy(alpha = 0.7f),
            border = androidx.compose.foundation.BorderStroke(1.dp, c.primary.copy(alpha = 0.25f))) {
            Row(Modifier.fillMaxWidth().padding(start = 14.dp, top = 12.dp, end = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.Top) {
                Text(icon, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 2.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(text, style = MaterialTheme.typography.bodyMedium, color = c.onPrimaryContainer)
                    TextButton(onClick = { Settings.tipSeen(id) }, modifier = Modifier.align(Alignment.End)) { Text("Got it") }
                }
            }
        }
    }
}

/** Adds a tip as the next list item (only while it hasn't been dismissed). */
fun LazyListScope.tipItem(id: String, icon: String, text: String) {
    if (showTip(id)) item(key = "tip_$id") { TipCard(id, icon, text) }
}
