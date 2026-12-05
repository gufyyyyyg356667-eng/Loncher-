package com.launcher.pro

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.abs

typealias Launch = (AppItem, Rect) -> Unit

@Composable
fun Overlays(st: LauncherState, launch: Launch) {
    val p = st.prefs
    val enter = fadeIn(tween(p.d(300))) + slideInVertically(tween(p.d(500), easing = FastOutSlowInEasing)) { it / 4 } + scaleIn(tween(p.d(500)), 0.94f)
    val exit = fadeOut(tween(p.d(250))) + slideOutVertically(tween(p.d(350))) { it / 6 } + scaleOut(tween(p.d(350)), 0.96f)
    AnimatedVisibility(st.overlay == Overlay.Drawer, enter = enter, exit = exit) { DrawerOverlay(st, launch) }
    AnimatedVisibility(st.overlay == Overlay.Recents, enter = fadeIn(tween(p.d(350))) + scaleIn(tween(p.d(450)), 1.12f), exit = fadeOut(tween(p.d(250))) + scaleOut(tween(p.d(300)), 0.9f)) { RecentsOverlay(st, launch) }
    AnimatedVisibility(
        st.overlay == Overlay.Settings,
        enter = slideInHorizontally(tween(p.d(450), easing = FastOutSlowInEasing)) { it } + fadeIn(tween(p.d(300))),
        exit = slideOutHorizontally(tween(p.d(350))) { it } + fadeOut(tween(p.d(250)))
    ) { SettingsOverlay(st) }
    FolderOverlay(st, launch)
    MenuOverlay(st)
}

@Composable
fun DrawerOverlay(st: LauncherState, launch: Launch) {
    val p = st.prefs
    var q by remember { mutableStateOf("") }
    val list = remember(st.apps, q) { if (q.isBlank()) st.apps else st.apps.filter { it.label.contains(q, true) } }
    Column(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xE6070712), Color(0xF2000000))))
            .statusBarsPadding().imePadding()
    ) {
        TextField(
            value = q, onValueChange = { q = it }, singleLine = true,
            placeholder = { Text("Search apps", color = Color.White.copy(0.5f)) },
            leadingIcon = { Icon(Icons.Default.Search, null, tint = Color(p.accent)) },
            shape = RoundedCornerShape(28.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { list.firstOrNull()?.let { launch(it, Rect.Zero) } }),
            colors = TextFieldDefaults.colors(
                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                focusedContainerColor = Color.White.copy(0.12f), unfocusedContainerColor = Color.White.copy(0.08f),
                focusedTextColor = Color.White, unfocusedTextColor = Color.White, cursorColor = Color(p.accent)
            ),
            modifier = Modifier.fillMaxWidth().padding(16.dp)
        )
        LazyVerticalGrid(
            GridCells.Fixed(p.columns), contentPadding = PaddingValues(8.dp, 0.dp, 8.dp, 100.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(list, key = { _, a -> a.pkg }) { i, a ->
                Box(contentAlignment = Alignment.Center) {
                    AppIcon(a, p, i, onOpen = { launch(a, it) }, onLong = { st.menuApp = a })
                }
            }
        }
    }
}

@Composable
fun RecentsOverlay(st: LauncherState, launch: Launch) {
    val p = st.prefs
    val list = st.recentApps()
    val pager = rememberPagerState(pageCount = { list.size })
    Box(Modifier.fillMaxSize().background(Color(0x99000000)).pointerInput(Unit) { detectTapGestures { st.overlay = Overlay.None } }) {
        if (list.isEmpty()) {
            Text("No recent apps", color = Color.White.copy(0.7f), fontSize = 16.sp, modifier = Modifier.align(Alignment.Center))
        } else {
            HorizontalPager(
                pager, Modifier.fillMaxSize().padding(vertical = 110.dp),
                contentPadding = PaddingValues(horizontal = 70.dp), pageSpacing = (-24).dp,
                key = { list.getOrNull(it)?.pkg ?: it }
            ) { page -> list.getOrNull(page)?.let { RecentCard(it, page, pager, st, launch) } }
        }
        Box(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 28.dp).size(52.dp)
                .glass(p, CircleShape).clickable { st.clearRecents(); st.overlay = Overlay.None },
            contentAlignment = Alignment.Center
        ) { Icon(Icons.Default.Close, "Clear all", tint = Color.White) }
    }
}

