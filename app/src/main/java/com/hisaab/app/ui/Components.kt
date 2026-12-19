@file:OptIn(ExperimentalMaterial3Api::class)

package com.hisaab.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.material3.SegmentedButton
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Main-tab screen: collapsing large title bar + list. */
@Composable
fun TabScreen(
    title: String,
    listState: LazyListState = rememberLazyListState(),
    actions: @Composable RowScope.() -> Unit = {},
    fab: @Composable () -> Unit = {},
    snackbar: SnackbarHostState? = null,
    bottomBar: @Composable () -> Unit = {},
    /** Search / chips that slide away when scrolling down and come back as soon as you scroll up. */
    header: (@Composable ColumnScope.() -> Unit)? = null,
    /** Keep the header showing (e.g. while a search is typed). */
    keepHeader: Boolean = false,
    content: LazyListScope.() -> Unit,
) {
    val sb = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
    val cs = MaterialTheme.colorScheme
    var headerShown by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(true) }
    val atTop by androidx.compose.runtime.remember {
        androidx.compose.runtime.derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 40 }
    }
    val quickReturn = androidx.compose.runtime.remember {
        object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
            override fun onPreScroll(available: androidx.compose.ui.geometry.Offset,
                                     source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
                if (available.y < -6f) headerShown = false else if (available.y > 6f) headerShown = true
                return androidx.compose.ui.geometry.Offset.Zero
            }
        }
    }
    val showHeader = headerShown || atTop || keepHeader
    // Light: the bar and header, once content slides under them, take exactly the colour of the top of the gradient,
    // so there is no lighter band or colour jump. Dark keeps its original surface tint.
    val darkMode = isDark()
    val topSolid = cs.primary.copy(alpha = 0.16f).compositeOver(cs.background)
    val barScrolled = if (darkMode) cs.surfaceContainer.copy(alpha = 0.92f) else topSolid
    val headerScrolled = if (darkMode) cs.surfaceContainer.copy(alpha = 0.97f) else topSolid
    Scaffold(
        modifier = Modifier.nestedScroll(quickReturn).nestedScroll(sb.nestedScrollConnection).background(
            androidx.compose.ui.graphics.Brush.verticalGradient(
                0f to cs.primary.copy(alpha = 0.16f).compositeOver(cs.background),
                0.35f to cs.tertiary.copy(alpha = 0.05f).compositeOver(cs.background),
                1f to cs.background,
            )
        ),
        containerColor = Color.Transparent,
        topBar = { Column {
            androidx.compose.material3.TopAppBar(
                title = { Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold) },
                actions = actions, scrollBehavior = sb,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    scrolledContainerColor = barScrolled,
                ),
            )
            if (header != null) {
                val bg = if (atTop) Color.Transparent else headerScrolled
                Column(Modifier.fillMaxWidth().background(bg)) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showHeader,
                        enter = androidx.compose.animation.expandVertically() + androidx.compose.animation.fadeIn(),
                        exit = androidx.compose.animation.shrinkVertically() + androidx.compose.animation.fadeOut(),
                    ) {
                        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 10.dp), content = header)
                    }
                }
            }
        } },
        floatingActionButton = fab,
        bottomBar = bottomBar,
        snackbarHost = { if (snackbar != null) SnackbarHost(snackbar) },
        contentWindowInsets = WindowInsets(0),
    ) { pad ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

/** Rounded surface that groups rows, M3-style. */
@Composable
fun GroupCard(modifier: Modifier = Modifier, padding: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.85f),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
    ) { Column(Modifier.padding(padding), content = content) }
}

@Composable
fun CardTitle(text: String, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        trailing()
    }
}

