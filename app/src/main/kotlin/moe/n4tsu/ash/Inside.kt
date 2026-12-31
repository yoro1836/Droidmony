package moe.n4tsu.ash

import android.content.Context
import android.os.FileObserver
import android.system.Os
import android.util.Log
import droidmony.*
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors

/**
 * Droidmony's own app in HarmonyOS (folder harmony/): installs packages and changes files of the container it is in. It can do nothing by itself; it asks here. It asks through files in its own data folder, which HarmonyOS
 * shows to no other app: ask/N is a question in JSON, answer/N the answer, data/ holds what goes to and fro. No port, no service that another app of HarmonyOS or Android could call.
 * Because Droidmony signs all packages with one key, another package with the name of this app would get at that folder: only the one that comes with Droidmony is installed under that name.
 */
object Inside {
    const val BUNDLE = "moe.n4tsu.ash.harmony"; private const val ASSET = "harmony.hap"; private const val TEXT = 1 shl 20
    private val worker = Executors.newFixedThreadPool(3) { Thread(it, "msh-inside").apply { isDaemon = true } }
    private var eye: FileObserver? = null; private var seen: File? = null; private var tries = 0; private var next = 0L; private var update: Job? = null; private val jobs = java.util.concurrent.ConcurrentHashMap<Int, Job>(); private val tasks = java.util.concurrent.ConcurrentHashMap<Int, Chores.Task>()

    /** Whether this Droidmony was built with the app. */
    fun here(c: Context) = try { c.assets.open(ASSET).close(); true } catch (e: IOException) { false }
    fun installed(c: Context, id: String) = File(Store.root(c, id), "data/app/el1/bundle/public/$BUNDLE").isDirectory
    private fun unpack(c: Context) = File(c.filesDir, "Droidmony-tools.hap").also { f -> c.assets.open(ASSET).use { i -> f.outputStream().use { i.copyTo(it) } } }
    fun install(c: Context, id: String, say: Say): Job = Installer.hapFiles(c, id, listOf(unpack(c)), say, deleteAfter = true, ours = true)
    /** From Installer, once HarmonyOS has taken it. */
    fun arrived(c: Context, id: String) { Store.change(c, id, Settings.INSIDE, stamp(c)) }
    /** What tells one build of the app from another. */
    private fun stamp(c: Context) = c.assets.open(ASSET).use { i -> val d = java.security.MessageDigest.getInstance("SHA-256"); val b = ByteArray(1 shl 16); while (true) { val n = i.read(b); if (n < 0) break; d.update(b, 0, n) }; d.digest().joinToString("") { "%02x".format(it) }.take(16) }

    /** Asked again and again while HarmonyOS runs. A container that never had it gets it, an installed one is brought up to date, and one that was uninstalled stays away; HarmonyOS takes packages only when its start is complete. */
    @JvmStatic fun follow(c: Context, id: String, started: Boolean) { val ask = File(Store.root(c, id), "data/app/el2/100/base/$BUNDLE/files/door/ask")
        if (started && tries < 5 && update?.running != true && android.os.SystemClock.elapsedRealtime() > next) { val had = Store.conf(c, id)[Settings.INSIDE]; if (here(c) && (installed(c, id) || had.isEmpty()) && had != stamp(c)) { tries++; update = install(c, id, Store.say(c)); next = android.os.SystemClock.elapsedRealtime() + 15000 } else tries = 5 }
        if (eye != null) { if (seen!!.isDirectory) return; eye!!.stopWatching(); eye = null }; if (!ask.isDirectory) return
        seen = ask; eye = object : FileObserver(ask, MOVED_TO) { override fun onEvent(event: Int, path: String?) { if (path != null) worker.execute { answer(c, id, ask, path) } } }.also { it.startWatching() }
        worker.execute { ask.list()?.forEach { answer(c, id, ask, it) } } }
    /** HarmonyOS has ended: the next one is a new one. */
    @JvmStatic fun forget() { eye?.stopWatching(); eye = null; seen = null; tries = 0; next = 0; update = null; tasks.values.forEach { it.stop = true } }

    private fun answer(c: Context, id: String, ask: File, n: String) { if (n.isEmpty() || !n.all { it.isDigit() }) return; val q = File(ask, n); val door = ask.parentFile!!
        try { if (!q.isFile) return; val t = plain(q, door).readText(); if (!q.delete()) return
            val r = try { @Suppress("UNCHECKED_CAST") (work(c, id, File(door, "data"), Json.parse(t) as Map<String, Any?>) + ("ok" to true)) } catch (e: Exception) { Log.w("msh", "inside", e); mapOf("ok" to false, "error" to (e.message ?: "$e").lines().first().take(300)) }
            val a = File(door, "answer"); val w = File(a, "$n.new"); w.writeText(Json.write(r)); Os.chmod(w.path, 420); if (!w.renameTo(File(a, n))) throw IOException("$w") } catch (e: Exception) { Log.w("msh", "inside", e) } }
    /** A file of the door that is one: not a link to somewhere else in Droidmony's data. */
    private fun plain(f: File, door: File): File { val home = door.canonicalPath + "/"; if (!f.canonicalPath.startsWith(home) || java.nio.file.Files.isSymbolicLink(f.toPath())) throw IOException(f.name); return f }
    private fun number(x: Any?) = "$x".toIntOrNull() ?: throw IOException("number")
    private fun name(x: Any?) = (x as? String)?.takeIf { it.isNotEmpty() && '/' !in it && it != "." && it != ".." } ?: throw IOException("name")

