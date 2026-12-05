package com.launcher.pro

import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.View
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap

data class AppItem(val label: String, val pkg: String, val cls: String, val icon: ImageBitmap)

enum class Overlay { None, Drawer, Recents, Settings }

sealed class Cell {
    data class A(val app: AppItem) : Cell()
    data class F(val name: String, val apps: List<AppItem>) : Cell()
}

object AppRepo {
    fun load(ctx: Context): List<AppItem> {
        val pm = ctx.packageManager
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(i, 0)
            .filter { it.activityInfo.packageName != ctx.packageName }
            .map {
                AppItem(
                    it.loadLabel(pm).toString(),
                    it.activityInfo.packageName,
                    it.activityInfo.name,
                    it.loadIcon(pm).toBitmap(160, 160).asImageBitmap()
                )
            }
            .sortedBy { it.label.lowercase() }
    }
}

/** Every customizable value lives here. Animation speed multiplies ALL durations via d(). */
class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("launcher_cfg", Context.MODE_PRIVATE)

    var speed by mutableFloatStateOf(sp.getFloat("speed", 1f))
    var columns by mutableIntStateOf(sp.getInt("columns", 4))
    var iconSize by mutableFloatStateOf(sp.getFloat("iconSize", 54f))
    var iconCorner by mutableFloatStateOf(sp.getFloat("iconCorner", 28f))
    var glass by mutableFloatStateOf(sp.getFloat("glass", 0.16f))
    var blur by mutableIntStateOf(sp.getInt("blur", 60))
    var tilt by mutableFloatStateOf(sp.getFloat("tilt", 28f))
    var labels by mutableStateOf(sp.getBoolean("labels", true))
    var accent by mutableLongStateOf(sp.getLong("accent", 0xFF00E5FF))
    var folders by mutableStateOf(parseFolders(sp.getString("folders", "") ?: ""))
    var dock by mutableStateOf(split(sp.getString("dock", "")))
    var recents by mutableStateOf(split(sp.getString("recents", "")))

    fun d(ms: Int): Int = (ms / speed).toInt().coerceAtLeast(1)

    fun save() {
        sp.edit()
            .putFloat("speed", speed).putInt("columns", columns)
            .putFloat("iconSize", iconSize).putFloat("iconCorner", iconCorner)
            .putFloat("glass", glass).putInt("blur", blur).putFloat("tilt", tilt)
            .putBoolean("labels", labels).putLong("accent", accent)
            .apply()
    }

    fun saveLists() {
        sp.edit()
            .putString("folders", folders.entries.joinToString(";") { it.key + ":" + it.value.joinToString(",") })
            .putString("dock", dock.joinToString(","))
            .putString("recents", recents.joinToString(","))
            .apply()
    }

    private fun split(s: String?) = (s ?: "").split(",").filter { it.isNotBlank() }
    private fun parseFolders(s: String): Map<String, List<String>> =
        s.split(";").filter { it.contains(":") }.associate {
            it.substringBefore(":") to it.substringAfter(":").split(",").filter { p -> p.isNotBlank() }
        }
}

class LauncherState(private val ctx: Context) {
    val prefs = Prefs(ctx)
    var apps by mutableStateOf(emptyList<AppItem>())
    var overlay by mutableStateOf(Overlay.None)
    var openFolder by mutableStateOf<String?>(null)
    var menuApp by mutableStateOf<AppItem?>(null)
    var homeTick by mutableIntStateOf(0)
    var pageBlur by mutableIntStateOf(0)

    val byPkg: Map<String, AppItem> get() = apps.associateBy { it.pkg }

    fun goHome() {
        overlay = Overlay.None; openFolder = null; menuApp = null; homeTick++
    }

    fun dockApps(): List<AppItem> {
        val m = byPkg
        val chosen = prefs.dock.mapNotNull { m[it] }
        if (chosen.isNotEmpty()) return chosen.take(4)
        val keys = listOf("dialer", "phone", "mms", "messag", "chrome", "browser", "camera")
        val guess = keys.mapNotNull { k -> apps.firstOrNull { it.pkg.contains(k) } }.distinct()
        return (guess + apps).distinct().take(4)
    }

    fun gridCells(): List<Cell> {
        val dockPk = dockApps().map { it.pkg }.toSet()
        val inFolder = prefs.folders.values.flatten().toSet()
        val m = byPkg
        val fs = prefs.folders.mapNotNull { (n, l) ->
            val a = l.mapNotNull { m[it] }
            if (a.isEmpty()) null else Cell.F(n, a)
        }
        val rest = apps.filter { it.pkg !in dockPk && it.pkg !in inFolder }.map { Cell.A(it) }
        return fs + rest
    }

    fun recentApps(): List<AppItem> = prefs.recents.mapNotNull { byPkg[it] }
    fun removeRecent(pkg: String) { prefs.recents = prefs.recents - pkg; prefs.saveLists() }
    fun clearRecents() { prefs.recents = emptyList(); prefs.saveLists() }

    fun toggleDock(pkg: String) {
        val cur = dockApps().map { it.pkg }
        prefs.dock = if (pkg in cur) cur - pkg else (cur + pkg).takeLast(4)
        prefs.saveLists()
    }

    fun addToFolder(pkg: String, name: String) {
        val m = prefs.folders.mapValues { it.value - pkg }.toMutableMap()
        m[name] = (m[name] ?: emptyList()) + pkg
        prefs.folders = m.filterValues { it.isNotEmpty() }
        prefs.saveLists()
    }

    fun removeFromFolder(pkg: String) {
        prefs.folders = prefs.folders.mapValues { it.value - pkg }.filterValues { it.isNotEmpty() }
        prefs.saveLists()
    }

    fun newFolderName(): String {
        var n = 1
        while ("Folder $n" in prefs.folders) n++
        return "Folder $n"
    }

    fun launch(app: AppItem, view: View, r: Rect) {
        prefs.recents = (listOf(app.pkg) + prefs.recents.filter { it != app.pkg }).take(10)
        prefs.saveLists()
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(ComponentName(app.pkg, app.cls))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        try {
            val opts = ActivityOptions.makeScaleUpAnimation(
                view, r.left.toInt(), r.top.toInt(), r.width.toInt(), r.height.toInt()
            )
            ctx.startActivity(intent, opts.toBundle())
        } catch (e: Exception) {
            try { ctx.startActivity(intent) } catch (_: Exception) {}
        }
    }

    fun appInfo(app: AppItem) {
        ctx.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.pkg}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    fun uninstall(app: AppItem) {
        ctx.startActivity(
            Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.pkg}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
