package droidmony

import java.io.IOException
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.zip.DataFormatException
import java.util.zip.Inflater

/**
 * The apps of other makers that HUAWEI's devices come with. They lie in the packages update_full_preload_*.zip, of up to 2.4 GB; the list (assets/preload.json, made by tools/preload.py)
 * says which parts of a package are enough for one app, so that only those have to be fetched.
 */
class Preload(text: String) {
    /** `image`: where in update.bin the file system begins; `length`: how large update.bin is. */
    class Pack(val url: String, val size: Long, val image: Long, val length: Long)
    /** One needed part: the bytes from..to of the package give, read with an empty window, update.bin from `out` on; right is what lies in first..end. */
    class Part(val from: Long, val to: Long, val out: Long, val first: Long, val end: Long)
    class App(val bundle: String, val name: String, val version: String, val code: Long, val least: Long, val types: List<String>, val folder: String, val size: Long, val files: Map<String, String>, val parts: List<Part>, val pack: Pack) {
        /** What has to be fetched for it. */
        val load = parts.sumOf { it.to - it.from }
    }
    private fun Any?.long() = toString().toLong()
    private fun Any?.map() = this as Map<*, *>
    private fun Any?.list() = this as List<*>
    /** When it was made, in seconds since 1970. */
    val made: Long
    val packs: List<Pack>
    val apps: List<App>
    init {
        val j = Json.parse(text).map(); if (j["format"].long() != 1L) throw IllegalArgumentException("a newer kind of list"); made = j["made"].long(); packs = j["packages"].list().map { val m = it.map(); Pack(m["url"] as String, m["size"].long(), m["image"].long(), m["length"].long()) }
        apps = j["apps"].list().map { val m = it.map(); App(m["bundle"] as String, m["name"] as String, m["version"] as String, m["code"].long(), m["min"].long(), m["types"].list().map { t -> t as String }, m["folder"] as String, m["size"].long(),
            m["files"].map().entries.associate { (k, v) -> k as String to v as String }, m["parts"].list().map { p -> val n = p.list().map { x -> x.long() }; Part(n[0], n[1], n[2], n[3], n[4]) }, packs[m["package"].long().toInt()]) }
        // the list comes over the network: its words become names of files and of programs' arguments
        val name = Regex("[A-Za-z0-9][\\w.-]{0,199}"); for (p in packs) require(NetSource.good(p.url) && p.image in 0 until p.length && p.length < 1L shl 35) { p.url }
        for (a in apps) { require(name.matches(a.bundle) && name.matches(a.folder) && a.files.isNotEmpty() && a.files.keys.all { name.matches(it) && (it.endsWith(".hap") || it.endsWith(".hsp")) }) { a.bundle }
            for (p in a.parts) require(p.from in 0 until p.to && p.to <= a.pack.size && p.out in 0..p.first && p.first < p.end && p.end <= a.pack.length) { a.bundle } }
    }

    /** What runs on a device of this type ("phone", "tablet", "2in1") with this HarmonyOS ("7.0.0.107 SP8"): of each app the newest. */
    fun of(type: String, version: String): List<App> { val v = Regex("^(\\d+)\\.(\\d+)\\.(\\d+)").find(version)?.destructured?.let { (a, b, c) -> a.toLong() * 10000 + b.toLong() * 100 + c.toLong() } ?: Long.MAX_VALUE
        return apps.filter { type in it.types && it.least / 1000 <= v }.groupBy { it.bundle }.map { (_, l) -> l.maxBy { it.code } }.sortedBy { it.load } }

    companion object {
        /** The list as it is on GitHub now: a newer one needs no newer app. */
        const val ASK = "https://raw.githubusercontent.com/NarYuki/Droidmony/main/app/src/main/assets/preload.json"
        /** The newest of these that can be read. */
        fun newest(texts: List<String>): Preload? = texts.mapNotNull { try { Preload(it) } catch (e: RuntimeException) { null } }.maxByOrNull { it.made }
        /** Lays the parts of the package that `a` needs down in `to`, an image of the file system with nothing in all other places. */
        fun take(a: App, s: Source, to: RandomAccessFile, tell: (Long) -> Unit) {
            if (s.size != a.pack.size) throw IOException("another package than the one in the list"); to.setLength(0); to.setLength(a.pack.length - a.pack.image); var had = 0L
            for (p in a.parts) { val z = Inflater(true); try { z.setDictionary(ByteArray(1 shl 15)); val b = ByteArray(1 shl 16); val o = ByteArray(1 shl 18); var at = p.out; var rest = p.to - p.from
                s.open(p.from, p.to).use { i -> while (at < p.end) { val n = z.inflate(o, 0, minOf(o.size.toLong(), p.end - at).toInt())
                    if (n > 0) { val skip = (maxOf(p.first, a.pack.image) - at).coerceIn(0, n.toLong()).toInt(); if (skip < n) { to.seek(at + skip - a.pack.image); to.write(o, skip, n - skip) }; at += n }
                    else if (z.finished() || !z.needsInput()) throw IOException("the package is damaged") else { val k = if (rest > 0) i.read(b, 0, minOf(b.size.toLong(), rest).toInt()) else -1; if (k < 0) throw IOException("the package is cut off"); z.setInput(b, 0, k); rest -= k; had += k; tell(had) } } }
            } catch (e: DataFormatException) { throw IOException("the package is damaged") } finally { z.end() } }
        }
        fun sum(f: java.io.File): String { val d = MessageDigest.getInstance("SHA-256"); f.inputStream().use { i -> val b = ByteArray(1 shl 16); while (true) { val k = i.read(b); if (k < 0) break; d.update(b, 0, k) } }; return d.digest().joinToString("") { "%02x".format(it) } }
    }
}
