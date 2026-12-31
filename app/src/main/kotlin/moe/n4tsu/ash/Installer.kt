package moe.n4tsu.ash

import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.system.*
import androidx.compose.runtime.*
import droidmony.*
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

/** Something long that a page shows: its steps, how far it is, how it ended. */
class Job(val title: String, val device: String?, val steps: List<String>, private val shares: List<Float>? = null, val kind: String = "phone", val apps: Boolean = false) {
    val number = ++count
    /** Long enough for a page and a notification of its own. */
    val big get() = shares != null
    var speed by mutableLongStateOf(0L); var left by mutableStateOf<Long?>(null); var waiting by mutableStateOf(false); val since = System.currentTimeMillis(); var again: (() -> Job)? = null
    /** How far it is in all, 0 to 1. */
    val whole: Float get() { if (done) return 1f; val p = part ?: 0f; val s = shares ?: return (step + p) / steps.size; return ((s.take(step).sum() + s.getOrElse(step) { 0f } * p) / s.sum()).coerceIn(0f, 1f) }
    var step by mutableIntStateOf(0); var part by mutableStateOf<Float?>(null); var detail by mutableStateOf(""); var error by mutableStateOf<String?>(null); var done by mutableStateOf(false)
    val log = mutableStateListOf<String>(); @Volatile var stop = false
    val running get() = !done && error == null
    companion object { private var count = 0 }
}

/** Where a new container's system comes from: HUAWEI's server, or a package the user has. */
class Firm(val name: String, val url: String? = null, val uri: Uri? = null, val file: File? = null, val pack: Pack? = null) {
    fun source(c: Context, stop: () -> Boolean, waiting: (Boolean) -> Unit): Source = when {
        url != null -> NetSource(url, stop, waiting)
        file != null -> { val r = java.io.RandomAccessFile(file, "r"); FileSource(r.channel, r) }
        else -> {
            val f = c.contentResolver.openFileDescriptor(uri!!, "r") ?: throw IOException(name)
            try { val s = android.os.ParcelFileDescriptor.AutoCloseInputStream(f); FileSource(s.channel, s) } catch (e: IOException) { try { f.close() } catch (_: IOException) {}; throw IOException(Store.say(c)(R.string.the_zip_cannot_be_read)) }
        }
    }
}

/** Makes, copies and removes devices, and installs apps. One thing at a time, on a thread of its own. */
object Installer {
    val jobs = mutableStateListOf<Job>()
    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    class Stopped : IOException()
    private var app: Context? = null
    fun ready(c: Context) { app = c.applicationContext }

    private fun go(j: Job, clean: () -> Unit = {}, work: Job.() -> Unit): Job {
        jobs.add(0, j); if (j.big) Work.begin(app!!); while (jobs.size > 12 && !jobs.last().running) jobs.removeAt(jobs.size - 1)
        worker.execute { try { j.work(); main.post { j.part = 1f; j.done = true } } catch (e: Throwable) { android.util.Log.w("msh", j.title, e); try { clean() } catch (x: Exception) { }; main.post { j.error = if (e is Stopped) "stopped" else e.message ?: "$e" } } }
        return j
    }
    private fun Job.at(n: Int, d: String = "") { if (stop) throw Stopped(); main.post { step = n; part = null; detail = d } }
    private fun Job.on(p: Float?, d: String) { if (stop) throw Stopped(); main.post { part = p; detail = d } }

    fun free(c: Context) = StatFs(c.filesDir.path).availableBytes
    private fun link(f: File) = java.nio.file.Files.isSymbolicLink(f.toPath())

    /** toybox' cp keeps links, times and the labels of HarmonyOS (extended attributes). */
    private fun Job.copy(from: File, to: File) { val p = ProcessBuilder("/system/bin/cp", "-a", from.path, to.path).redirectErrorStream(true).start(); val o = StringBuilder(); val t = Thread { try { p.inputStream.bufferedReader().forEachLine { if (o.length < 2000) o.append(it).append('\n') } } catch (e: IOException) { } }; t.start(); while (!p.waitFor(200, TimeUnit.MILLISECONDS)) if (stop) { p.destroyForcibly(); throw Stopped() }; t.join(300)
        if (p.exitValue() != 0) throw IOException("cp ${from.name}: " + o.toString().trim().lines().lastOrNull().orEmpty().take(200)) }
    fun size(c: Context, f: File): Long = try { val p = ProcessBuilder("/system/bin/du", "-s", "-k", f.path).redirectErrorStream(false).start(); val t = p.inputStream.bufferedReader().readText(); p.waitFor(); t.trim().substringBefore('\t').substringBefore(' ').toLongOrNull()?.times(1024) ?: 0 } catch (e: IOException) { 0 }

/** HarmonyOS leaves folders that not even their owner may enter (0000, 0555); as the owner the app may open them. */
    private fun enter(f: File) { val m = Os.lstat(f.path).st_mode; if (OsConstants.S_ISDIR(m) && m and 0x1c0 != 0x1c0) Os.chmod(f.path, m and 0xfff or 0x1c0) else if (OsConstants.S_ISREG(m) && m and 0x100 == 0) Os.chmod(f.path, m and 0xfff or 0x100) }
    fun reach(f: File) { if (link(f)) return; enter(f); if (f.isDirectory) f.listFiles()?.forEach { reach(it) } }
    /** Removes all it can, and only then says what would not go. */
    fun wipe(f: File) { var bad: IOException? = null; if (!link(f) && f.isDirectory) { try { enter(f) } catch (e: ErrnoException) { }; f.listFiles()?.forEach { try { wipe(it) } catch (e: IOException) { bad = bad ?: e } } }; if (!f.delete() && (f.exists() || link(f))) throw bad ?: IOException("cannot delete ${f.name}") }

    /** What an interrupted creation or removal has left: folders that never became a device, or no longer are one. */
    fun tidy(c: Context) { if (jobs.any { it.running }) return; LanDrop.tidy(c); val rest = c.filesDir.listFiles()?.filter { it.name.startsWith("part.") || it.name.startsWith("gone.") } ?: return; if (rest.isNotEmpty()) worker.execute { rest.forEach { try { wipe(it) } catch (e: IOException) { } } } }

