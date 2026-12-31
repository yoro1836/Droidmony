package moe.n4tsu.ash

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.system.Os
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.util.zip.GZIPInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** What Droidmony Tools does with the files of a container beyond single ones: whole folders, archives, searches, and looks into databases. */
class Chores(private val c: Context, private val id: String) {
    /** Work that takes its time. It is asked again and again how far it is. */
    class Task(val number: Int) { @Volatile var at = 0; @Volatile var of = 0; @Volatile var name = ""; @Volatile var error: String? = null; @Volatile var done = false; @Volatile var stop = false; @Volatile var result: Map<String, Any?> = emptyMap()
        fun on(n: String) { if (stop) throw IOException("stopped"); name = n } }
    private val tree = Tree(c, id)

    fun work(t: Task, what: String, q: Map<String, Any?>): Map<String, Any?> { val paths = (q["files"] as? List<*>)?.map { it as String } ?: listOf(q["path"] as? String ?: ""); val to = (q["to"] as? String ?: "").trim('/'); val clash = q["clash"] as? String ?: "both"
        t.of = paths.size
        return when (what) {
            "copy", "move" -> { for (p in paths) { t.on(p.substringAfterLast('/')); carry(p, to, clash, what == "move", t); t.at++ }; emptyMap() }
            "delete" -> { for (p in paths) { tree.delete(p, true) { t.on(it.substringAfterLast('/')) }; t.at++ }; emptyMap() }
            "pack" -> mapOf("path" to pack(paths, to, t))
            "unpack" -> mapOf("path" to unpack(paths[0], to, t))
            "find" -> mapOf("files" to find(paths[0], q["word"] as String, t))
            "size" -> { var bytes = 0L; var files = 0; var folders = 0; for (p in paths) walk(tree.spot(p), t) { f, folder -> if (folder) folders++ else { files++; if (!link(f)) bytes += f.length() } }; mapOf("bytes" to bytes, "files" to files, "folders" to folders) }
            "hash" -> hash(tree.real(paths[0]), t)
            "modes" -> { val m = "${q["mode"]}".toInt() and 4095; modes(tree.name(paths[0]), m, t); emptyMap() }
            else -> throw IOException(what) } }

    private fun link(f: File) = Files.isSymbolicLink(f.toPath()) && !tree.lent(f)
    private fun room() { if (Installer.free(c) < 256L shl 20) throw IOException(Store.say(c)(R.string.android_has_too_little_free)) }
    /** Everything in a folder, itself included; links are named but not followed. */
    private fun walk(f: File, t: Task, see: (File, Boolean) -> Unit) { val q = tree.name(f); if (q == "dev/msh_tee") return; t.on(f.name); val folder = f.isDirectory && !link(f); see(f, folder); if (folder) f.listFiles()?.forEach { walk(it, t, see) } }
    /** A name that is still free: "a 2.txt". */
    private fun free(d: File, n: String): String { if (!tree.there(File(d, n))) return n; val dot = n.lastIndexOf('.').takeIf { it > 0 } ?: n.length; var i = 2; while (tree.there(File(d, "${n.substring(0, dot)} $i${n.substring(dot)}"))) i++; return "${n.substring(0, dot)} $i${n.substring(dot)}" }

    private fun carry(path: String, dir: String, clash: String, cut: Boolean, t: Task) { val f = tree.spot(path); val q = tree.whole(tree.name(f)); if (!tree.there(f)) throw IOException("missing"); val d = tree.name(dir); if (!tree.real(d).isDirectory) throw IOException("missing"); if ("$d/".startsWith("$q/")) throw IOException("itself")
        val here = q.substringBeforeLast('/', "") == d; if (here && (cut || clash != "both")) return; tree.own(d); val at = tree.real(d); var n = f.name; val full = tree.there(File(at, n)); val over = full && clash == "replace"
        if (full && clash == "skip") return; if (full && !over) n = free(at, n); val p = if (d.isEmpty()) n else "$d/$n"
        if (cut) { if (over) tree.delete(p, true); tree.move(q, p); return }
        room(); val from = if (tree.lent(f)) f.canonicalFile else f; Installer.reach(from); val part = File(at, ".$n.part"); if (tree.there(part)) Installer.wipe(part)
        try { val cp = ProcessBuilder("/system/bin/cp", "-a", from.path, part.path).redirectErrorStream(true).start(); val o = StringBuilder(); val reader = Thread { try { cp.inputStream.bufferedReader().forEachLine { if (o.length < 2000) o.append(it).append('\n') } } catch (_: IOException) { } }; reader.start()
            while (!cp.waitFor(150, java.util.concurrent.TimeUnit.MILLISECONDS)) { if (t.stop) { cp.destroyForcibly().waitFor(); throw IOException("stopped") }; room() }; reader.join(300); if (cp.exitValue() != 0) throw IOException(o.toString().trim().lines().last().take(200))
            if (over) tree.delete(p, true); if (!part.renameTo(File(at, n))) throw IOException(n) } finally { if (tree.there(part)) Installer.wipe(part) } }