/** Amount that counts up/down smoothly when it changes. */
@Composable
fun AnimatedMoney(
    minor: Long, style: TextStyle, color: Color = Color.Unspecified,
    compact: Boolean = false, prefix: String = "", modifier: Modifier = Modifier,
) {
    var shown by remember { mutableLongStateOf(0L) }
    LaunchedEffect(minor) {
        val from = shown
        animate(0f, 1f, animationSpec = tween(650, easing = FastOutSlowInEasing)) { v, _ ->
            shown = from + ((minor - from) * v).toLong()
        }
        shown = minor
    }
    Text(prefix + money(shown, compact), style = style, color = color, modifier = modifier,
        maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** Animated, touchable donut chart. parts = (value, ARGB colour). Tap a segment to select it. */
@Composable
fun Donut(
    parts: List<Pair<Long, Long>>, size: Dp = 180.dp, thickness: Dp = 22.dp,
    selected: Int? = null, onSelect: ((Int?) -> Unit)? = null,
    center: @Composable () -> Unit = {},
) {
    val sweep = remember { Animatable(0f) }
    LaunchedEffect(parts) { sweep.snapTo(0f); sweep.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    val grow = remember { Animatable(0f) }
    LaunchedEffect(selected) { grow.snapTo(0f); grow.animateTo(1f, tween(250)) }
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val total = parts.sumOf { it.first }.coerceAtLeast(1)
    val extra = 8.dp
    var mod = Modifier.size(size)
    if (onSelect != null) mod = mod.pointerInput(parts, selected) {
        detectTapGestures { o ->
            val cx = this.size.width / 2f; val cy = this.size.height / 2f
            val dx = o.x - cx; val dy = o.y - cy
            val r = kotlin.math.sqrt(dx * dx + dy * dy)
            val outer = this.size.width / 2f
            val inner = outer - (thickness + extra).toPx() - 16.dp.toPx()
            if (r < inner || r > outer + 8.dp.toPx()) { onSelect(null); return@detectTapGestures }
            val deg = ((Math.toDegrees(kotlin.math.atan2(dy, dx).toDouble()) + 90 + 360) % 360).toFloat()
            var acc = 0f
            val hit = parts.indexOfFirst { (v, _) -> acc += 360f * v / total; deg < acc }
            onSelect(if (hit == selected) null else hit.takeIf { it >= 0 })
        }
    }
    Box(mod, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val maxStroke = (thickness + extra).toPx()
            val baseStroke = thickness.toPx()
            val inset = maxStroke / 2
            val arcSize = Size(this.size.width - maxStroke, this.size.height - maxStroke)
            drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(baseStroke))
            var start = -90f
            val gap = if (parts.size > 1) 2.5f else 0f
            parts.forEachIndexed { i, (v, c) ->
                val full = 360f * v / total
                val s = (full - gap).coerceAtLeast(0.5f) * sweep.value
                val isSel = selected == i
                val stroke = if (isSel) baseStroke + extra.toPx() * grow.value else baseStroke
                val alpha = if (selected == null || isSel) 1f else 0.35f
                drawArc(Color(c).copy(alpha = alpha), start, s, false, Offset(inset, inset), arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Butt))
                start += full * sweep.value
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = (thickness + extra) + 6.dp)) {
            center()
        }
    }
}

@Composable
fun LegendRow(
    emoji: String, color: Long, name: String, value: String, pct: Int,
    selected: Boolean = false, dimmed: Boolean = false, onClick: (() -> Unit)? = null, pctText: String? = null,
) {
    val bg = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent
    var m = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(bg)
    if (onClick != null) m = m.clickable(onClick = onClick)
    Row(m.padding(horizontal = 8.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        val a = if (dimmed) 0.45f else 1f
        Canvas(Modifier.size(10.dp)) { drawCircle(Color(color).copy(alpha = a)) }
        Spacer(Modifier.width(10.dp))
        Text("$emoji  $name", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
            maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface.copy(alpha = a))
        Text(pctText ?: "$pct%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = a))
        Spacer(Modifier.width(12.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = a))
    }
}

@Composable
fun Pill(text: String, container: Color, content: Color) {
    Surface(shape = MaterialTheme.shapes.small, color = container) {
        Text(text, Modifier.padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium, color = content)
    }
}


/** Quick-return state: hides on scroll down, shows on scroll up (or at the top of the list). */
class QuickReturn(val listState: LazyListState) {
    var shown by androidx.compose.runtime.mutableStateOf(true)
    val connection = object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
        override fun onPreScroll(available: androidx.compose.ui.geometry.Offset,
                                 source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
            if (available.y < -6f) shown = false else if (available.y > 6f) shown = true
            return androidx.compose.ui.geometry.Offset.Zero
        }
    }
    val atTop get() = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 40
}

@Composable
fun rememberQuickReturn(listState: LazyListState) = androidx.compose.runtime.remember(listState) { QuickReturn(listState) }

/** The sliding search/chips strip used under a screen's title bar. */
@Composable
fun QuickHeader(qr: QuickReturn, keep: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val cs = MaterialTheme.colorScheme
    val top = qr.atTop
    Column(Modifier.fillMaxWidth().background(if (top) Color.Transparent else cs.surfaceContainer.copy(alpha = 0.97f))) {
        androidx.compose.animation.AnimatedVisibility(
            visible = qr.shown || top || keep,
            enter = androidx.compose.animation.expandVertically() + androidx.compose.animation.fadeIn(),
            exit = androidx.compose.animation.shrinkVertically() + androidx.compose.animation.fadeOut(),
        ) {
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 10.dp), content = content)
        }
    }
}