    /**
     * A new container out of an update package. The package is read once from front to back, from the server or the file, and never stored: each image lies on the phone only until its files are taken out,
     * and while that happens the next one already comes in.
     */
    fun install(c: Context, from: Firm, name: String, kind: String, say: Say, keepZip: Boolean = false, apps: List<String> = emptyList()): Job {
        val id = Fleet.fresh(Store.all(c).map { it.id } + jobs.filter { it.running }.mapNotNull { it.device } + (c.filesDir.list()?.toList() ?: emptyList())); val part = File(c.filesDir, "part.$id"); val net = from.url != null
        val cachedFlow = net && keepZip
        val steps = if (cachedFlow) listOf(say(R.string.check_the_firmware), say(R.string.download_and_save_package), say(R.string.unpack), say(R.string.unpack_the_rest), say(R.string.adapt_it_to_the_phone), say(R.string.make_the_security_chip), say(R.string.finish))
            else listOf(say(R.string.check_the_firmware), if (net) say(R.string.download_and_unpack) else say(R.string.unpack), say(R.string.unpack_the_rest), say(R.string.adapt_it_to_the_phone), say(R.string.make_the_security_chip), say(R.string.finish))
        val shares = if (cachedFlow) listOf(1f, 60f, 30f, 5f, 2f, 1f, 1f) else if (net) listOf(1f, 90f, 5f, 2f, 1f, 1f) else listOf(1f, 80f, 15f, 2f, 1f, 1f)
        val j = Job(name, id, steps, shares, kind)
        j.again = { install(c, from, name, kind, say, keepZip, apps) }; val hands = java.util.concurrent.Executors.newSingleThreadExecutor()
        return go(j, { hands.shutdownNow(); hands.awaitTermination(60, TimeUnit.SECONDS); if (part.exists()) wipe(part) }) {
            at(0); val root = File(part, "root"); var now: java.util.concurrent.Future<*>? = null; var what = ""
            fun rest() { try { now?.get() } catch (e: java.util.concurrent.ExecutionException) { throw e.cause ?: e } }
            fun take(n: String, f: File) { if (stop) throw Stopped(); if (n.startsWith("updater")) Firmware.ramdisk(f, File(part, "recovery").also { it.mkdirs() })
                else { val all = n == "system"; val e = android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { Image.unpack(it.fd, if (all) "system" else "", if (all) "" else "/$n", root.path, "/sys_prod/variant/region_comm/china/ai_model/llm", object : Image.Ear { override fun at(bytes: Long, name: String): Boolean { what = "$n  ${Meter.size(bytes)}"; return !stop } }) }; if (stop) throw Stopped(); if (e.isNotEmpty()) throw IOException("$n: $e") }; if (!f.delete()) throw IOException("$f"); what = "" }
            fun unpackFrom(s: Source, p: Pack, stepIdx: Int) {
                at(stepIdx); var seen = 0L; var then = System.nanoTime(); var pace = 0.0
                Firmware.unpack(s, p, part, { n -> if (stop) throw Stopped(); val t = System.nanoTime(); if (t - then > 700_000_000L) { val v = (n - seen) / ((t - then) / 1e9); pace = if (pace == 0.0) v else pace * .8 + v * .2; seen = n; then = t; val v2 = pace; main.post { speed = v2.toLong(); left = if (v2 > 1) ((p.packed - n) / v2).toLong() else null }; on(n.toFloat() / p.packed, "${Meter.size(n)} / ${Meter.size(p.packed)}") } }) { n, f -> rest(); now = hands.submit { take(n, f) } }
            }
            var usedLocal = !net
            val baseStep = if (cachedFlow) 1 else 0
            val pack = if (!cachedFlow) {
                from.source(c, { stop }) { w -> main.post { waiting = w } }.use { s ->
                    val p = Firmware.look(s); val need = Firmware.room(p.offer?.kind ?: kind).first; if (free(c) < need) throw IOException(say(R.string.not_enough_space_needed, Meter.size(need)))
                    if (!root.mkdirs()) throw IOException("$root")
                    unpackFrom(s, p, 1); p
                }
            } else {
                val url = from.url!!; val offer = Firmware.offers.firstOrNull { try { NetSource.clean(it.url) == NetSource.clean(url) } catch (_: IOException) { false } }
                val scan = FirmwareStore.scan(c)
                val hit = FirmwareStore.findMatch(scan, offer, url)
                val localFirm = if (hit != null) {
                    usedLocal = true; at(1, hit.name); on(1f, Meter.size(hit.size)); hit.toFirm()
                } else {
                    NetSource(url, { stop }, { w -> main.post { waiting = w } }).use { ns ->
                        val p = Firmware.look(ns)
                        val already = FirmwareStore.findPartial(scan, offer ?: p.exactOffer, url)?.downloaded ?: 0L
                        val need = Firmware.room(p.offer?.kind ?: kind).first + maxOf(0L, ns.size - already)
                        if (free(c) < need) throw IOException(say(R.string.not_enough_space_needed, Meter.size(need)))
                        at(1)
                        if (already > 0L) on(already.toFloat() / ns.size.coerceAtLeast(1), "${Meter.size(already)} / ${Meter.size(ns.size)}")
                        var seen = already; var then = System.nanoTime(); var pace = 0.0
                        val saved = FirmwareStore.downloadToCache(c, ns, url, offer ?: p.exactOffer, p, { stop }) { done, total ->
                            if (stop) throw Stopped()
                            val t = System.nanoTime()
                            if (t - then > 700_000_000L) {
                                val v = (done - seen).coerceAtLeast(0) / ((t - then) / 1e9)
                                pace = if (pace == 0.0) v else pace * .8 + v * .2; seen = done; then = t; val v2 = pace
                                main.post { speed = v2.toLong(); left = if (v2 > 1) ((total - done) / v2).toLong() else null }
                                on(done.toFloat() / total.coerceAtLeast(1), "${Meter.size(done)} / ${Meter.size(total)}")
                            }
                        }
                        main.post { speed = 0; left = null; waiting = false }; saved
                    }
                }
                localFirm.source(c, { stop }) { }.use { s ->
                    val p = localFirm.pack ?: Firmware.look(s)
                    val need = Firmware.room(p.offer?.kind ?: kind).first
                    if (free(c) < need) throw IOException(say(R.string.not_enough_space_needed, Meter.size(need)))
                    if (!root.mkdirs()) throw IOException("$root")
                    unpackFrom(s, p, 2); p
                }
            }
            main.post { speed = 0; left = null }; at(2 + baseStep); while (now?.isDone == false) { on(null, what); Thread.sleep(300) }; rest(); hands.shutdown(); if (!File(part, "recovery/bin/updater").exists()) log("no recovery program")
            at(3 + baseStep); val k = pack.offer?.kind ?: Firmware.kind(root); val mine = { java.util.zip.GZIPInputStream(c.assets.open("msh.bin").buffered()) }; Firmware.adjust(part, k, mine); mine().use { Firmware.lay(it, "recovery", File(part, "recovery")) }
            at(4 + baseStep); Chip.provision(File(root, "dev/msh_tee"))
            at(5 + baseStep); val conf = Fleet.adopt("", k, name); conf[Fleet.VERSION] = pack.offerVersion; conf[Settings.APPS] = apps.joinToString(","); conf[Fleet.MODEL] = pack.offer?.name ?: pack.model.substringBefore(';'); val r = born(c, k, if (usedLocal) "file" else "net"); r[Record.VERSION] = conf[Fleet.VERSION]; r[Record.MODEL] = conf[Fleet.MODEL]; r[Record.PACKAGE] = pack.version; r[Record.CODES] = pack.model; r[Record.SOURCE] = pack.exactOffer?.id ?: from.name; r[Record.SIZE] = "${pack.size}"; Record.write(part, r); val to = Store.folder(c, id); if (!part.renameTo(to)) throw IOException("$to"); Store.write(Store.confFile(c, id), conf.toString())
        }
    }
    private fun Job.log(t: String) { main.post { log.add(t) } }

