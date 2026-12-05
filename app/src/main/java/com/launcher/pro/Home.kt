package com.launcher.pro

import android.app.WallpaperManager
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs

@Composable
fun HomeScreen(st: LauncherState, launch: (AppItem, androidx.compose.ui.geometry.Rect) -> Unit) {
    val p = st.prefs
    val ctx = LocalContext.current
    val view = LocalView.current
    val cells = remember(st.apps, p.folders, p.dock) { st.gridCells() }
    val perPage = p.columns * 5
    val pages = remember(cells, perPage) { cells.chunked(perPage).ifEmpty { listOf(emptyList()) } }
    val pager = rememberPagerState(initialPage = 1, pageCount = { pages.size + 1 })

    LaunchedEffect(st.homeTick) {
        if (st.homeTick > 0) pager.animateScrollToPage(1, animationSpec = tween(p.d(500)))
    }
    // Live wallpaper parallax + cinematic blur on the widget page
    LaunchedEffect(pager) {
        snapshotFlow { pager.currentPage + pager.currentPageOffsetFraction }.collect { pos ->
            val x = (pos / (pager.pageCount - 1).coerceAtLeast(1)).coerceIn(0f, 1f)
            try { WallpaperManager.getInstance(ctx).setWallpaperOffsets(view.windowToken, x, 0.5f) } catch (_: Exception) {}
            st.pageBlur = (((1f - pos.coerceIn(0f, 1f)) * p.blur).toInt() / 4) * 4
        }
    }

    Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(onLongPress = { st.overlay = Overlay.Settings }, onDoubleTap = { st.overlay = Overlay.Recents })
            }
            .pointerInput(Unit) {
                var total = 0f
                detectVerticalDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = {
                        if (total < -120f) st.overlay = Overlay.Drawer
                        else if (total > 180f) st.overlay = Overlay.Recents
                    },
                    onVerticalDrag = { _, d -> total += d }
                )
            }
    ) {
        // darkening scrim on the widget page
        Box(Modifier.fillMaxSize().graphicsLayer {
            alpha = (1f - (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, 1f)) * 0.6f
        }.background(Color.Black))

        HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1) { page ->
            Box(Modifier.fillMaxSize().graphicsLayer {
                val off = (pager.currentPage - page) + pager.currentPageOffsetFraction
                val a = abs(off).coerceIn(0f, 1f)
                cameraDistance = 16f * density
                transformOrigin = TransformOrigin(if (off > 0) 1f else 0f, 0.5f)
                rotationY = off * p.tilt
                alpha = 1f - a * 0.55f
                scaleX = 1f - a * 0.1f; scaleY = scaleX
            }) {
                if (page == 0) WidgetsPage(st, launch)
                else HomePage(pages[page - 1], st, launch)
            }
        }

        Column(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            SearchPill(st)
            Spacer(Modifier.height(12.dp))
            PageDots(pager.pageCount, pager.currentPage + pager.currentPageOffsetFraction, Color(p.accent))
            Spacer(Modifier.height(12.dp))
            Dock(st, launch)
        }
    }
}