    private fun modes(q: String, m: Int, t: Task) { val f = tree.real(q); t.on(f.name); t.at++; val folder = f.isDirectory; tree.mode(q, if (folder) m or (m and 292 shr 2) else m); if (folder) f.listFiles()?.forEach { if (!link(it)) modes(if (q.isEmpty()) it.name else "$q/${it.name}", m, t) } }

    private fun hash(f: File, t: Task): Map<String, Any?> { if (!f.isFile) throw IOException("folder"); val a = java.security.MessageDigest.getInstance("MD5"); val b = java.security.MessageDigest.getInstance("SHA-256"); f.inputStream().use { i -> val x = ByteArray(1 shl 17); while (true) { t.on(f.name); val n = i.read(x); if (n < 0) break; a.update(x, 0, n); b.update(x, 0, n) } }
        fun hex(d: ByteArray) = d.joinToString("") { "%02x".format(it) }
        return mapOf("md5" to hex(a.digest()), "sha" to hex(b.digest())) }

    /** Names that contain the word; 500 at most, and no longer than 20 seconds. */
    private fun find(path: String, word: String, t: Task): List<Map<String, Any?>> { val l = ArrayList<Map<String, Any?>>(); val until = android.os.SystemClock.elapsedRealtime() + 20000; val top = tree.real(path)
        try { walk(top, t) { f, _ -> if (l.size >= 500 || android.os.SystemClock.elapsedRealtime() > until) throw Enough(); if (f != top && f.name.contains(word, true)) tree.entry(f, tree.name(f))?.let { l += line(it) }; t.at = l.size } } catch (_: Enough) { }; return l }
    private class Enough : RuntimeException()
    fun line(e: Tree.Entry): Map<String, Any?> = mapOf("name" to e.name, "path" to e.path, "folder" to e.folder, "size" to e.size, "time" to e.time, "link" to (e.link ?: ""), "changed" to (e.link == null && !e.folder && tree.backup(e.path) != null), "mode" to (try { Os.lstat(tree.spot(e.path).path).st_mode and 4095 } catch (_: Exception) { 0 }))