    /**
     * A new device. The system files are the ones of `from`, through links; what is changed for each device is copied. Without `data` it starts with the setup guide and gets a security chip of its own;
     * with `data` it is a copy of `from` as it is now, and then the copy of the chip's secrets has to go with it: they open what is stored there.
     */
    fun create(c: Context, from: Device, name: String, data: Boolean, say: Say, apps: List<String> = emptyList()): Job {
        val all = Store.all(c); val id = Fleet.fresh(all.map { it.id } + (c.filesDir.list()?.toList() ?: emptyList())); val base = all.first { it.id == (from.base ?: from.id) }; val part = File(c.filesDir, "part.$id")
        val j = Job(name, id, listOf(say(R.string.check), say(R.string.link_the_system), say(R.string.prepare_its_own_files), if (data) say(R.string.copy_apps_and_data) else say(R.string.make_the_security_chip), say(R.string.finish)))
        return go(j, { if (part.exists()) wipe(part) }) {
            at(0); val source = Store.folder(c, base.id); val mine = Store.folder(c, from.id); if (!File(source, "root/system/bin/init").exists()) throw IOException(say(R.string.the_system_to_build_on))
            if (data && Store.running().containsKey(from.id)) throw IOException(say(R.string.switch_the_device_off_first))
            val need = (if (data) size(c, File(mine, "root/data")) else 0L) + (400L shl 20); if (free(c) < need) throw IOException(say(R.string.not_enough_space_needed, Meter.size(need)))
            val root = File(part, "root"); if (!root.mkdirs()) throw IOException("$root"); Os.symlink(File(source, "root").path, File(part, "base").path)
            at(1); val copies = ArrayList<String>(); var links = 0
            fun lay(path: String) { val dir = File(source, if (path.isEmpty()) "root" else "root/$path"); val to = if (path.isEmpty()) root else File(root, path); if (path.isNotEmpty() && !to.isDirectory && !to.mkdirs()) throw IOException("$to")
                for (f in dir.listFiles() ?: throw IOException("$dir")) { val p = if (path.isEmpty()) f.name else "$path/${f.name}"; if (link(f)) { Os.symlink(Os.readlink(f.path), File(root, p).path); continue }
                    when (Fleet.how(p, f.isDirectory)) { Fleet.How.SKIP -> {}; Fleet.How.DESCEND -> lay(p); Fleet.How.COPY -> copies += p; Fleet.How.LINK -> { Os.symlink(f.path, File(root, p).path); links++ } } } }
            lay(""); on(1f, "$links")
            at(2); copies.forEachIndexed { i, p -> on(i / copies.size.toFloat(), p.substringAfterLast('/')); val f = File(source, "root/$p"); reach(f); if (f.isDirectory) copy(f, File(root, p).parentFile!!) else { copy(f, File(root, p)) } }
            // the firmware's untouched files, kept beside the root folder, and the recovery program
            for (n in listOf("hw_defaults.para", "display_manager_config.xml")) File(source, n).let { if (it.exists()) { copy(it, File(part, n)); copy(it, File(root, if (n.endsWith(".para")) "sys_prod/etc/param/$n" else "sys_prod/etc/window/resources/$n")) } }
            File(source, "recovery").let { if (it.isDirectory) { on(null, "recovery"); copy(it, part); for (n in listOf("log", "tmp")) File(part, "recovery/$n").listFiles()?.forEach { x -> wipe(x) } } }
            for (d in listOf("sys/class/input", "sys/dev/char", "sys/devices/virtual/input")) File(root, d).listFiles()?.forEach { wipe(it) } // the devices of the running one
            at(3)
            if (data) { val was = free(c); val full = need - (400L shl 20); val t = java.util.Timer(true); t.schedule(object : java.util.TimerTask() { override fun run() { try { val n = was - free(c); on(if (full > 0) (n.toFloat() / full).coerceIn(0f, .99f) else null, "${Meter.size(n.coerceAtLeast(0))} / ${Meter.size(full)}") } catch (e: Stopped) { cancel() } } }, 500, 500)
                try { reach(File(mine, "root/data")); copy(File(mine, "root/data"), root); File(root, "dev").mkdirs(); copy(File(mine, "root/dev/msh_tee"), File(root, "dev")) } finally { t.cancel() } }
            else { on(null, ""); File(root, "data").mkdirs(); File(root, "dev").mkdirs(); File(root, ".fake/proc/dsmm/developer").delete(); Chip.provision(File(root, "dev/msh_tee")); for (n in listOf("dev/bus/usb/001")) File(root, n).mkdirs() }
            at(4); val conf = Fleet.beside(Device(from.id, Store.conf(c, from.id)), name); if (!data) { conf[Settings.INSIDE] = ""; conf[Settings.APPS] = apps.joinToString(",") }
            // its files are those of the container it is built on, and so is their state
            val r = born(c, conf[Settings.KIND], if (data) "copy" else "shared"); val b = Record.read(source); r[Record.FROM] = from.id; for (k in listOf(Record.LEVEL, Record.PARTS, Record.APP, Record.VERSION, Record.MODEL, Record.PACKAGE, Record.CODES, Record.SOURCE, Record.SIZE)) r[k] = b[k]; for (n in listOf("laid", "original")) File(source, n).let { if (it.exists()) copy(it, part) }; Record.write(part, r); val to = Store.folder(c, id); if (!part.renameTo(to)) throw IOException("$to"); Store.write(Store.confFile(c, id), conf.toString())
        }
    }