    private fun work(c: Context, id: String, data: File, q: Map<String, Any?>): Map<String, Any?> { val tree = Tree(c, id); val path = (q["path"] as? String ?: "").trim('/'); val say = Store.say(c); val chores = Chores(c, id); val door = data.parentFile!!; fun file(x: Any?) = plain(File(data, name(x)), door)
        return when (val what = q["do"]) {
            "hello" -> { val d = Store.all(c).first { it.id == id }; mapOf("container" to d.name, "droidmony" to Installer.version(c), "system" to Store.conf(c, id)["firmware.version"], "model" to Store.conf(c, id)["firmware.model"], "free" to Installer.free(c), "android" to android.os.Build.VERSION.RELEASE) }
            "list" -> mapOf("path" to tree.name(path), "files" to tree.list(path).map(chores::line))
            "read" -> { val f = tree.real(path); if (!f.isFile) throw IOException(path); if (Installer.free(c) < f.length() + (256L shl 20)) throw IOException(say(R.string.android_has_too_little_free)); val o = File(data, name(q["as"])); if (o.exists()) plain(o, door); f.inputStream().use { i -> o.outputStream().use { i.copyTo(it) } }; Os.chmod(o.path, 420)
                val b = if (f.length() <= TEXT) f.readBytes() else null; mapOf("size" to f.length(), "text" to (b != null && b.none { it == 0.toByte() } && String(b).toByteArray().contentEquals(b)), "mode" to (Os.stat(f.path).st_mode and 4095), "changed" to (tree.backup(path) != null)) }
            "write" -> { val f = file(q["from"]); tree.write(path) { o -> f.inputStream().use { it.copyTo(o) } }; f.delete(); emptyMap() }
            "folder" -> { tree.folder(path); emptyMap() }
            "move" -> { tree.move(path, (q["to"] as? String ?: "").trim('/')); emptyMap() }
            "mode" -> { tree.mode(path, number(q["mode"]) and 4095); emptyMap() }
            "delete" -> { tree.delete(path); emptyMap() }
            "restore" -> { tree.restore(path); emptyMap() }
            "about" -> chores.about(path)
            "bytes" -> chores.bytes(path, "${q["from"]}".toLongOrNull() ?: 0, number(q["count"]))
            "table" -> chores.table(path, q["name"] as? String, if (q["name"] == null) 0 else number(q["from"]))
            "link" -> { chores.link(path, q["to"] as? String ?: ""); emptyMap() }
            "homes" -> chores.homes(q["bundle"] as String)
            "task" -> { val t = synchronized(tasks) { Chores.Task(tasks.size + 1).also { tasks[it.number] = it } }; Thread({ try { t.result = chores.work(t, q["what"] as String, q) } catch (e: Exception) { Log.w("msh", "inside", e); t.error = (e.message ?: "$e").lines().first().take(300) }; t.done = true }, "chores").start(); mapOf("job" to t.number) }
            "way" -> { val t = tasks[number(q["job"])] ?: throw IOException("job"); val done = t.done; mapOf("at" to t.at, "of" to t.of, "name" to t.name, "error" to (t.error ?: ""), "done" to done, "result" to if (done) t.result else emptyMap<String, Any?>()) }
            "stop" -> { tasks[number(q["job"])]?.stop = true; emptyMap() }
            "changes" -> mapOf("files" to tree.changes())
            "apps" -> { val look = Names.of(c, Store.root(c, id)); val (l, wrong) = Installer.apps(c, id); if (l.isEmpty()) throw IOException(wrong); mapOf("apps" to l.map { a -> val x = look[a.bundle]; val i = "icon-${a.bundle}"; val p = File(data, i); if (x?.icon != null) { if (p.exists()) plain(p, door); if (p.length() != x.icon.size.toLong()) { p.writeBytes(x.icon); Os.chmod(p.path, 420) } }
                mapOf("bundle" to a.bundle, "name" to (x?.name ?: a.bundle), "icon" to if (x?.icon != null) i else "", "system" to Installer.system(a.bundle)) }) }
            "open" -> mapOf("text" to Installer.open(c, id, q["bundle"] as String))
            "remove" -> mapOf("text" to Installer.uninstall(c, id, q["bundle"] as String))
            "inspect" -> mapOf("packages" to Installer.inspectFiles(c, (q["files"] as List<*>).map(::file)).map { mapOf("name" to it.name, "size" to it.size, "bundle" to it.bundle, "signed" to it.signed, "permissions" to it.permissions, "error" to (it.error ?: "")) })
            "install" -> { val f = (q["files"] as List<*>).map(::file); val j = Installer.hapFiles(c, id, f, say, resign = !Store.conf(c, id).on(Settings.KEEP_SIG), grantAcls = q["grant"] != false, deleteAfter = true); jobs[j.number] = j; mapOf("job" to j.number) }
            "job" -> { val j = jobs[number(q["job"])] ?: throw IOException("job"); mapOf("step" to j.step, "whole" to j.whole, "detail" to j.detail, "error" to (j.error ?: ""), "done" to j.done) }
            "restart" -> { Thread { Thread.sleep(400); Store.shell(c, id, "reboot", 20) }.start(); emptyMap() }
            else -> throw IOException("$what") } }
}
