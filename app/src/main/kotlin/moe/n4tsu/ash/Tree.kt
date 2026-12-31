package moe.n4tsu.ash

import android.content.Context
import android.system.Os
import java.io.File
import java.io.IOException
import java.nio.file.Files

/** The files of a device as HarmonyOS sees them, for looking and changing. Paths are words joined with '/', "" is the root. */
class Tree(private val c: Context, val id: String) {
    private val root = Store.root(c, id); private val kept = File(c.filesDir, "devices/$id.backup")
    class Entry(val name: String, val path: String, val folder: Boolean, val size: Long, val time: Long, val link: String?, val hidden: Boolean)

    /** The security chip's secrets are nobody's business, and changing them would make the data unreadable. */
    private fun secret(p: String) = p == "dev/msh_tee" || p.startsWith("dev/msh_tee/")
    /** Whole folders with them inside are left alone too. */
    fun whole(q: String): String { if (q.isEmpty() || secret(q) || "dev/msh_tee".startsWith("$q/")) throw IOException("secret"); return q }
    /** A link made by Droidmony to the files of the container this one is built on; for HarmonyOS it is the file itself. */
    fun lent(f: File) = Files.isSymbolicLink(f.toPath()) && lent(Os.readlink(f.path))
    private fun lent(t: String) = t.startsWith(c.filesDir.path + "/") || t.startsWith("/data/data/${c.packageName}/")
    /** The entry itself, not what it leads to if it is a link. */
    fun spot(path: String): File { val w = path.trim('/'); val n = w.substringAfterLast('/'); if (n.isEmpty()) return root; if (n == "." || n == "..") throw IOException("name"); val f = File(real(w.substringBeforeLast('/', "")), n); if (secret(name(f))) throw IOException("secret"); return f }
    fun there(f: File) = f.exists() || Files.isSymbolicLink(f.toPath())
    /** Follows links as HarmonyOS does: one to /system/bin means the device's own /system/bin. */
    fun real(path: String): File { var at = root; var n = 0; val todo = ArrayDeque(path.split('/').filter { it.isNotEmpty() && it != "." }); val names = ArrayList<String>()
        while (todo.isNotEmpty()) { val w = todo.removeFirst(); if (w == "..") { if (names.isNotEmpty()) names.removeAt(names.size - 1); at = File(root, names.joinToString("/")); continue }; val f = File(at, w)
            if (Files.isSymbolicLink(f.toPath())) { val t = Os.readlink(f.path); if (lent(t)) { names += w; at = f; continue }; if (++n > 20) throw IOException("links"); if (t.startsWith("/")) { names.clear(); at = root }; todo.addAll(0, t.split('/').filter { it.isNotEmpty() && it != "." }); continue }
            names += w; at = File(root, names.joinToString("/")) }
        if (secret(names.joinToString("/"))) throw IOException("dev/msh_tee"); return at }
    /** Without links, as HarmonyOS would name it. */
    fun name(path: String) = name(real(path))
    fun name(f: File) = f.path.removePrefix(root.path).trimStart('/')
    fun list(path: String): List<Entry> { val dir = real(path); val p = name(dir); return (dir.listFiles() ?: throw IOException(if (dir.exists()) "not readable" else "missing")).mapNotNull { entry(it, if (p.isEmpty()) it.name else "$p/${it.name}") }.sortedWith(compareBy({ !it.folder }, { it.name.lowercase() })) }
    fun entry(f: File, q: String): Entry? { if (secret(q)) return null; val l = if (Files.isSymbolicLink(f.toPath())) Os.readlink(f.path).takeUnless { lent(it) } else null; val r = if (l == null) f else try { real(q) } catch (e: IOException) { f }; return Entry(f.name, q, r.isDirectory, r.length(), r.lastModified(), l, f.name.startsWith(".")) }