/** The app's one style of top tabs: full width, no tick, labels shrink to fit. Used on Review and Auto-categorisation. */
@Composable
fun AppTabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    // One shared text size for every tab, so a longer label never looks smaller than its neighbours
    val base = MaterialTheme.typography.labelLarge
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val screenW = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
    val scale = remember(labels, screenW, base, density) {
        val segPx = with(density) { (((screenW - 32f) / labels.size) - 28f).dp.toPx() }
        labels.minOf { l -> (segPx / measurer.measure(l, base, maxLines = 1, softWrap = false).size.width).coerceAtMost(1f) }
            .coerceAtLeast(0.6f)
    }
    val style = base.copy(fontSize = base.fontSize * scale)
    androidx.compose.material3.SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        labels.forEachIndexed { i, l ->
            val cs = MaterialTheme.colorScheme
            SegmentedButton(
                selected = selected == i, onClick = { onSelect(i) },
                shape = androidx.compose.material3.SegmentedButtonDefaults.itemShape(i, labels.size),
                icon = {},
                // The selected tab is filled with the accent so it's obvious at a glance
                colors = androidx.compose.material3.SegmentedButtonDefaults.colors(
                    activeContainerColor = cs.primary, activeContentColor = cs.onPrimary, activeBorderColor = cs.primary,
                    inactiveContainerColor = Color.Transparent, inactiveContentColor = cs.onSurfaceVariant,
                    inactiveBorderColor = cs.outlineVariant,
                ),
            ) { FitText(l, style = style, minScale = 0.85f) }
        }
    }
}

/** The app's one style of search box: filled, rounded, with a search icon and a clear button. */
@Composable
fun SearchField(query: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier,
                containerOverride: Color? = null) {
    val container = if (isDark()) (containerOverride ?: MaterialTheme.colorScheme.surfaceContainerHigh) else fieldContainer()
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp)
    val ink = MaterialTheme.colorScheme.onSurface
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    androidx.compose.material3.TextField(
        value = query, onValueChange = onChange, singleLine = true, modifier = modifier.fieldBorder(shape),
        placeholder = { Text(hint, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
        leadingIcon = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.Search, null) },
        trailingIcon = {
            if (query.isNotEmpty()) androidx.compose.material3.IconButton(onClick = { onChange("") }) {
                androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.Close, "Clear")
            }
        },
        shape = shape,
        colors = androidx.compose.material3.TextFieldDefaults.colors(
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
            unfocusedContainerColor = container,
            focusedContainerColor = container,
            focusedTextColor = ink, unfocusedTextColor = ink,
            focusedPlaceholderColor = soft, unfocusedPlaceholderColor = soft,
            focusedLeadingIconColor = soft, unfocusedLeadingIconColor = soft,
            focusedTrailingIconColor = soft, unfocusedTrailingIconColor = soft,
        ),
    )
}


/** The soft accent gradient behind every screen (tabs and settings alike). */
@Composable
fun appGradient(): androidx.compose.ui.graphics.Brush {
    val cs = MaterialTheme.colorScheme
    return androidx.compose.ui.graphics.Brush.verticalGradient(
        0f to cs.primary.copy(alpha = 0.16f).compositeOver(cs.background),
        0.35f to cs.tertiary.copy(alpha = 0.05f).compositeOver(cs.background),
        1f to cs.background,
    )
}

/**
 * Settings screens: draws the same gradient as the main tabs and lets it show through
 * their own (otherwise solid) backgrounds and top bars.
 */
@Composable
fun GradientScreen(content: @Composable () -> Unit) {
    val cs = MaterialTheme.colorScheme
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().background(appGradient())) {
        MaterialTheme(
            colorScheme = cs.copy(background = Color.Transparent, surface = Color.Transparent),
            typography = MaterialTheme.typography, shapes = MaterialTheme.shapes,
        ) {
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides cs.onBackground) { content() }
        }
    }
}