@Composable
fun RecentCard(app: AppItem, page: Int, pager: androidx.compose.foundation.pager.PagerState, st: LauncherState, open: Launch) {
    val p = st.prefs
    val scope = rememberCoroutineScope()
    val oy = remember { Animatable(0f) }
    var h by remember { mutableFloatStateOf(1f) }
    var bounds by remember { mutableStateOf(Rect.Zero) }
    Box(
        Modifier.fillMaxSize()
            .onSizeChanged { h = it.height.toFloat() }
            .onGloballyPositioned { bounds = it.boundsInWindow() }
            .graphicsLayer {
                val off = (pager.currentPage - page) + pager.currentPageOffsetFraction
                val a = abs(off).coerceIn(0f, 1.5f)
                cameraDistance = 14f * density
                rotationY = off * 38f
                scaleX = 1f - a * 0.14f; scaleY = scaleX
                translationY = oy.value
                alpha = (1f - a * 0.35f) * (1f + oy.value / (h * 1.2f)).coerceIn(0f, 1f)
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        scope.launch {
                            if (oy.value < -h * 0.22f) {
                                oy.animateTo(-h * 1.3f, tween(p.d(260)))
                                st.removeRecent(app.pkg)
                            } else oy.animateTo(0f, spring(0.55f, 300f))
                        }
                    },
                    onVerticalDrag = { c, d -> c.consume(); scope.launch { oy.snapTo((oy.value + d).coerceAtMost(0f)) } }
                )
            }
            .glass(p, RoundedCornerShape(32.dp))
            .clickable { open(app, bounds) }
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(app.icon, null, Modifier.size(30.dp).clip(RoundedCornerShape(30)))
            Spacer(Modifier.width(10.dp))
            Text(app.label, color = Color.White, fontSize = 15.sp, maxLines = 1)
        }
        Image(app.icon, app.label, Modifier.align(Alignment.Center).size(110.dp).clip(RoundedCornerShape(p.iconCorner.toInt().coerceIn(0, 50))))
    }
}