    /** Whether a file lies among the system files that belong to another device. */
    fun shared(path: String): Boolean { val f = real(path); return !f.canonicalPath.startsWith(root.canonicalPath + "/") }
    /** Gives this device a folder of its own in place of the link to the other's, down to the one with the file; what is beside the way stays shared. */
    fun own(path: String) { if (path.isEmpty()) return; val w = path.split('/'); var p = ""; for (i in 0 until w.size) { p = if (i == 0) w[0] else "$p/${w[i]}"; val f = File(root, p); if (!Files.isSymbolicLink(f.toPath())) continue; val t = Os.readlink(f.path); if (!lent(t)) continue; val from = File(t); val n = File(f.path + ".own"); if (there(n)) Installer.wipe(n)
            if (from.isDirectory) { if (!n.mkdir()) throw IOException("$n"); for (x in from.listFiles() ?: throw IOException("$from")) Os.symlink(if (Files.isSymbolicLink(x.toPath())) Os.readlink(x.path) else x.path, File(n, x.name).path) } else copy(from, n); if (!f.delete() || !n.renameTo(f)) throw IOException("$f") } }
    private fun copy(a: File, b: File) { val p = ProcessBuilder("/system/bin/cp", "-a", a.path, b.path).redirectErrorStream(true).start(); val t = p.inputStream.bufferedReader().readText(); if (p.waitFor() != 0) throw IOException(t.trim().take(200)) }

    /** Puts the first version of a system file aside. Files of apps and of the user are not kept. */
    private fun keep(q: String, f: File) { if (q.startsWith("data/") || !f.isFile || Files.isSymbolicLink(f.toPath()) && !lent(f)) return; val k = File(kept, q); if (!k.exists()) { k.parentFile!!.mkdirs(); copy(if (lent(f)) f.canonicalFile else f, k) } }
    fun backup(path: String) = File(kept, name(real(path))).let { if (it.isFile) it else null }
    /** Changes a file; the first time, the firmware's version is put aside. */
    fun write(path: String, from: (java.io.OutputStream) -> Unit) { val q = name(real(path)); val was = real(q); if (was.isDirectory) throw IOException("folder"); val k = File(kept, q); if (was.exists() && !k.exists()) { k.parentFile!!.mkdirs(); copy(was, k) }; own(q); val f = File(root, q); val n = File(f.path + ".new"); val fresh = !f.exists(); if (!fresh) copy(f, n); try { n.outputStream().use(from); if (fresh) Os.chmod(n.path, 420); if (!n.renameTo(f)) throw IOException("$f") } finally { n.delete() } }
    fun restore(path: String) { val k = backup(path) ?: return; val f = File(root, name(real(path))); val n = File(f.path + ".new"); copy(k, n); if (!n.renameTo(f)) throw IOException("$f"); k.delete() }
    /** A folder only if it is empty or, with `deep`, with all that is in it; a link goes, what it leads to stays. */
    fun delete(path: String, deep: Boolean = false, step: (String) -> Unit = {}) { val f = spot(path); val q = whole(name(f)); if (!there(f)) throw IOException("missing"); if (!deep && f.isDirectory && (lent(f) || !Files.isSymbolicLink(f.toPath())) && !f.list().isNullOrEmpty()) throw IOException("not empty"); own(q.substringBeforeLast('/', "")); gone(q, step) }
    private fun gone(q: String, step: (String) -> Unit) { step(q); val f = File(root, q); if (f.isDirectory && (lent(f) || !Files.isSymbolicLink(f.toPath()))) { own(q); Os.chmod(f.path, Os.stat(f.path).st_mode and 4095 or 448); for (n in f.list() ?: throw IOException("not readable")) gone("$q/$n", step) } else keep(q, f); if (!f.delete()) throw IOException("$f") }
    /** The files whose first version was put aside, also those that are gone now. */
    fun changes(): List<String> = kept.walkTopDown().filter { !it.isDirectory || Files.isSymbolicLink(it.toPath()) }.map { it.path.removePrefix(kept.path + "/") }.sorted().toList()
    fun fresh(path: String): File { val w = path.substringAfterLast('/'); if (w.isEmpty() || w == "." || w == "..") throw IOException("name"); val d = real(path.substringBeforeLast('/', "")); if (!d.isDirectory) throw IOException("missing"); val f = File(d, w); if (there(f)) throw IOException(Store.say(c)(R.string.there_is_already_one)); own(name(d)); return f }
    fun folder(path: String) { val f = fresh(path); if (!f.mkdir()) throw IOException("$f"); Os.chmod(f.path, 493) }
    /** A new name or place. Of a file from the firmware the first version is kept under its old name. */
    fun move(path: String, to: String) { val was = spot(path); val q = whole(name(was)); if (!there(was)) throw IOException("missing"); val f = fresh(to); if ("${name(f)}/".startsWith("$q/")) throw IOException("itself"); keep(q, was); own(q); if (!File(root, q).renameTo(f)) throw IOException("$f") }
    fun mode(path: String, mode: Int) { val q = whole(name(path)); keep(q, real(q)); own(q); Os.chmod(File(root, q).path, mode) }
    fun forget() { if (kept.exists()) Installer.wipe(kept) }
}