    /** Takes a device away, all of it. The page has asked before; a device others are built on, and the two old ones, stay. */
    fun remove(c: Context, d: Device, say: Say): Job { val id = d.id
        return go(Job(d.name, null, listOf(say(R.string.deleting)))) { if (Fleet.users(id, Store.all(c)).isNotEmpty()) throw IOException(say(R.string.other_containers_use_this_system)); if (Store.running().containsKey(id)) throw IOException(say(R.string.switch_it_off_first))
            at(0, d.name); val gone = File(c.filesDir, "gone.$id." + System.currentTimeMillis()); if (!Store.folder(c, id).renameTo(gone)) throw IOException(id); Store.confFile(c, id).delete(); Store.parameters(c, id).delete(); Store.picture(c, id).delete(); Tree(c, id).forget(); Notices.forget(c, id); wipe(gone) } }

    // ---- apps ----
    private const val MAX_APP_ENTRIES = 200; private const val KEEP_FREE_BYTES = 512L shl 20
    class CheckedPkg(val name: String, val size: Long, val modules: List<Signer.Inspection> = emptyList(), val error: String? = null) {
        val ok get() = error == null && modules.isNotEmpty()
        val bundle get() = modules.map { it.bundle }.distinct().joinToString()
        val signed get() = modules.isNotEmpty() && modules.all { it.signed }
        val anyUnsigned get() = modules.any { !it.signed }
        val permissions get() = modules.flatMap { it.permissions }.distinct()
    }
    private class PkgSource(val name: String, val open: () -> java.io.InputStream)