@Composable
fun FolderOverlay(st: LauncherState, launch: Launch) {
    val p = st.prefs
    val name = st.openFolder
    var last by remember { mutableStateOf("") }
    if (name != null) last = name
    val sc by animateFloatAsState(if (name != null) 1f else 0.7f, spring(0.6f, 350f), label = "fsc")
    AnimatedVisibility(name != null, enter = fadeIn(tween(p.d(250))), exit = fadeOut(tween(p.d(200)))) {
        val apps = p.folders[last]?.mapNotNull { st.byPkg[it] } ?: emptyList()
        Box(
            Modifier.fillMaxSize().background(Color(0x88000000))
                .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) { st.openFolder = null }
        ) {
            Column(
                Modifier.align(Alignment.Center).padding(24.dp)
                    .graphicsLayer { scaleX = sc; scaleY = sc }
                    .glass(p, RoundedCornerShape(36.dp)).padding(20.dp)
                    .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) {},
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(last, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(14.dp))
                apps.chunked(p.columns.coerceAtMost(4)).forEachIndexed { r, row ->
                    Row {
                        row.forEachIndexed { c, a ->
                            AppIcon(a, p, r * 4 + c, onOpen = { launch(a, it) }, onLong = { st.menuApp = a })
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MenuOverlay(st: LauncherState) {
    val p = st.prefs
    val app = st.menuApp
    var last by remember { mutableStateOf<AppItem?>(null) }
    if (app != null) last = app
    val sc by animateFloatAsState(if (app != null) 1f else 0.8f, spring(0.55f, 400f), label = "msc")
    AnimatedVisibility(app != null, enter = fadeIn(tween(p.d(200))), exit = fadeOut(tween(p.d(150)))) {
        val a = last ?: return@AnimatedVisibility
        val inDock = a.pkg in st.dockApps().map { it.pkg }
        val folder = p.folders.entries.firstOrNull { a.pkg in it.value }?.key
        fun row(label: String, action: () -> Unit) = label to action
        val rows = buildList {
            add(row(if (inDock) "Remove from dock" else "Add to dock") { st.toggleDock(a.pkg) })
            if (folder != null) add(row("Remove from \"$folder\"") { st.removeFromFolder(a.pkg) })
            p.folders.keys.filter { it != folder }.forEach { f -> add(row("Move to \"$f\"") { st.addToFolder(a.pkg, f) }) }
            add(row("New folder") { st.addToFolder(a.pkg, st.newFolderName()) })
            add(row("App info") { st.appInfo(a) })
            add(row("Uninstall") { st.uninstall(a) })
        }
        Box(
            Modifier.fillMaxSize().background(Color(0x99000000))
                .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) { st.menuApp = null }
        ) {
            Column(
                Modifier.align(Alignment.Center).padding(32.dp).graphicsLayer { scaleX = sc; scaleY = sc }
                    .glass(p, RoundedCornerShape(28.dp)).padding(vertical = 12.dp)
            ) {
                Text(a.label, color = Color(p.accent), fontSize = 16.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
                rows.forEach { (label, action) ->
                    Text(
                        label, color = Color.White, fontSize = 15.sp,
                        modifier = Modifier.fillMaxWidth().clickable { action(); st.menuApp = null }.padding(horizontal = 24.dp, vertical = 12.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun SettingsOverlay(st: LauncherState) {
    val p = st.prefs
    val accent = Color(p.accent)
    @Composable
    fun SliderRow(title: String, value: Float, range: ClosedFloatingPointRange<Float>, steps: Int = 0, fmt: (Float) -> String, onChange: (Float) -> Unit) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(title, color = Color.White, fontSize = 14.sp)
                Text(fmt(value), color = accent, fontSize = 14.sp)
            }
            Slider(
                value, onChange, valueRange = range, steps = steps, onValueChangeFinished = { p.save() },
                colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent, inactiveTrackColor = Color.White.copy(0.2f))
            )
        }
    }
    Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xF2070712), Color(0xFA000000)))).statusBarsPadding()
    ) {
        Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Customize", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Light, modifier = Modifier.weight(1f))
            Icon(Icons.Default.Close, "Close", tint = Color.White, modifier = Modifier.clip(CircleShape).clickable { st.overlay = Overlay.None }.padding(6.dp))
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 80.dp)) {
            item { SliderRow("Animation speed", p.speed, 0.4f..2.5f, fmt = { "%.1fx".format(it) }) { p.speed = it } }
            item { SliderRow("Grid columns", p.columns.toFloat(), 3f..6f, steps = 2, fmt = { it.toInt().toString() }) { p.columns = it.toInt() } }
            item { SliderRow("Icon size", p.iconSize, 36f..72f, fmt = { "${it.toInt()}dp" }) { p.iconSize = it } }
            item { SliderRow("Icon roundness", p.iconCorner, 0f..50f, fmt = { "${it.toInt()}%" }) { p.iconCorner = it } }
            item { SliderRow("Glass opacity", p.glass, 0.05f..0.4f, fmt = { "%.2f".format(it) }) { p.glass = it } }
            item { SliderRow("Background blur", p.blur.toFloat(), 0f..120f, fmt = { it.toInt().toString() }) { p.blur = it.toInt() } }
            item { SliderRow("3D page tilt", p.tilt, 0f..60f, fmt = { "${it.toInt()}°" }) { p.tilt = it } }
            item {
                Row(Modifier.fillMaxWidth().padding(20.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Show labels", color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Switch(p.labels, { p.labels = it; p.save() }, colors = SwitchDefaults.colors(checkedTrackColor = accent))
                }
            }
            item {
                Text("Accent color", color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(20.dp, 12.dp, 20.dp, 8.dp))
                Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    listOf(0xFF00E5FF, 0xFFFF2BD6, 0xFF8A5CFF, 0xFF9DFF00, 0xFFFF3B5C).forEach { c ->
                        val sel = p.accent == c
                        val s by animateFloatAsState(if (sel) 1.25f else 1f, spring(0.5f, 400f), label = "chip")
                        Box(
                            Modifier.size(38.dp).graphicsLayer { scaleX = s; scaleY = s }.clip(CircleShape).background(Color(c))
                                .border(if (sel) 3.dp else 0.dp, Color.White, CircleShape)
                                .clickable { p.accent = c; p.save() }
                        )
                    }
                }
            }
        }
    }
}
