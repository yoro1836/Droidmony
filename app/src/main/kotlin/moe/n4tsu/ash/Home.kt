package moe.n4tsu.ash

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.*
import moe.n4tsu.ash.ui.*
import droidmony.Settings
import kotlinx.coroutines.*

/** Droidmony's own pages. They have a process of their own, so that neither side can take the other down. */
class Home : ComponentActivity() {
    private lateinit var live: Live
    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved); enableEdgeToEdge(); live = live(this); Installer.ready(this); Installer.tidy(this); val targeted = page(intent)
        if (saved == null) lifecycleStart(targeted)
        setContent { Theme { CompositionLocalProvider(LocalLive provides live) { androidx.compose.material3.Surface(color = MaterialTheme.colorScheme.surfaceContainer) { Pages() } } } }
    }
    override fun onNewIntent(i: android.content.Intent) { super.onNewIntent(i); page(i) }
    /** From a notification or launcher shortcut: to the page that was asked for. True when this launch targets a specific page. */
    private var wanted by mutableStateOf<String?>(null)
    private fun page(i: android.content.Intent): Boolean {
        var hit = false
        if (i.action == ACTION_SETTINGS || i.getStringExtra("page") == "settings") { i.action = null; i.removeExtra("page"); wanted = "settings"; hit = true }
        if (i.getStringExtra("page") == "jobs") { i.removeExtra("page"); wanted = Installer.jobs.firstOrNull { it.big }?.let { "job/${it.number}" }; hit = true }
        if (i.getStringExtra("page") == "update") { i.removeExtra("page"); if (live.updates.isNotEmpty()) live.news = true else MainScope().launch { live.check(true) }; hit = true }
        i.getStringExtra("route")?.takeIf { Regex("device/[a-z0-9-]+(/[a-z]+)?").matches(it) }?.let { i.removeExtra("route"); wanted = it; hit = true }
        return hit
    }
    /** Sees the window's touches before the pages do; true: they are not for the pages (Practice.kt). */
    var first: ((android.view.MotionEvent) -> Boolean)? = null; private var away = false
    override fun dispatchTouchEvent(e: android.view.MotionEvent): Boolean { val mine = first?.invoke(e) == true; if (!mine) { away = false; return super.dispatchTouchEvent(e) }
        if (!away) { away = true; val c = android.view.MotionEvent.obtain(e); c.action = android.view.MotionEvent.ACTION_CANCEL; super.dispatchTouchEvent(c); c.recycle() }; return true }
    private var front by mutableStateOf(false)
    override fun onStart() { super.onStart(); front = true }
    override fun onStop() { super.onStop(); front = false }

    /** The user can have the last device start together with Droidmony; once for each start of the app, so that leaving HarmonyOS leads here and not back. */
    private fun lifecycleStart(skipAuto: Boolean = false) { if (started) return; started = true; Journal.notePackage(this); if (Store.app(this).on(Settings.CHECK)) MainScope().launch { live.check(false) }; if (skipAuto) return; MainScope().launch(Dispatchers.IO) { if (Store.app(this@Home).on(Settings.AUTOSTART) && Store.running().isEmpty()) { val id = Store.last(this@Home); if (Store.installed(this@Home, id)) withContext(Dispatchers.Main) { live.start(id) } } } }

    @Composable private fun Pages() {
        LaunchedEffect(front) { if (front) live.watch() }
        // a route per page: "", "app", "device/ID", "device/ID/logs" ...
        val stack = rememberSaveable(saver = listSaver({ it.toList() }, { mutableStateListOf(*it.toTypedArray()) })) { mutableStateListOf(if (Store.app(this).on(Settings.SETUP)) "" else "setup") }; val hold = rememberSaveableStateHolder()
        val back = { if (stack.size > 1) { hold.removeState(stack.last()); stack.removeAt(stack.size - 1) } }; val open = { r: String -> if (stack.last() != r) stack.add(r) }
        var tab by rememberSaveable { mutableIntStateOf(0) }; LaunchedEffect(wanted) { wanted?.let { w -> wanted = null; while (stack.size > 1) hold.removeState(stack.removeAt(stack.size - 1)); if (w == "settings") { tab = 1 } else { val p = w.split('/'); if (p[0] == "device" && p.size > 2) open("device/${p[1]}"); open(w) } } }
        if (live.news && stack[0] != "setup") UpdateDialog(live.updates) { live.news = false; Updates.quiet(this) }
        BackHandler(stack.size == 1 && tab == 1 && stack[0] == "") { tab = 0 }
        var pulled by remember { mutableFloatStateOf(0f) }
        PredictiveBackHandler(stack.size > 1) { p -> try { p.collect { pulled = it.progress }; back() } finally { pulled = 0f } }
        val m = MaterialTheme.motionScheme; val space = m.defaultSpatialSpec<androidx.compose.ui.unit.IntOffset>(); val fade = m.defaultEffectsSpec<Float>()
        AnimatedContent(stack.toList(), transitionSpec = { val s = if (targetState.size >= initialState.size) 1 else -1; (slideInHorizontally(space) { s * it / 4 } + fadeIn(fade)) togetherWith (slideOutHorizontally(space) { -s * it / 4 } + fadeOut(fade)) }, contentKey = { it.last() }, label = "page") { st ->
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.graphicsLayerPulled { pulled }) { hold.SaveableStateProvider(st.last()) { val w = st.last().split('/'); val id = w.getOrElse(1) { "" }
                val d = live.device(id)
                when { w[0] == "" -> Tabs(tab, { tab = it }, open); w[0] == "licenses" -> LicensesPage(back, open); w[0] == "license" -> LicensePage(id, back); w[0] == "processes" -> ProcessPage(back)
                    w[0] == "setup" -> { val first = stack.first() == "setup"; val done = { Store.app(this@Home, Settings.SETUP, "1"); if (first) stack[0] = "" else back() }; SetupPage(first, done, if (live.known && live.devices.isEmpty() && Installer.jobs.isEmpty()) ({ done(); open("new") }) else null) }
                    w[0] == "packages" -> PackagesPage(back) { k -> open("new/pkg/$k") }
                    w[0] == "new" -> CreatePage(if (id == "pkg") null else live.device(id), back, if (id == "pkg") w.getOrNull(2) else null) { j -> back(); open("job/${j.number}") }
                    w[0] == "job" -> { val j = Installer.jobs.firstOrNull { "${it.number}" == id }; if (j == null) LaunchedEffect(Unit) { if (stack.last() == st.last()) back() } else if (j.apps) live.device(j.device!!)?.let { PreloadPage(it, back) } else JobPage(j, back) { r -> back(); open(r) } }
                    d == null -> LaunchedEffect(live.devices) { if (live.devices.isNotEmpty() && stack.last() == st.last()) { while (stack.size > 1) stack.removeAt(stack.size - 1) } }
                    else -> when (w.getOrNull(2)) { null -> DevicePage(d, back, open); "speed" -> SpeedPage(d, back); "net" -> NetPage(d, back); "apps" -> if (w.getOrNull(3) == "more") PreloadPage(d, back) else AppsPage(d, back) { open("device/${d.id}/apps/more") }; "logs" -> LogsPage(d, back); "files" -> FilesPage(d, back); "about" -> w.getOrNull(3)?.toIntOrNull()?.let { UpgradePage(d, it, back) } ?: AboutPage(d, back) { open("device/$id/about/$it") }; "system" -> SystemPage(d, back) { open("device/$id/$it") }; "para" -> ParametersPage(d, back); "shell" -> ShellPage(d, back) } } } }
        }
    }

    @Composable private fun Tabs(tab: Int, set: (Int) -> Unit, open: (String) -> Unit) = androidx.compose.foundation.layout.Column {
        val hold = rememberSaveableStateHolder(); val fade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>(); val below = androidx.compose.foundation.layout.WindowInsets.navigationBars.only(androidx.compose.foundation.layout.WindowInsetsSides.Bottom)
        AnimatedContent(tab, androidx.compose.ui.Modifier.weight(1f).consumeWindowInsets(below), transitionSpec = { fadeIn(fade) togetherWith fadeOut(fade) }, label = "tab") { k -> hold.SaveableStateProvider(k) { if (k == 0) ContainersPage(open) else SettingsPage(open) } }
        ShortNavigationBar { for ((k, i, n) in listOf(Triple(0, R.drawable.ic_layers, t(R.string.containers)), Triple(1, R.drawable.ic_settings, t(R.string.settings)))) ShortNavigationBarItem(tab == k, { set(k) }, { Sign(i) }, { androidx.compose.material3.Text(n) }) }
    }

    /** What HarmonyOS needs Android's leave for, asked for by the page where it is switched on. */
    fun ask(vararg p: String) { val n = p.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }; if (n.isNotEmpty()) { asked = android.os.SystemClock.uptimeMillis(); requestPermissions(n.toTypedArray(), 1) } }
    private var asked = 0L
    /** Refused twice, Android asks no more and answers at once: then only its settings can change it. */
    override fun onRequestPermissionsResult(code: Int, p: Array<String>, r: IntArray) { super.onRequestPermissionsResult(code, p, r); if (p.isNotEmpty() && r.all { it != PackageManager.PERMISSION_GRANTED } && p.none { shouldShowRequestPermissionRationale(it) } && android.os.SystemClock.uptimeMillis() - asked < 400) Limits.details(this) }
    companion object { const val ACTION_SETTINGS = "moe.n4tsu.ash.SETTINGS"; private var shared: Live? = null; fun live(c: android.content.Context) = shared ?: Live(c.applicationContext).also { shared = it }; private var started = false }
}