    fun name(c: Context, u: Uri): String = try { c.contentResolver.query(u, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } } catch (e: Exception) { null } ?: u.lastPathSegment ?: "app.hap"
    fun uriSize(c: Context, u: Uri): Long = try { c.contentResolver.query(u, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null)?.use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null } } catch (_: Exception) { null } ?: 0L

    private fun inspectChannel(ch: java.nio.channels.FileChannel, nm: String, scratch: File) =
        if (nm.endsWith(".app", true)) Signer.inspectApp(ch, scratch) else listOf(Signer.inspect(ch, nm))

    fun inspectUris(c: Context, uris: List<Uri>): List<CheckedPkg> {
        val scratch = File(c.cacheDir, "inspect").apply { mkdirs() }
        return uris.map { u -> val nm = name(c, u); val sz = uriSize(c, u)
            try {
                val pfd = try { c.contentResolver.openFileDescriptor(u, "r") } catch (_: Exception) { null }
                val direct = if (pfd != null) {
                    android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd).use { fis ->
                        val ch = fis.channel
                        val chSize = try { ch.size() } catch (_: IOException) { -1L }
                        if (chSize > 0L) CheckedPkg(nm, maxOf(sz, chSize), inspectChannel(ch, nm, scratch)) else null
                    }
                } else null
                if (direct != null) direct else {
                    val tmp = File.createTempFile("uri-", ".pkg", scratch)
                    try {
                        var copied = 0L
                        (c.contentResolver.openInputStream(u) ?: throw IOException(nm)).use { inp ->
                            tmp.outputStream().use { out -> val b = ByteArray(1 shl 16)
                                while (true) { val k = inp.read(b); if (k < 0) break; copied += k; if (copied and 0x3fffffL < k && free(c) < KEEP_FREE_BYTES) throw IOException(Store.say(c)(R.string.android_has_too_little_free)); out.write(b, 0, k) } } }
                        java.nio.channels.FileChannel.open(tmp.toPath(), java.nio.file.StandardOpenOption.READ).use { ch -> CheckedPkg(nm, copied, inspectChannel(ch, nm, scratch)) }
                    } finally { tmp.delete() }
                }
            } catch (e: Exception) { CheckedPkg(nm, sz, error = e.message ?: "$e") }
        }
    }

    fun inspectFiles(c: Context, files: List<File>): List<CheckedPkg> {
        val home = c.filesDir.canonicalFile.path + File.separator; val scratch = File(c.cacheDir, "inspect").apply { mkdirs() }
        return files.map { f ->
            try {
                val can = f.canonicalFile; if (!can.path.startsWith(home)) throw IOException("outside app storage")
                java.nio.channels.FileChannel.open(can.toPath(), java.nio.file.StandardOpenOption.READ).use { ch -> CheckedPkg(f.name, ch.size(), inspectChannel(ch, f.name, scratch)) }
            } catch (e: Exception) { CheckedPkg(f.name, f.length(), error = e.message ?: "$e") }
        }
    }

    /** HAP and HSP files, or an .app package, which is a zip of them. Installed by HarmonyOS' own bundle manager. Signed packages keep their original signature unless `resign` is explicitly enabled; unsigned ones are signed here. */
    fun hap(c: Context, id: String, files: List<Uri>, say: Say, resign: Boolean = false, grantAcls: Boolean = true): Job =
        installPackages(c, id, files.map { u -> val nm = name(c, u); PkgSource(nm) { c.contentResolver.openInputStream(u) ?: throw IOException(nm) } }, say, resign, grantAcls)

    fun hapFiles(c: Context, id: String, files: List<File>, say: Say, resign: Boolean = false, grantAcls: Boolean = true, deleteAfter: Boolean = false, ours: Boolean = false): Job {
        val home = c.filesDir.canonicalFile.path + File.separator
        val checked = files.map { it.canonicalFile.also { can -> require(can.path.startsWith(home)) { it.name } } }
        return installPackages(c, id, checked.map { f -> PkgSource(f.name) { f.inputStream() } }, say, resign, grantAcls, ours) { if (deleteAfter) checked.forEach { it.delete() }; if (ours) Inside.arrived(c, id) }
    }

    private fun installPackages(c: Context, id: String, sources: List<PkgSource>, say: Say, resign: Boolean, grantAcls: Boolean, ours: Boolean = false, onSuccess: () -> Unit = {}): Job {
        val names = sources.map { it.name }; val dir = File(Store.root(c, id), "data/local/tmp/droidmony-" + System.currentTimeMillis().toString(36))
        return go(Job(names.joinToString(), id, listOf(say(R.string.hand_over_the_files), say(R.string.check_the_signature), say(R.string.harmonyos_installs), say(R.string.tidy_up))), { if (dir.exists()) wipe(dir) }) {
            at(0); if (!Store.running().containsKey(id)) throw IOException(say(R.string.start_harmonyos_first)); if (!dir.mkdirs()) throw IOException("$dir"); Os.chmod(dir.path, 511); var n = 0
            fun put(i: java.io.InputStream, as_: String) { val f = File(dir, "${n++}-" + as_.substringAfterLast('/').filter { it.isLetterOrDigit() || it in "._-" }.takeLast(80)); f.outputStream().use { o -> val b = ByteArray(1 shl 16); var all = 0L; var sinceCheck = 0L; while (true) { val k = i.read(b); if (k < 0) break; sinceCheck += k; if (sinceCheck >= 4L shl 20) { sinceCheck = 0; if (free(c) < KEEP_FREE_BYTES) throw IOException(say(R.string.android_has_too_little_free)) }; o.write(b, 0, k); all += k; if (all and 0xfffff < b.size) on(null, "${f.name}  ${Meter.size(all)}") } }; Os.chmod(f.path, 420) }
            sources.forEach { src -> src.open().use { i ->
                if (src.name.endsWith(".app", true)) ZipInputStream(i.buffered()).use { z -> var entries = 0; while (true) { val e = z.nextEntry ?: break; if (++entries > MAX_APP_ENTRIES) throw IOException(say(R.string.too_many_entries_in_app)); if (!e.isDirectory && (e.name.endsWith(".hap", true) || e.name.endsWith(".hsp", true))) put(z, e.name) } } else put(i, src.name.let { if (it.endsWith(".hap", true) || it.endsWith(".hsp", true)) it else "$it.hap" }) } }
            if (n == 0) throw IOException(say(R.string.no_hap_inside))
            val path = "/data/local/tmp/${dir.name}"; val key = keys(c); val known = Signer.trusted(security(c, id), key)
            val device = type(Device(id, Store.conf(c, id)))
            val found = dir.listFiles()!!.sortedBy { it.name }.associateWith { Signer.inspect(it) }
            val inspected = Signer.select(device, found)
            val skipped = (found.keys - inspected.keys).toList()
            if (skipped.isNotEmpty()) { skipped.forEach { it.delete() }; main.post { log.add(say(R.string.skipped_modules_for_other_devices, skipped.joinToString(", ") { it.name.substringAfter('-') })) } }
            if (inspected.isEmpty()) throw IOException(say(R.string.no_module_runs_on_this_device, device))
            if (!ours) inspected.values.forEach { reserved(it.bundle, say) }
            fun sign() { if (!known) throw IOException(say(R.string.packages_without_a_signature_need)); val all = inspected.keys.toList(); val may = all.groupBy({ inspected.getValue(it).bundle }, { inspected.getValue(it).permissions }).mapValues { it.value.flatten().distinct() }
                all.forEachIndexed { k, f -> val t = File(dir, f.name + ".new"); val b = inspected.getValue(f).bundle; try { Signer.hap(f, t, key, may.getValue(b), acls = if (grantAcls) null else emptyList()) { on((k + it) / all.size, f.name) }; Os.chmod(t.path, 420); java.nio.file.Files.move(t.toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING) } finally { t.delete() } } }
            fun install(): String { at(2, "bm install"); val one = dir.listFiles()!!; val a = Store.shell(c, id, "bm install -r -p " + Store.quote(if (one.size == 1) "$path/${one[0].name}" else path), 300); main.post { log.addAll(a.text.lines()) }; return a.text.ifBlank { "bm: ${a.code}" } }
            val devMode = "=true" in Store.read(File(Store.root(c, id), ".fake/proc/dsmm/developer"))
            ensureProfileDirs(Store.root(c, id))
            at(1); var own = inspected.values.any { !it.signed }; if (own) sign(); var a = install()
            // keep the original signature by default; only re-sign on failure when the user explicitly opted in
            if (!own && "successfully" !in a && resign && untrusted.containsMatchIn(a)) { own = true; at(1); sign(); a = install() }
            at(3); wipe(dir); if ("successfully" !in a) {
                val msg = a.lines().filter { it.isNotBlank() }.joinToString(" ").take(400)
                val prefix = when {
                    other.containsMatchIn(a) -> say(R.string.the_same_app_is_there) + " "
                    "9568410" in a -> say(R.string.harmonyos_could_not_ask_huawei) + " "
                    !own && deliveryProfileFail.containsMatchIn(a) -> (if (!devMode) say(R.string.original_signature_kept_delivery_devmode) else say(R.string.original_signature_kept_delivery_hint)) + " "
                    !own && profileBad.containsMatchIn(a) -> say(R.string.original_signature_kept_profile_hint) + " "
                    !own -> say(R.string.original_signature_kept_failed) + " "
                    else -> ""
                }
                throw IOException(prefix + msg)
            }
            onSuccess()
        }
    }
    /** The type of device as HarmonyOS' packages name it. */
    fun type(d: Device) = type(d.conf[Settings.KIND])
    fun type(kind: String) = when (kind) { "pc" -> "2in1"; "tablet" -> "tablet"; else -> "phone" }

    private var tried = ""
    /** Installs what was chosen when the container was made, once a start, as soon as HarmonyOS runs and the network costs nothing. On the main thread. */
    fun first(c: Context, id: String, say: Say) { val d = Device(id, Store.conf(c, id)); val want = d.conf[Settings.APPS].split(',').filter { it.isNotEmpty() }; val s = Store.state(c, id)
        if (want.isEmpty() || s.stage != Stage.READY || tried == "$id ${s.since}" || jobs.any { it.apps && it.running } || c.getSystemService(android.net.ConnectivityManager::class.java).isActiveNetworkMetered) return
        tried = "$id ${s.since}"; val l = Updates.preload(c).of(type(d), d.conf[Fleet.VERSION]).filter { it.bundle in want }; settled(c, id, want - l.map { it.bundle }.toSet()); if (l.isNotEmpty()) addPreload(c, id, l, emptyMap(), say) }
    /** These need not be installed by themselves any more. */
    private fun settled(c: Context, id: String, apps: List<String>) { val was = Store.conf(c, id)[Settings.APPS]; val now = was.split(',').filter { it !in apps }.joinToString(","); if (now != was) Store.change(c, id, Settings.APPS, now) }
    private class Refused(m: String) : IOException(m)

    /** Fetches these apps and has HarmonyOS install them, each as its maker signed it. `zips`: packages the user has, by their address. One that fails does not keep the others back. */
    fun addPreload(c: Context, id: String, apps: List<Preload.App>, zips: Map<String, Uri>, say: Say): Job { val dir = File(Store.root(c, id), "data/local/tmp/droidmony-" + System.currentTimeMillis().toString(36)); val image = File(c.filesDir, "preload.image"); val bad = LinkedHashMap<Preload.App, String>()
        lateinit var j: Job; j = go(Job(say(R.string.preload_apps), id, apps.map { it.name }, apps.map { it.load + 8e6f }, apps = true), { image.delete(); if (dir.exists()) wipe(dir) }) {
            apps.forEachIndexed { k, a -> at(k); try { add(c, id, a, zips[a.pack.url], dir, image, say); settled(c, id, listOf(a.bundle)) } catch (e: IOException) { if (stop || e is Stopped) { settled(c, id, apps.map { it.bundle }); throw Stopped() }; if (e is Refused && Store.running().containsKey(id)) settled(c, id, listOf(a.bundle)); android.util.Log.w("msh", a.bundle, e); bad[a] = e.message ?: "$e" } finally { image.delete(); if (dir.exists()) wipe(dir); main.post { speed = 0; waiting = false } } }
            if (bad.isNotEmpty()) { main.post { j.again = { addPreload(c, id, bad.keys.toList(), zips, say) } }; throw IOException(say(R.string.preload_failed, bad.keys.joinToString { it.name }) + "\n" + bad.values.first()) }
        }; return j }
    private fun Job.add(c: Context, id: String, a: Preload.App, zip: Uri?, dir: File, image: File, say: Say) {
        fun there() { if (!Store.running().containsKey(id)) throw IOException(say(R.string.start_harmonyos_first)) }
        there(); if (free(c) < a.load + 3 * a.size + KEEP_FREE_BYTES) throw IOException(say(R.string.android_has_too_little_free))
        Firm(a.name, if (zip == null) a.pack.url else null, zip).source(c, { stop }) { w -> main.post { waiting = w } }.use { s -> java.io.RandomAccessFile(image, "rw").use { f -> var then = System.nanoTime(); var seen = 0L
            Preload.take(a, s, f) { n -> val t = System.nanoTime(); if (stop) throw Stopped(); if (t - then > 700_000_000L) { there(); val v = ((n - seen) / ((t - then) / 1e9)).toLong(); seen = n; then = t; main.post { speed = v }; on(n * .9f / a.load, "${Meter.size(n)} / ${Meter.size(a.load)}") } } } }
        main.post { speed = 0 }; on(.9f, say(R.string.check_the_signature)); if (!dir.mkdirs()) throw IOException("$dir"); Os.chmod(dir.path, 511)
        val e = android.os.ParcelFileDescriptor.open(image, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { Image.unpack(it.fd, "app/${a.folder}", "", dir.path, "", object : Image.Ear { override fun at(bytes: Long, name: String) = !stop }) }; if (stop) throw Stopped(); if (e.isNotEmpty()) throw IOException(e); image.delete()
        val own = File(dir, "app/${a.folder}"); Os.chmod(own.parent!!, 493); Os.chmod(own.path, 493); own.listFiles()?.filter { it.name !in a.files }?.forEach { wipe(it) }
        for ((n, sum) in a.files) { val f = File(own, n); if (!f.isFile || Preload.sum(f) != sum) throw IOException("$n: another file than the one in the list"); Os.chmod(f.path, 420) }
        there(); on(.95f, say(R.string.harmonyos_installs)); ensureProfileDirs(Store.root(c, id)); val r = Store.shell(c, id, "bm install -r -p " + Store.quote("/data/local/tmp/${dir.name}/app/${a.folder}"), 300).text; main.post { log.addAll(r.lines()) }
        if ("successfully" !in r) throw Refused((if (other.containsMatchIn(r)) say(R.string.the_same_app_is_there) + " " else "") + r.lines().filter { it.isNotBlank() }.joinToString(" ").take(300)) }

    private val untrusted = Regex("signature|not trusted|pkcs7|provision|unauthorized|certificate|95682(5[7-9]|6[0-6])|956832[0-9]|9568404|9568423", RegexOption.IGNORE_CASE); private val deliveryProfileFail = Regex("9568404|delivery sign profile", RegexOption.IGNORE_CASE); private val profileBad = Regex("provision|udid|device|unauthorized|certificate|not trusted|signature|95682(5[7-9]|6[0-6])|956832[0-9]|9568423", RegexOption.IGNORE_CASE); private val other = Regex("9568332|9568286|sign info inconsistent", RegexOption.IGNORE_CASE)
    /** Ensures `/data/service/el1/public/profiles/{debug,release}` exist and stay owner-writable (`u+rwx`). HarmonyOS init may leave `profiles` without owner `+x` (e.g. `0555`/`0655`), which fails `CODE_SIGN` (`9568404`) under an unprivileged Android uid. */
    private fun ensureProfileDirs(root: File) { try {
        val pub = File(root, "data/service/el1/public"); if (!pub.isDirectory) return
        val pubMode = Os.lstat(pub.path).st_mode and 0xfff; if (pubMode and 0x1c0 != 0x1c0) Os.chmod(pub.path, pubMode or 0x1c0)
        for (rel in listOf("profiles", "profiles/debug", "profiles/release")) {
            val d = File(pub, rel); if (!d.isDirectory && !d.mkdirs() && !d.isDirectory) continue
            val m = Os.lstat(d.path).st_mode and 0xfff; if (m and 0x1c0 != 0x1c0) Os.chmod(d.path, m or 0x1c0)
            if (rel == "profiles") continue
            d.listFiles()?.forEach { child ->
                if (link(child)) return@forEach
                val cm = Os.lstat(child.path).st_mode; val mode = cm and 0xfff; val need = if (OsConstants.S_ISDIR(cm)) 0x1c0 else 0x180
                if (mode and need != need) Os.chmod(child.path, mode or need)
                if (OsConstants.S_ISDIR(cm)) child.listFiles()?.forEach { leaf ->
                    if (link(leaf)) return@forEach
                    val lm = Os.lstat(leaf.path).st_mode; val lmode = lm and 0xfff; val lneed = if (OsConstants.S_ISDIR(lm)) 0x1c0 else 0x180
                    if (lmode and lneed != lneed) Os.chmod(leaf.path, lmode or lneed)
                }
            }
        }
    } catch (e: Exception) { android.util.Log.w("msh", "ensureProfileDirs", e) } }
    private fun keys(c: Context) = Signer.keys(File(c.filesDir, "devices/sign")); private fun security(c: Context, id: String) = File(Store.root(c, id), "system/etc/security")
    private fun trustedCaDir(c: Context) = File(c.filesDir, "devices/sign/trusted_ca")
    /** Public root CA certificates bundled in assets/trusted_ca/ plus any imported by the user (public certs only, never private keys). */
    private fun trustedRoots(c: Context): List<ByteArray> {
        val out = ArrayList<ByteArray>()
        try { c.assets.list("trusted_ca")?.filter { it.endsWith(".pem", true) || it.endsWith(".cer", true) || it.endsWith(".crt", true) || it.endsWith(".der", true) }?.sorted()?.forEach { n -> c.assets.open("trusted_ca/$n").use { out += it.readBytes() } } } catch (e: IOException) { android.util.Log.w("msh", "bundled ca", e) }
        trustedCaDir(c).listFiles()?.filter { it.isFile }?.sortedBy { it.name }?.forEach { try { out += it.readBytes() } catch (e: IOException) { } }
        return out
    }
    /** Imports public X.509 certificate(s) only (PEM/DER). Private keys are rejected. Returns imported subject DN summary. */
    fun importCa(c: Context, uri: Uri): String {
        val raw = (c.contentResolver.openInputStream(uri) ?: throw IOException(name(c, uri))).use { it.readBytes() }
        if (String(raw, Charsets.ISO_8859_1).contains("PRIVATE KEY")) throw IOException("private keys are not allowed; import a public .cer/.pem certificate")
        val certs = Signer.parseCerts(raw); if (certs.isEmpty()) throw IOException("no valid X.509 certificate found")
        val d = trustedCaDir(c); if (!d.exists() && !d.mkdirs()) throw IOException("$d")
        val names = ArrayList<String>()
        for (cert in certs) {
            val h = java.security.MessageDigest.getInstance("SHA-256").digest(cert.encoded).take(8).joinToString("") { "%02x".format(it) }
            val pem = "-----BEGIN CERTIFICATE-----\n" + java.util.Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(cert.encoded) + "\n-----END CERTIFICATE-----\n"
            File(d, "$h.pem").writeText(pem); names += cert.subjectX500Principal.name
        }
        return names.joinToString("; ")
    }
    // ---- what a container is made of, and bringing it up to date (shared/.../Upgrade.kt) ----
    fun version(c: Context): String { val p = c.packageManager.getPackageInfo(c.packageName, 0); return "${p.versionName} (${p.longVersionCode})" }
    private fun archive(c: Context) = java.util.zip.GZIPInputStream(c.assets.open("msh.bin").buffered(1 shl 16), 1 shl 16)
    @Volatile private var hash: String? = null
    /** The name of the files this app lays into containers. */
    fun parts(c: Context): String = hash ?: java.security.MessageDigest.getInstance("SHA-256").let { m -> c.assets.open("msh.bin").use { i -> val b = ByteArray(1 shl 16); while (true) { val k = i.read(b); if (k < 0) break; m.update(b, 0, k) } }; m.digest().take(8).joinToString("") { "%02x".format(it) } }.also { hash = it }
    private fun born(c: Context, kind: String, way: String): Settings { val r = Settings(); val app = version(c); r[Record.MADE] = "${System.currentTimeMillis()}"; r[Record.MADE_APP] = app; r[Record.MADE_LEVEL] = "${Upgrade.LEVEL}"; r[Record.MADE_PARTS] = parts(c); r[Record.ANDROID] = "${android.os.Build.VERSION.RELEASE} (${android.os.Build.VERSION.SDK_INT})"; r[Record.KERNEL] = Os.uname().release; r[Record.WAY] = way; r[Record.KIND] = kind
        r[Record.LEVEL] = "${Upgrade.LEVEL}"; r[Record.PARTS] = parts(c); r[Record.APP] = app; return r }
    /** Whether the next start brings this container, or the one it is built on, up to date. */
    fun due(c: Context, d: Device) = listOfNotNull(d.id, d.base).any { Upgrade.due(Record.read(Store.folder(c, it)), parts(c)) }
    /** How far an upgrade is: the container (this one, or the one it is built on), the part, files done and in all, the whole from 0 to 1. */
    fun interface Eye { /** An upgrade is about to begin; false: the user does not want it now. */ fun may(name: String): Boolean = true
        fun see(name: String, part: Upgrade.Part, done: Int, of: Int, whole: Float) }
    /** What went wrong, in words, out of what the system said (Record.FAILED keeps that). */
    fun cause(m: String, say: Say) = when { "ENOSPC" in m || "No space" in m -> say(R.string.android_has_too_little_free)
        "ENOENT" in m || "NoSuchFile" in m -> say(R.string.a_file_the_container_needs); "cut off" in m || "ZipException" in m || "gzip" in m -> say(R.string.the_files_droidmony_brings_cannot); else -> say(R.string.an_error_came_up_during) }
    fun plain(c: Context, m: String) = m.replace(c.filesDir.path + "/", "")
    /** Before HarmonyOS starts: the container becomes what this app expects, first the one it is built on; and HarmonyOS learns whose apps it takes. Gives what is to be told if it must not start; NOT_NOW if the user has called the upgrade off: then nothing has been touched. */
    @JvmField val NOT_NOW = Refusal("", "", null, null, false)
    @JvmStatic fun before(c: Context, id: String, conf: Settings, eye: Eye): Refusal? { val say = Store.say(c); val app = version(c)
        try { val all = listOfNotNull(conf[Settings.BASE].ifEmpty { null }, id).filter { Upgrade.due(Record.read(Store.folder(c, it)), parts(c)) }
            if (all.isNotEmpty() && !eye.may(Store.conf(c, id)[Settings.NAME].ifEmpty { id })) return NOT_NOW
            all.forEachIndexed { k, x -> val dir = Store.folder(c, x); val name = Store.conf(c, x)[Settings.NAME].ifEmpty { x }; if (free(c) < 200L shl 20) throw IOException("No space left")
                Upgrade.run(Upgrade.Box(dir, conf[Settings.KIND], Store.confFile(c, x)), File(c.filesDir, "devices/$x.backup"), app, parts(c), System.currentTimeMillis(), ear = { p, n, of -> eye.see(name, p, n, of, (k + p.whole(n, of)) / all.size) }) { archive(c) }; android.util.Log.i("msh", "$x upgraded") }
        } catch (e: Upgrade.Newer) { val a = e.app.substringBefore(' '); val b = app.substringBefore(' ')
            return Refusal(say(R.string.droidmony_needs_an_update), say(R.string.this_container_was_used_with, a, b), null, null, false)
        } catch (e: Exception) { android.util.Log.w("msh", "upgrade", e); val m = e.message ?: "$e"
            return Refusal(say(R.string.the_container_could_not_be), say(R.string.harmonyos_was_not_started_its), cause(m, say), plain(c, m), true) }
        try { val sec = security(c, id); Signer.trust(sec, keys(c)); Signer.trustRoots(sec, trustedRoots(c)) } catch (e: Exception) { android.util.Log.w("msh", "trust", e) }
        ensureProfileDirs(Store.root(c, id)); return null }

    /** The name of Droidmony's app in HarmonyOS (Inside.kt) is for that app alone. */
    private fun reserved(bundle: String, say: Say) { if (bundle == Inside.BUNDLE) throw IOException(say(R.string.this_name_is_reserved, bundle)) }
    fun system(bundle: String) = bundle.startsWith("com.ohos.") || bundle.startsWith("com.huawei.") || bundle.startsWith("ohos.")
    class App(val bundle: String)
    fun apps(c: Context, id: String): Pair<List<App>, String> { val a = Store.shell(c, id, "bm dump -a", 20); val l = a.text.lines().map { it.trim() }.filter { Regex("[A-Za-z][\\w]*(\\.[\\w-]+)+").matches(it) }.distinct().sorted().map { App(it) }; return l to if (l.isEmpty()) a.text.take(300).ifEmpty { "bm: ${a.code}" } else "" }
    /** The version of each installed app, out of its package on the disk: number and name. */
    fun versions(c: Context, id: String): Map<String, Pair<Long, String>> = apps(c, id).first.associate { a -> Pair(a.bundle, try {
        val f = File(Store.root(c, id), "data/app/el1/bundle/public/${a.bundle}").listFiles { x -> x.name.endsWith(".hap") }!!.first()
        val m = (Json.parse(java.util.zip.ZipFile(f).use { z -> z.getInputStream(z.getEntry("module.json")).use { it.readBytes().decodeToString() } }) as Map<*, *>)["app"] as Map<*, *>
        Pair("${m["versionCode"]}".toLong(), "${m["versionName"]}") } catch (e: Exception) { Pair(Long.MAX_VALUE, "") }) }
    /** Opens an app by the ability its package names as the main one. */
    fun open(c: Context, id: String, bundle: String): String { val t = Store.shell(c, id, "bm dump -n " + Store.quote(bundle), 15).text; val ab = Regex("\"mainAbility\"\\s*:\\s*\"([^\"]+)\"").findAll(t).map { it.groupValues[1] }.firstOrNull() ?: Regex("\"mainElementName\"\\s*:\\s*\"([^\"]+)\"").findAll(t).map { it.groupValues[1] }.firstOrNull() ?: "EntryAbility"; return Store.shell(c, id, "aa start -b ${Store.quote(bundle)} -a ${Store.quote(ab)}", 15).text }
    fun uninstall(c: Context, id: String, bundle: String) = Store.shell(c, id, "bm uninstall -n " + Store.quote(bundle), 60).text
}