    // ---- archives ----
    private fun pack(paths: List<String>, to: String, t: Task): String { val d = tree.name(to.substringBeforeLast('/', "")); tree.own(d); val at = tree.real(d); val n = free(at, to.substringAfterLast('/').ifEmpty { throw IOException("name") }); val part = File(at, ".$n.part"); t.of = 0
        try { ZipOutputStream(part.outputStream().buffered(1 shl 16)).use { z -> for (p in paths) { val f = tree.spot(p); tree.whole(tree.name(f)); val base = tree.name(f).substringBeforeLast('/', "")
                Installer.reach(if (tree.lent(f)) f.canonicalFile else f); walk(f, t) { x, folder -> if (x == part || link(x)) return@walk; room(); val e = tree.name(x).removePrefix(base).trimStart('/'); z.putNextEntry(ZipEntry(if (folder) "$e/" else e).also { it.time = x.lastModified() }); if (!folder) x.inputStream().use { pour(it, z, t, false) }; z.closeEntry(); t.at++ } } }
            Os.chmod(part.path, 420); if (!part.renameTo(File(at, n))) throw IOException(n) } finally { part.delete() }; return if (d.isEmpty()) n else "$d/$n" }
    private fun pour(i: InputStream, o: OutputStream, t: Task, look: Boolean = true) { val b = ByteArray(1 shl 16); var k = 0; while (true) { if (t.stop) throw IOException("stopped"); if (look && k++ and 63 == 0) room(); val n = i.read(b); if (n < 0) break; o.write(b, 0, n) } }
    /** Into a new folder beside or at `to`. Only files and folders are taken out, and none can leave that folder. */
    private fun unpack(path: String, to: String, t: Task): String { val f = tree.real(path); val d = tree.name(to); tree.own(d); val at = tree.real(d); val n = free(at, f.name.replace(Regex("(?i)\\.(tar\\.gz|tgz|tar|gz|zip|hap|hsp|app|jar|apk)$"), "").let { if (it == f.name) "$it.d" else it }); val part = File(at, ".$n.part"); if (tree.there(part)) Installer.wipe(part); if (!part.mkdir()) throw IOException(n); t.of = 0
        fun place(e: String, folder: Boolean): File? { val w = e.split('/').filter { it.isNotEmpty() && it != "." }; if (w.isEmpty()) return null; if (".." in w || w.any { '\u0000' in it }) throw IOException("name"); val x = File(part, w.joinToString("/")); (if (folder) x else x.parentFile!!).mkdirs(); t.on(w.last()); t.at++; return x }
        fun put(e: String, i: InputStream) { place(e, false)?.let { x -> x.outputStream().use { pour(i, it, t) }; Os.chmod(x.path, 420) } }
        try { val head = ByteArray(262).also { b -> f.inputStream().use { it.read(b) } }
            when { head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte() -> ZipFile(f).use { z -> t.of = z.size(); for (e in z.entries()) if (e.isDirectory) place(e.name, true) else z.getInputStream(e).use { put(e.name, it) } }
                head[0] == 0x1f.toByte() && head[1] == 0x8b.toByte() -> { val tar = GZIPInputStream(f.inputStream().buffered()).use { g -> val b = ByteArray(262); var k = 0; while (k < 262) { val m = g.read(b, k, 262 - k); if (m < 0) break; k += m }; tar(b) }; GZIPInputStream(f.inputStream().buffered(1 shl 16)).use { if (tar) untar(it, ::place, ::put) else put(f.name.removeSuffix(".gz"), it) } }
                tar(head) -> f.inputStream().buffered(1 shl 16).use { untar(it, ::place, ::put) }
                else -> throw IOException("archive") }
            if (!part.renameTo(File(at, n))) throw IOException(n) } finally { if (part.exists()) Installer.wipe(part) }; return if (d.isEmpty()) n else "$d/$n" }
    private fun tar(b: ByteArray) = String(b, 257, 5, Charsets.ISO_8859_1) == "ustar"
    private fun untar(i: InputStream, place: (String, Boolean) -> File?, put: (String, InputStream) -> Unit) { val h = ByteArray(512); var long: String? = null
        fun fill(b: ByteArray): Boolean { var k = 0; while (k < b.size) { val n = i.read(b, k, b.size - k); if (n < 0) return false; k += n }; return true }
        fun word(at: Int, n: Int) = String(h, at, n).substringBefore('\u0000').trim()
        while (fill(h)) { if (h.all { it == 0.toByte() }) break; val size = word(124, 12).ifEmpty { "0" }.toLongOrNull(8) ?: throw IOException("archive"); if (size < 0) throw IOException("archive"); val rest = ((512 - size % 512) % 512).toInt(); val kind = h[156].toInt().toChar()
            if (kind == 'L' || kind == 'x') { if (size > 1 shl 20) throw IOException("archive"); val b = ByteArray(size.toInt()); if (!fill(b) || !fill(ByteArray(rest))) throw IOException("archive"); long = if (kind == 'L') String(b).substringBefore('\u0000') else Regex("(?m)^\\d+ path=(.*)$").find(String(b))?.groupValues?.get(1) ?: long; continue }
            val e = long ?: (word(345, 155).let { if (it.isEmpty()) "" else "$it/" } + word(0, 100)); long = null; val body = Part(i, size); if (kind == '5') place(e, true) else if (kind == '0' || kind == '\u0000') put(e, body); body.end(); if (!fill(ByteArray(rest))) throw IOException("archive") } }
    private class Part(private val i: InputStream, private var left: Long) : InputStream() { override fun read(): Int { val b = ByteArray(1); return if (read(b, 0, 1) < 0) -1 else b[0].toInt() and 255 }
        override fun read(b: ByteArray, o: Int, n: Int): Int { if (left <= 0) return -1; val k = i.read(b, o, minOf(n.toLong(), left).toInt()); if (k < 0) throw IOException("archive"); left -= k; return k }
        fun end() { val b = ByteArray(1 shl 15); while (left > 0) read(b, 0, b.size) } }