@Composable
fun HomePage(cells: List<Cell>, st: LauncherState, launch: (AppItem, androidx.compose.ui.geometry.Rect) -> Unit) {
    val p = st.prefs
    Column(
        Modifier.fillMaxSize().statusBarsPadding().padding(start = 8.dp, end = 8.dp, top = 24.dp, bottom = 210.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        cells.chunked(p.columns).forEachIndexed { r, row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEachIndexed { c, cell ->
                    val idx = r * p.columns + c
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        when (cell) {
                            is Cell.A -> AppIcon(cell.app, p, idx, onOpen = { launch(cell.app, it) }, onLong = { st.menuApp = cell.app })
                            is Cell.F -> FolderIcon(cell, p, idx) { st.openFolder = cell.name }
                        }
                    }
                }
                repeat(p.columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
fun FolderIcon(f: Cell.F, p: Prefs, index: Int, onClick: () -> Unit) {
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(minOf(index, 20) * p.d(28).toLong())
        enter.animateTo(1f, spring(0.55f, 260f))
    }
    Column(
        Modifier.graphicsLayer { scaleX = enter.value; scaleY = enter.value; alpha = enter.value }
            .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) { onClick() }
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val s = p.iconSize.dp
        Column(
            Modifier.size(s).glass(p, RoundedCornerShape(p.iconCorner.toInt().coerceIn(0, 50))).padding(5.dp),
            verticalArrangement = Arrangement.SpaceEvenly
        ) {
            f.apps.take(9).chunked(3).forEach { r ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    r.forEach { Image(it.icon, null, Modifier.size((p.iconSize / 4).dp).clip(RoundedCornerShape(30))) }
                }
            }
        }
        if (p.labels) Text(f.name, color = Color.White, fontSize = 11.sp, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
fun SearchPill(st: LauncherState) {
    val p = st.prefs
    val glow by rememberInfiniteTransition(label = "pill").animateFloat(
        0.9f, 1.04f, infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "g"
    )
    Row(
        Modifier.graphicsLayer { scaleX = glow; scaleY = glow }
            .height(44.dp).width(150.dp)
            .glass(p, CircleShape).neonBorder(Color(p.accent), 22.dp)
            .clickable { st.overlay = Overlay.Drawer },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Default.Search, null, tint = Color.White, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("Search", color = Color.White, fontSize = 14.sp)
    }
}

@Composable
fun PageDots(count: Int, pos: Float, accent: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(count) { i ->
            val near = (1f - abs(pos - i)).coerceIn(0f, 1f)
            Box(
                Modifier.height(6.dp).width((6 + 14 * near).dp).clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.35f + 0.65f * near))
                    .background(accent.copy(alpha = 0.5f * near))
            )
        }
    }
}

@Composable
fun Dock(st: LauncherState, launch: (AppItem, androidx.compose.ui.geometry.Rect) -> Unit) {
    val p = st.prefs
    val dock = remember(st.apps, p.dock) { st.dockApps() }
    Row(
        Modifier.padding(horizontal = 14.dp).fillMaxWidth().glass(p, RoundedCornerShape(34.dp)).padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically
    ) {
        dock.forEachIndexed { i, a ->
            AppIcon(a, p, i, showLabel = false, onOpen = { launch(a, it) }, onLong = { st.menuApp = a })
        }
    }
}

@Composable
fun WidgetsPage(st: LauncherState, launch: (AppItem, androidx.compose.ui.geometry.Rect) -> Unit) {
    val p = st.prefs
    val ctx = LocalContext.current
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    var battery by remember { mutableFloatStateOf(0.5f) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val lvl = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val sc = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            if (lvl >= 0) battery = lvl / sc.toFloat()
            delay(1000)
        }
    }
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, tween(p.d(700), easing = FastOutSlowInEasing)) }
    val accent = Color(p.accent)

    Column(
        Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 18.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Clock card
        Column(
            Modifier.fillMaxWidth().graphicsLayer { alpha = enter.value; translationY = (1f - enter.value) * 80f }
                .glass(p, RoundedCornerShape(30.dp)).padding(22.dp)
        ) {
            AnimatedContent(
                targetState = now.format(DateTimeFormatter.ofPattern("HH:mm")),
                transitionSpec = {
                    (slideInVertically(tween(p.d(400))) { it } + fadeIn(tween(p.d(400)))) togetherWith
                        (slideOutVertically(tween(p.d(400))) { -it } + fadeOut(tween(p.d(300))))
                }, label = "clock"
            ) { t -> Text(t, color = Color.White, fontSize = 64.sp, fontWeight = FontWeight.Light) }
            Text(now.format(DateTimeFormatter.ofPattern("EEEE, d MMMM")), color = accent, fontSize = 15.sp)
        }
        // Battery ring + recents row
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            val bat by animateFloatAsState(battery, tween(p.d(900)), label = "bat")
            Box(
                Modifier.weight(1f).height(150.dp).graphicsLayer { alpha = enter.value; translationY = (1f - enter.value) * 120f }
                    .glass(p, RoundedCornerShape(30.dp)), contentAlignment = Alignment.Center
            ) {
                androidx.compose.foundation.Canvas(Modifier.size(96.dp)) {
                    val sw = 9.dp.toPx()
                    drawArc(Color.White.copy(0.15f), -90f, 360f, false, style = Stroke(sw, cap = StrokeCap.Round), size = Size(size.width, size.height))
                    drawArc(accent, -90f, 360f * bat, false, style = Stroke(sw, cap = StrokeCap.Round), size = Size(size.width, size.height))
                }
                Text("${(bat * 100).toInt()}%", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Medium)
            }
            Column(
                Modifier.weight(1f).height(150.dp).graphicsLayer { alpha = enter.value; translationY = (1f - enter.value) * 160f }
                    .glass(p, RoundedCornerShape(30.dp)).padding(14.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Recent", color = accent, fontSize = 13.sp)
                val r = st.recentApps().take(4)
                if (r.isEmpty()) Text("Nothing yet", color = Color.White.copy(0.6f), fontSize = 12.sp)
                else r.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { a ->
                            Image(a.icon, a.label, Modifier.size(34.dp).clip(RoundedCornerShape(30)).clickable { launch(a, androidx.compose.ui.geometry.Rect.Zero) })
                        }
                    }
                }
            }
        }
    }
}
