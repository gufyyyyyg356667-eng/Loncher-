package com.launcher.pro

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color as AColor
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private lateinit var st: LauncherState

    private val pkgReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) = loadApps()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AColor.TRANSPARENT)
        )
        st = LauncherState(applicationContext)
        registerReceiver(pkgReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED); addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED); addDataScheme("package")
        })
        loadApps()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) { Root(st) { applyBlur(it) } }
        }
    }

    private fun loadApps() {
        lifecycleScope.launch(Dispatchers.Default) {
            val l = AppRepo.load(applicationContext)
            withContext(Dispatchers.Main) { st.apps = l }
        }
    }

    private fun applyBlur(r: Int) {
        if (Build.VERSION.SDK_INT >= 31) try {
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            val a = window.attributes
            if (a.blurBehindRadius != r) { a.blurBehindRadius = r; window.attributes = a }
        } catch (_: Exception) {}
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) st.goHome()
    }

    override fun onDestroy() {
        super.onDestroy()
        try { unregisterReceiver(pkgReceiver) } catch (_: Exception) {}
    }
}

@Composable
fun Root(st: LauncherState, setBlur: (Int) -> Unit) {
    val p = st.prefs
    val view = LocalView.current
    val anyOverlay = st.overlay != Overlay.None || st.openFolder != null || st.menuApp != null
    val target = if (anyOverlay) p.blur else st.pageBlur
    val blur by animateIntAsState(target, tween(p.d(400)), label = "blur")
    LaunchedEffect(blur) { setBlur(blur) }

    BackHandler(anyOverlay) {
        when {
            st.menuApp != null -> st.menuApp = null
            st.openFolder != null -> st.openFolder = null
            else -> st.overlay = Overlay.None
        }
    }
    val launch: Launch = remember {
        { app: AppItem, r: Rect ->
            st.launch(app, view, r)
            st.overlay = Overlay.None; st.openFolder = null
        }
    }
    Box(Modifier.fillMaxSize()) {
        HomeScreen(st, launch)
        Overlays(st, launch)
    }
}
