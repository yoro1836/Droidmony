package moe.n4tsu.ash.ui

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.*
import moe.n4tsu.ash.*
import droidmony.*
import droidmony.State
import kotlinx.coroutines.*

/** What the pages show, looked up once a second while Droidmony is in front. */
class Live(private val c: Context) {
    var devices by mutableStateOf(emptyList<Device>()); private set
    var running by mutableStateOf(emptyMap<String, Int>()); private set
    var states by mutableStateOf(emptyMap<String, State>()); private set
    /** Devices that were just told to start or stop: until the runtime says something itself. */
    private val pending = mutableStateMapOf<String, Pair<Stage, Long>>()
    /** The first look is done: an empty list means that there is none. */
    var known by mutableStateOf(false); private set
    var last by mutableStateOf(""); private set
    var free by mutableLongStateOf(0L); private set
    /** Newer versions of Droidmony, the newest first; whether GitHub was asked; and whether what is new is on the screen. */
    var updates by mutableStateOf(emptyList<Release>()); private set
    enum class Asked { NOT, BUSY, DONE, FAILED }
    var asked by mutableStateOf(Asked.NOT); private set
    var news by mutableStateOf(false)
    /** `wanted`: the user asks. At the start of the app a version that was put off does not come up again by itself. */
    suspend fun check(wanted: Boolean) { if (asked == Asked.BUSY) return; asked = Asked.BUSY
        try { val l = withContext(Dispatchers.IO) { Updates.ask(c) }; updates = l; asked = Asked.DONE; val r = l.firstOrNull() ?: return; if (wanted) news = true else { withContext(Dispatchers.IO) { Updates.tell(c, r) }; if (Store.app(c)[droidmony.Settings.LATER] != "${r.version}") news = true } }
        catch (e: CancellationException) { asked = Asked.NOT; throw e } catch (e: Exception) { android.util.Log.w("msh", "updates", e); asked = Asked.FAILED } }
    val past = mutableStateMapOf<String, List<Meter.Sample>>()
    val sessions = mutableStateMapOf<String, Session>()
    val say = Say(c)
    fun t(@androidx.annotation.StringRes id: Int, vararg x: Any?) = say(id, *x)

    /** Begins when Droidmony comes to the front: what was expected before that is long decided. */
    suspend fun watch() { val at = System.currentTimeMillis(); pending.entries.removeAll { it.value.first == Stage.PREPARE && at - it.value.second > 1500 }; var k = 0; while (true) { look(k++ % 10 == 0); delay(1000) } }
    suspend fun look(all: Boolean = true) {
        val d = if (all || devices.isEmpty()) withContext(Dispatchers.IO) { Store.all(c).also { free = Installer.free(c) } } else devices
        val r = withContext(Dispatchers.IO) { Store.running() }; val s = withContext(Dispatchers.IO) { r.keys.filter { Fleet.valid(it) }.associateWith { Store.watch(c, it); Store.state(c, it) } }
        val now = System.currentTimeMillis(); for ((id, p) in pending.toMap()) if (now - p.second > 15000 || p.first == Stage.PREPARE && s[id]?.stage.let { it != null && it != Stage.OFF } || p.first == Stage.STOPPING && id !in r) pending.remove(id)
        known = true; devices = d; running = r; states = s; for (x in d) if (s[x.id]?.stage == Stage.READY && x.conf[droidmony.Settings.APPS].isNotEmpty()) Installer.first(c, x.id, say); for ((id, x) in s) if (x.stage == Stage.READY || x.stage == Stage.PICTURE) past[id] = ((past[id] ?: emptyList()) + x.meter).takeLast(90)
        for (id in sessions.keys.toList()) if (id !in r) { sessions.remove(id)?.close() }
        if (last.isEmpty()) last = withContext(Dispatchers.IO) { Store.last(c) }
    }
    fun device(id: String) = devices.firstOrNull { it.id == id }
    fun stage(id: String): Stage { pending[id]?.let { return it.first }; val s = states[id] ?: return Stage.OFF; return if (s.stage == Stage.OFF) (if ((running[id] ?: 0) > 0) Stage.STOPPING else Stage.OFF) else s.stage }
    fun on(id: String) = stage(id) != Stage.OFF
    /** HarmonyOS answers commands. */
    fun answers(id: String) = stage(id).let { it == Stage.READY || it == Stage.PICTURE || it == Stage.GRAPHICS }
    fun other(id: String) = devices.firstOrNull { it.id != id && on(it.id) }

    fun set(id: String, k: String, v: String) { val s = Store.change(c, id, k, v); devices = devices.map { if (it.id == id) Device(id, s) else it }; if (k == Settings.CAMERA || k == Settings.LOOK || k == Settings.STRENGTH) if (running.containsKey(id)) Store.colours(c, s) }

    private fun main(id: String) = Intent(c, Main::class.java).putExtra("device", id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    fun start(id: String, menu: Boolean = false) { if (!on(id)) pending[id] = Stage.PREPARE to System.currentTimeMillis(); past.remove(id); last = id; Store.app(c, Settings.LAST, id); c.startActivity(main(id).apply { if (menu) putExtra("menu", true) }) }
    /** A key of the machine itself: power 116, louder 115, quieter 114, back 158. */
    fun key(id: String, code: Int) = c.startActivity(main(id).putExtra("key", code).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION))
    /** Droidmony's keyboard over HarmonyOS: there, or away again. */
    fun keys(id: String) = c.startActivity(main(id).putExtra("keys", true).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION))
    fun page(route: String) = c.startActivity(Intent(c, Home::class.java).putExtra("route", route).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    fun show(id: String) = c.startActivity(main(id))
    fun stop(id: String) { pending[id] = Stage.STOPPING to System.currentTimeMillis(); sessions.remove(id)?.close(); c.startActivity(main(id).putExtra("stop", true).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)) }
    /** One HarmonyOS at a time: the other one is switched off in order first. */
    suspend fun instead(id: String, menu: Boolean) { val o = other(id); if (o != null) { stop(o.id); withTimeoutOrNull(20000) { while (withContext(Dispatchers.IO) { Store.running().containsKey(o.id) }) delay(300) }; delay(700) }; start(id, menu) }
    /** For one that no longer answers: HarmonyOS' process ends without saving anything. */
    suspend fun force(id: String) = withContext(Dispatchers.IO) { val me = c.packageName; for (p in java.io.File("/proc").list() ?: emptyArray()) if (p[0].isDigit() && Store.read(java.io.File("/proc/$p/cmdline")).substringBefore('\u0000') == me) android.os.Process.killProcess(p.toInt()); repeat(5) { Store.kill(id); delay(150) }; java.io.File(Store.folder(c, id), "run/state").delete(); pending.remove(id); look() }
}