    // ---- looking into files ----
    fun about(path: String): Map<String, Any?> { val f = tree.spot(path); val e = tree.entry(f, tree.name(f)) ?: throw IOException("secret"); if (!tree.there(f)) throw IOException("missing"); val r = try { tree.real(path) } catch (_: IOException) { f }; return line(e) + mapOf("mode" to (try { Os.stat(r.path).st_mode and 4095 } catch (_: Exception) { 0 }), "shared" to tree.lent(f), "kind" to if (e.folder) "folder" else kind(r)) }
    /** What a file is, by its beginning. */
    private fun kind(f: File): String { if (!f.isFile) return "special"; if (f.length() == 0L) return "text"; val b = ByteArray(4096); val n = try { f.inputStream().use { it.read(b) } } catch (_: IOException) { return "special" }; fun at(o: Int, s: String) = n >= o + s.length && String(b, o, s.length, Charsets.ISO_8859_1) == s
        return when { at(0, "SQLite format 3") -> "table"; at(0, "PK\u0003\u0004") -> "zip"; at(0, "\u001f\u008b") || at(257, "ustar") -> "tar"; at(0, "\u0089PNG") || at(0, "\u00ff\u00d8\u00ff") || at(0, "GIF8") || at(0, "BM") && f.name.endsWith(".bmp", true) || at(0, "RIFF") && at(8, "WEBP") || at(4, "ftyphei") || at(4, "ftypavif") || f.name.endsWith(".svg", true) -> "image"; b.take(n).none { it == 0.toByte() } -> "text"; else -> "binary" } }
    fun bytes(path: String, from: Long, count: Int): Map<String, Any?> { java.io.RandomAccessFile(tree.real(path), "r").use { r -> val b = ByteArray(count.coerceIn(0, 4096)); r.seek(from.coerceAtLeast(0)); var k = 0; while (k < b.size) { val n = r.read(b, k, b.size - k); if (n < 0) break; k += n }; return mapOf("hex" to b.take(k).joinToString("") { "%02x".format(it) }) } }
    /** Without `name` the tables of a database, with it its lines. A copy is read, so nothing HarmonyOS has open is touched. */
    fun table(path: String, name: String?, from: Int): Map<String, Any?> { val f = tree.real(path); room(); val d = File(c.cacheDir, "table").also { it.deleteRecursively(); it.mkdirs() }
        try { for (x in listOf("", "-wal")) File(f.path + x).let { if (it.isFile) it.copyTo(File(d, "db$x")) }
            SQLiteDatabase.openDatabase(File(d, "db").path, null, SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.NO_LOCALIZED_COLLATORS) { throw IOException("table") }.use { b -> fun sure(s: String) = '"' + s.replace("\"", "\"\"") + '"'
                if (name == null) return mapOf("tables" to b.rawQuery("select name from sqlite_master where type in ('table','view') order by name", null).use { q -> val l = ArrayList<Map<String, Any?>>(); while (q.moveToNext()) { val n = q.getString(0); l += mapOf("name" to n, "count" to try { b.rawQuery("select count(*) from ${sure(n)}", null).use { if (it.moveToFirst()) it.getLong(0) else 0 } } catch (_: Exception) { -1 }) }; l })
                return b.rawQuery("select * from ${sure(name)} limit 50 offset ${from.coerceAtLeast(0)}", null).use { q -> val rows = ArrayList<List<String>>(); while (q.moveToNext()) rows += (0 until q.columnCount).map { i -> when (q.getType(i)) { Cursor.FIELD_TYPE_NULL -> "NULL"; Cursor.FIELD_TYPE_BLOB -> "<${q.getBlob(i).size} B>"; else -> q.getString(i).take(2000) } }; mapOf("columns" to q.columnNames.toList(), "rows" to rows) } } }
        catch (e: android.database.SQLException) { throw IOException("table") } finally { d.deleteRecursively() } }
    /** HarmonyOS' links are relative here: to the kernel "/" is Android's. */
    fun link(path: String, to: String) { val f = tree.fresh(path); val t = if (to.startsWith("/")) "../".repeat(tree.name(f).count { it == '/' }) + to.trimStart('/') else to; if (t.isEmpty()) throw IOException("name"); Os.symlink(t, f.path) }
    /** Where an app keeps its things; only what is there. */
    fun homes(bundle: String): Map<String, Any?> { if (!Regex("[A-Za-z][\\w.-]*").matches(bundle)) throw IOException("name"); val t = Store.shell(c, id, "bm dump -n " + Store.quote(bundle), 15).text; fun of(k: String) = Regex("\"$k\"\\s*:\\s*\"([^\"]*)\"").findAll(t).map { it.groupValues[1] }.firstOrNull { it.isNotEmpty() } ?: ""
        val l = ArrayList<Pair<String, String>>(); for (e in listOf(2, 1, 3, 4, 5)) for (k in listOf("base", "database")) l += "$k$e" to "data/app/el$e/100/$k/$bundle"; l += "shared" to "data/app/el2/100/sharefiles/$bundle"; l += "log" to "data/app/el2/100/log/$bundle"; l += "package" to "data/app/el1/bundle/public/$bundle"; of("codePath").trim('/').let { p -> if (p.isNotEmpty() && l.none { it.second == p }) l += "package" to p }
        return mapOf("version" to of("versionName"), "folders" to l.filter { try { tree.real(it.second).isDirectory } catch (_: IOException) { false } }.map { mapOf("kind" to it.first, "path" to it.second) }) }
}
