package moe.n4tsu.ash

import android.content.Context
import droidmony.*
import java.io.*
import java.util.concurrent.TimeUnit
import java.util.zip.*

/**
 * The logs of a container as files. Those of the running start are in run/; at the next start they move to run/before.1, those from there to before.2 and so on, so that the start that went wrong can still be read after others.
 */
object Journal {
    /** run/NAME: the kernel's log, init, the runtime, its helper, HarmonyOS (only while Settings.JOURNAL is on, and at an orderly end), Droidmony itself (kept when the start is over). */
    val files = listOf("kmsg", "init.log", "rt.log", "d.log", "hilog.log", "app.log")
    const val KEEP = 8; private const val MOST = 16L shl 20; private const val REST = 2 shl 20 // a start that breaks down is tried again at once, three times
    fun folder(base: File, ago: Int) = if (ago == 0) File(base, "run") else File(base, "run/before.$ago")
    /** The earlier starts there are, by the time they ended; the latest first. */
    fun past(base: File): List<Long> = (1..KEEP).map { folder(base, it) }.takeWhile { it.isDirectory }.map { d -> files.filter { it != "app.log" }.maxOf { File(d, it).lastModified() } }
    fun crashes(base: File): List<File> = File(base, "root/data/log/faultlog/faultlogger").listFiles()?.filter { it.isFile }?.sortedByDescending { it.lastModified() } ?: emptyList()

    /** Before a start. */
    @JvmStatic fun turn(base: File) { try { val now = folder(base, 0); if (files.none { File(now, it).length() > 0 }) return; android(File(now, "app.log"))
        folder(base, KEEP).deleteRecursively(); for (i in KEEP - 1 downTo 1) folder(base, i).let { if (it.isDirectory) it.renameTo(folder(base, i + 1)) }; val to = folder(base, 1); to.mkdirs(); for (n in files) { val f = File(now, n); if (f.length() > REST) cut(f); if (f.exists()) f.renameTo(File(to, n)) }
    } catch (e: Exception) { android.util.Log.w("msh", "logs", e) } }
    /** Those that have grown too large keep their end. Everybody who writes to them appends. */
    @JvmStatic fun trim(base: File) { for (n in files) { val f = File(folder(base, 0), n); if (f.length() > MOST) try { cut(f) } catch (e: IOException) { android.util.Log.w("msh", "logs", e) } } }
    private fun cut(f: File) { val b = RandomAccessFile(f, "r").use { r -> r.seek(maxOf(0, r.length() - REST)); ByteArray(minOf(REST.toLong(), r.length()).toInt()).also { r.readFully(it) } }; val from = b.indexOf(10) + 1; FileOutputStream(f).close(); FileOutputStream(f, true).use { it.write(b, from, b.size - from) } }

    /** What Android's log still has of Droidmony, its earlier processes included. */
    private fun android(to: File) { val p = ProcessBuilder("/system/bin/logcat", "-d", "-v", "threadtime", "-t", "20000").redirectErrorStream(true).redirectOutput(to).start(); if (!p.waitFor(5, TimeUnit.SECONDS)) p.destroyForcibly() }

    private var noted = false
    /** Notes once per process when the app is running under another application ID. */
    @JvmStatic fun notePackage(c: Context) { if (noted) return; noted = true; if (!Release.official(c.packageName)) android.util.Log.w("msh", "unofficial package: ${c.packageName} (official: ${Release.PACKAGE}, ${Release.SOURCE})") }

    /** Everything in one zip, for looking for a fault: all logs of this start and those before, crash reports, what the container is made of. Neither its settings nor its data. */
    fun pack(c: Context, d: Device, up: Boolean, out: OutputStream) { val base = Store.folder(c, d.id); ZipOutputStream(out.buffered()).use { z ->
        fun put(n: String, from: () -> InputStream) { try { from().use { i -> z.putNextEntry(ZipEntry(n)); i.copyTo(z); z.closeEntry() } } catch (e: IOException) { android.util.Log.w("msh", "logs: $n", e) } }
        val pkg = c.packageName + if (Release.official(c.packageName)) "" else ", unofficial"
        put("about.txt") { ("Droidmony ${Installer.version(c)} ($pkg), parts ${Installer.parts(c)}\nAndroid ${android.os.Build.VERSION.RELEASE} (${android.os.Build.VERSION.SDK_INT}), ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}, ${android.os.Build.SOC_MODEL}, kernel ${android.system.Os.uname().release}\n\n" + Store.read(Record.file(base))).byteInputStream() }
        val t = File.createTempFile("log", null, c.cacheDir); try { android(t); put("now/app.log") { t.inputStream() }
            if (up) { Store.process(c, d.id, "hilog -x").let { p -> t.outputStream().use { o -> val w = Thread { try { p.inputStream.copyTo(o) } catch (e: IOException) { } }; w.start(); if (!p.waitFor(20, TimeUnit.SECONDS)) p.destroyForcibly(); w.join(1000) } }; put("now/hilog.txt") { t.inputStream() } } } finally { t.delete() }
        for (i in 0..KEEP) for (n in files) File(folder(base, i), n).let { if (it.length() > 0 && !(i == 0 && n == "app.log")) put((if (i == 0) "now" else "before.$i") + "/$n") { it.inputStream() } }
        for (f in crashes(base).take(100)) put("crashes/${f.name}") { f.inputStream() } } }
}
