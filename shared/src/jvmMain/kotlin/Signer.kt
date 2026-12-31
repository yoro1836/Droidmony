package droidmony

import droidmony.Der.bits
import droidmony.Der.int
import droidmony.Der.octets
import droidmony.Der.oid
import droidmony.Der.seq
import droidmony.Der.time
import droidmony.Der.tlv
import droidmony.Der.utf8
import java.io.*
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.security.*
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.util.*

/**
 * Signs apps on the phone, so that HarmonyOS takes packages nobody has signed. HarmonyOS' check stays as it is: Droidmony has a key of its own, made on the phone and different on each one,
 * and the container's list of trusted publishers gets it as one more. The form is that of OpenHarmony's hap-sign-tool (developtools_hapsigner, Apache 2.0), written anew.
 */
object Signer {
    private const val WHO = "C=ZZ, O=msh, OU=Droidmony, CN="; private const val ROOT = "Droidmony Sideload Root"; private const val LEAF = "Droidmony Sideload Application"; private const val SOURCE = "droidmony sideload"
    class Keys(val root: ByteArray, val leaf: ByteArray, val key: PrivateKey, val serial: BigInteger)
    private fun name(cn: String) = seq(tlv(0x31, seq(oid("2.5.4.6"), tlv(0x13, "ZZ".toByteArray()))), tlv(0x31, seq(oid("2.5.4.10"), utf8("msh"))), tlv(0x31, seq(oid("2.5.4.11"), utf8("Droidmony"))), tlv(0x31, seq(oid("2.5.4.3"), utf8(cn))))
    private val ecdsa = seq(oid("1.2.840.10045.4.3.2")); private val sha = seq(oid("2.16.840.1.101.3.4.2.1"), tlv(5)); private val data = oid("1.2.840.113549.1.7.1")
    private fun sign(k: PrivateKey, b: ByteArray) = Signature.getInstance("SHA256withECDSA").run { initSign(k); update(b); sign() }
    private fun hash(vararg b: ByteArray) = MessageDigest.getInstance("SHA-256").run { b.forEach { update(it) }; digest() }

    /** The key, made at the first use. The root's private half is thrown away at once: it can never vouch for another key. */
    @Synchronized fun keys(dir: File): Keys {
        if (!dir.exists()) { val n = File(dir.path + ".new"); n.deleteRecursively(); if (!n.mkdirs()) throw IOException("$n"); fun pair() = KeyPairGenerator.getInstance("EC").run { initialize(ECGenParameterSpec("secp256r1")); generateKeyPair() }
            val r = pair(); val l = pair(); val from = Date(System.currentTimeMillis() - 86_400_000L * 3650); val to = Date(System.currentTimeMillis() + 86_400_000L * 7300); val yes = tlv(1, byteArrayOf(-1))
            fun cert(cn: String, k: PublicKey, ca: Boolean): ByteArray { val ext = if (ca) seq(seq(oid("2.5.29.19"), yes, octets(seq(yes))), seq(oid("2.5.29.15"), yes, octets(bits(byteArrayOf(6), 1)))) else seq(seq(oid("2.5.29.15"), yes, octets(bits(byteArrayOf(-128), 7)))); val body = seq(tlv(0xa0, int(2)), int(BigInteger(119, SecureRandom()).setBit(118)), ecdsa, name(ROOT), seq(time(from), time(to)), name(cn), k.encoded, tlv(0xa3, ext)); return seq(body, ecdsa, bits(sign(r.private, body))) }
            File(n, "root.der").writeBytes(cert(ROOT, r.public, true)); File(n, "app.der").writeBytes(cert(LEAF, l.public, false)); File(n, "app.key").writeBytes(l.private.encoded); if (!n.renameTo(dir)) throw IOException("$dir") }
        val leaf = File(dir, "app.der").readBytes(); return Keys(File(dir, "root.der").readBytes(), leaf, KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(File(dir, "app.key").readBytes())), (java.security.cert.CertificateFactory.getInstance("X.509").generateCertificate(leaf.inputStream()) as java.security.cert.X509Certificate).serialNumber)
    }
    private fun pem(b: ByteArray) = "-----BEGIN CERTIFICATE-----\n" + Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(b) + "\n-----END CERTIFICATE-----\n"
    private fun dn(c: java.security.cert.X509Certificate): String { val raw = c.subjectX500Principal.getName(javax.security.auth.x500.X500Principal.RFC2253); val parts = mutableListOf<String>(); val cur = StringBuilder(); var esc = false; for (ch in raw) { if (esc) { cur.append(ch); esc = false } else if (ch == '\\') { esc = true; cur.append(ch) } else if (ch == ',') { parts += cur.toString().trim(); cur.clear() } else cur.append(ch) }; if (cur.isNotEmpty()) parts += cur.toString().trim(); return parts.asReversed().joinToString(", ") }
    /** Parses public X.509 certificates (PEM or DER). */
    fun parseCerts(bytes: ByteArray): List<java.security.cert.X509Certificate> = java.security.cert.CertificateFactory.getInstance("X.509").generateCertificates(bytes.inputStream()).filterIsInstance<java.security.cert.X509Certificate>()
    /** Ensures public root CA certificates are present in `trusted_root_ca.json` without overwriting existing entries. */
    private fun atomicReplace(from: File, to: File) {
        try { java.nio.file.Files.move(from.toPath(), to.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE) }
        catch (_: java.nio.file.AtomicMoveNotSupportedException) { java.nio.file.Files.move(from.toPath(), to.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING) }
    }
    fun trustRoots(dir: File, blobs: List<ByteArray>): Boolean {
        val a = File(dir, "trusted_root_ca.json"); if (!a.isFile || blobs.isEmpty()) return false
        @Suppress("UNCHECKED_CAST") val roots = LinkedHashMap(Json.parse(a.readText()) as Map<String, Any?>); var added = false
        for (b in blobs) for (cert in parseCerts(b)) { val k = dn(cert); if (k.isNotEmpty() && !roots.containsKey(k)) { roots[k] = pem(cert.encoded); added = true } }
        if (added) { val n = File(a.path + ".new"); try { n.writeText(Json.write(roots)); n.setReadable(true, false); atomicReplace(n, a) } finally { n.delete() } }
        return added
    }

    /** Whether the publishers a container trusts (`dir`: its system/etc/security) include the key. */
    fun trusted(dir: File, k: Keys) = lists(dir, k) == null
    /** Adds it. True if that is new: HarmonyOS reads the lists when it starts, so this belongs before that. Everything that was there stays. */
    fun trust(dir: File, k: Keys): Boolean { for ((f, v) in lists(dir, k) ?: return false) { val n = File(f.path + ".new"); try { n.writeText(Json.write(v)); n.setReadable(true, false); atomicReplace(n, f) } finally { n.delete() } }; return true }
    private fun lists(dir: File, k: Keys): List<Pair<File, Map<String, Any?>>>? {
        val a = File(dir, "trusted_root_ca.json"); val b = File(dir, "trusted_apps_sources.json"); if (!a.isFile || !b.isFile) return emptyList()
        @Suppress("UNCHECKED_CAST") val roots = LinkedHashMap(Json.parse(a.readText()) as Map<String, Any?>); @Suppress("UNCHECKED_CAST") val all = LinkedHashMap(Json.parse(b.readText()) as Map<String, Any?>)
        val entry = linkedMapOf<String, Any?>("name" to SOURCE, "app-signing-cert" to WHO + LEAF, "profile-signing-certificate" to WHO + LEAF, "profile-debug-signing-certificate" to WHO + LEAF, "issuer-ca" to WHO + ROOT, "root-ca" to WHO + ROOT, "max-certs-path" to Num("2"), "critialcal-cert-extension" to listOf("keyusage"))
        val list = all["trust-app-source"] as List<*>; val p = pem(k.root); val old = list.firstOrNull { (it as? Map<*, *>)?.get("name") == SOURCE }; if (roots[WHO + ROOT] == p && old == entry) return null
        roots[WHO + ROOT] = p; all["trust-app-source"] = list.filter { it !== old } + entry; return listOf(a to roots, b to all)
    }

    // ---- packages ----
    private interface Bytes { val size: Long; fun read(at: Long, n: Int): ByteArray }
    private class RafBytes(private val f: RandomAccessFile) : Bytes {
        override val size = f.length()
        override fun read(at: Long, n: Int): ByteArray { if (at < 0 || n < 0 || at > size - n) throw IOException("a damaged zip"); val b = ByteArray(n); f.seek(at); f.readFully(b); return b }
    }
    private class ChannelBytes(private val c: FileChannel, private val base: Long = 0, override val size: Long = c.size() - base) : Bytes {
        override fun read(at: Long, n: Int): ByteArray { if (at < 0 || n < 0 || at > size - n) throw IOException("a damaged zip"); val b = ByteArray(n); val buf = ByteBuffer.wrap(b); var p = base + at
            while (buf.hasRemaining()) { val k = c.read(buf, p); if (k < 0) throw EOFException("the package is cut off"); p += k }; return b }
    }
    private class Item(val name: ByteArray, val head: ByteArray, val at: Long, val packed: Long, val method: Int) { val text = String(name); var to = 0L
        /** Code is mapped into memory straight from the package, so it has to begin on a page. */
        val code get() = method == 0 && (text.startsWith("libs/") || text.endsWith(".so") || text.endsWith(".abc") || text.endsWith(".an") || ".so." in text) }
    private class Zip(val b: Bytes) { val items = ArrayList<Item>(); val contents: Long
        init { val size = b.size; if (size < 22) throw IOException("not a HAP (no zip)"); val n = minOf(size, 65557L).toInt(); val t = le(read(size - n, n)); val e = (n - 22 downTo 0).firstOrNull { t.getInt(it) == 0x06054b50 && (t.getShort(it + 20).toInt() and 0xffff) == n - 22 - it } ?: throw IOException("not a HAP (no zip)")
            val count = t.getShort(e + 10).toInt() and 0xffff; val len = t.getInt(e + 12).toLong() and 0xffffffff; contents = t.getInt(e + 16).toLong() and 0xffffffff; if (count == 0xffff || contents + len != size - n + e || len > 1 shl 26) throw IOException("a damaged zip, or a kind not known here"); val d = le(read(contents, len.toInt())); var p = 0
            repeat(count) { if (p + 46 > len || d.getInt(p) != 0x02014b50) throw IOException("a damaged zip"); fun u(o: Int) = d.getShort(p + o).toInt() and 0xffff
                val nl = u(28); val next = p + 46 + nl + u(30) + u(32); if (next > len) throw IOException("a damaged zip"); val packed = d.getInt(p + 20).toLong() and 0xffffffff; val local = d.getInt(p + 42).toLong() and 0xffffffff; if (u(8) and 1 != 0) throw IOException("the HAP is encrypted"); if (local + 30 > contents) throw IOException("a damaged zip")
                val h = le(read(local, 30)); if (h.getInt(0) != 0x04034b50) throw IOException("a damaged zip"); val at = local + 30 + (h.getShort(26).toInt() and 0xffff) + (h.getShort(28).toInt() and 0xffff); if (at + packed > contents) throw IOException("a damaged zip"); items += Item(d.array().copyOfRange(p + 46, p + 46 + nl), d.array().copyOfRange(p, p + 46), at, packed, u(10)); p = next } }
        fun read(at: Long, n: Int): ByteArray = b.read(at, n)
        /** An item's contents, unpacked. */
        fun stream(i: Item, to: (ByteArray, Int) -> Unit) { var pos = i.at; var left = i.packed; val u = if (i.method == 0) null else if (i.method == 8) java.util.zip.Inflater(true) else throw IOException("${i.text}: packed in a way not known here"); val o = ByteArray(1 shl 16)
            try { while (left > 0) { val n = minOf(1L shl 16, left).toInt(); val chunk = b.read(pos, n); pos += n; left -= n; if (u == null) to(chunk, n) else { u.setInput(chunk, 0, n); while (true) { val k = u.inflate(o); if (k > 0) to(o, k) else break } } } } catch (e: java.util.zip.DataFormatException) { throw IOException("${i.text}: damaged") } finally { u?.end() } }
        fun text(name: String): String? { val i = items.firstOrNull { it.text == name } ?: return null; if (i.packed > 1 shl 24) throw IOException(name); val out = ByteArrayOutputStream()
            stream(i) { chunk, n -> if (out.size() + n > 1 shl 24) throw IOException(name); out.write(chunk, 0, n) }; return String(out.toByteArray()) } }
    private fun le(b: ByteArray) = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
    private val magic = "<hap sign block>".toByteArray(); private val older = "HAP Sig Block 42".toByteArray()
    private fun isSigned(z: Zip) = z.contents >= 32 && z.read(z.contents - 20, 16).let { it.contentEquals(magic) || it.contentEquals(older) }

    /** Whether somebody has signed the package (which does not say that HarmonyOS trusts them). */
    fun signed(f: File): Boolean = RandomAccessFile(f, "r").use { isSigned(Zip(RafBytes(it))) }

    class About(val bundle: String, val permissions: List<String>, val deviceTypes: List<String> = emptyList())
    class Inspection(val name: String, val bundle: String, val permissions: List<String>, val signed: Boolean, val deviceTypes: List<String> = emptyList()) {
        /** Whether this module is built for the given HarmonyOS device type, such as "phone", "tablet" or "2in1". Modules that do not name their types, or name "default", are kept. */
        fun runsOn(device: String): Boolean = deviceTypes.isEmpty() || "default" in deviceTypes || device in deviceTypes
    }
    /** Keeps modules compatible with `device`. On tablets, falls back to phone modules when no tablet `.hap` is present so phone-only apps stay installable. */
    fun <T> select(device: String, modules: Map<T, Inspection>): Map<T, Inspection> {
        val direct = modules.filterValues { it.runsOn(device) }
        val hasHap = modules.values.any { it.name.endsWith(".hap", true) }
        if (device != "tablet" || (if (hasHap) direct.values.any { it.name.endsWith(".hap", true) } else direct.isNotEmpty())) return direct
        return modules.filterValues { it.runsOn("tablet") || it.runsOn("phone") }
    }
    private fun about(z: Zip): About { val t = z.text("module.json") ?: z.text("config.json") ?: throw IOException("not a HAP (no module.json)"); val m = try { Json.parse(t) as Map<*, *> } catch (e: RuntimeException) { throw IOException("module.json cannot be read") }; val name = (m["app"] as? Map<*, *>)?.get("bundleName") as? String ?: throw IOException("module.json has no bundle name"); if (!Regex("[A-Za-z][A-Za-z0-9_.]{0,127}").matches(name)) throw IOException("a bad bundle name")
        val b = m["module"] as? Map<*, *>; val d = b?.get("deviceTypes") ?: b?.get("deviceType"); val types = (if (d is List<*>) d.mapNotNull { it as? String } else if (d is String) listOf(d) else emptyList()).distinct()
        return About(name, ((b?.get("requestPermissions") ?: b?.get("reqPermissions")) as? List<*>)?.mapNotNull { (it as? Map<*, *>)?.get("name") as? String }?.distinct() ?: emptyList(), types) }
    fun about(f: File): About = RandomAccessFile(f, "r").use { about(Zip(RafBytes(it))) }
    fun inspect(c: FileChannel, name: String = "app.hap"): Inspection { val z = Zip(ChannelBytes(c)); val a = about(z); return Inspection(name, a.bundle, a.permissions, isSigned(z), a.deviceTypes) }
    fun inspect(f: File): Inspection = RandomAccessFile(f, "r").use { val z = Zip(RafBytes(it)); val a = about(z); Inspection(f.name, a.bundle, a.permissions, isSigned(z), a.deviceTypes) }
    /** Inspects an .app bundle in place for STORED entries, spilling only DEFLATED modules with size bounds. */
    fun inspectApp(c: FileChannel, scratch: File): List<Inspection> {
        val outer = Zip(ChannelBytes(c)); val list = outer.items.filter { !it.text.endsWith("/") && (it.text.endsWith(".hap", true) || it.text.endsWith(".hsp", true)) }
        if (list.isEmpty()) throw IOException("no HAP inside"); if (list.size > 200) throw IOException("too many packages in .app")
        return list.map { i -> val nm = i.text.substringAfterLast('/')
            if (i.method == 0) { val z = Zip(ChannelBytes(c, i.at, i.packed)); val a = about(z); Inspection(nm, a.bundle, a.permissions, isSigned(z), a.deviceTypes) }
            else { scratch.mkdirs(); val tmp = File.createTempFile("inspect-", ".hap", scratch); try { var w = 0L; tmp.outputStream().use { o -> outer.stream(i) { b, n -> w += n; if (w > 4L shl 30) throw IOException("$nm: too large"); o.write(b, 0, n) } }; inspect(tmp).let { Inspection(nm, it.bundle, it.permissions, it.signed, it.deviceTypes) } } finally { tmp.delete() } } }
    }

    /** What the package may do, as the publisher would state it: an ordinary app, with the permissions its packages ask for (or `acls` if restricted). */
    private fun profile(k: Keys, a: About, acls: Collection<String>? = null): ByteArray = Json.write(linkedMapOf("version-name" to "2.0.0", "version-code" to Num("2"), "app-distribution-type" to "os_integration", "uuid" to UUID.nameUUIDFromBytes(a.bundle.toByteArray()).toString(), "validity" to linkedMapOf("not-before" to Num("1577836800"), "not-after" to Num("2524608000")), "type" to "release",
        "bundle-info" to linkedMapOf("developer-id" to "Droidmony", "distribution-certificate" to pem(k.leaf), "bundle-name" to a.bundle, "apl" to "normal", "app-feature" to "hos_normal_app", "app-identifier" to number(k, a)), "acls" to linkedMapOf("allowed-acls" to (acls?.distinct() ?: a.permissions)), "permissions" to linkedMapOf("restricted-permissions" to emptyList<String>()), "issuer" to "droidmony")).toByteArray()

    private fun number(k: Keys, a: About) = BigInteger(1, hash(k.leaf, a.bundle.toByteArray())).toString().take(18)

    /** PKCS#7 signed data. With `owner` it is about code: the content stays outside, and the app's number goes in. */
    private fun pkcs7(k: Keys, content: ByteArray, owner: String? = null): ByteArray { fun attr(o: String, v: ByteArray) = seq(oid(o), tlv(0x31, v))
        val l = (listOf(attr("1.2.840.113549.1.9.3", data), attr("1.2.840.113549.1.9.5", time(Date())), attr("1.2.840.113549.1.9.4", octets(hash(content)))) + listOfNotNull(owner?.let { attr("1.3.6.1.4.1.2011.2.376.1.4.1", utf8(it)) })).sortedWith { a, b -> (0 until minOf(a.size, b.size)).firstOrNull { a[it] != b[it] }?.let { (a[it].toInt() and 255) - (b[it].toInt() and 255) } ?: (a.size - b.size) }.toTypedArray()
        val who = seq(int(1), seq(name(ROOT), int(k.serial)), sha, tlv(0xa0, *l), ecdsa, octets(sign(k.key, tlv(0x31, *l)))); return seq(oid("1.2.840.113549.1.7.2"), tlv(0xa0, seq(int(1), tlv(0x31, sha), if (owner == null) seq(data, tlv(0xa0, octets(content))) else seq(data), tlv(0xa0, k.leaf), tlv(0x31, who)))) }

    // ---- code: HarmonyOS wants the part of the package that is run, and each library in it, sealed page by page (fs-verity) and signed on its own ----
    /** The sums of the pages of what is written into it, the sums of those, and so on up to a single one. */
    private class Seal : OutputStream() { private val page = ByteArray(4096); private var n = 0; private val m = MessageDigest.getInstance("SHA-256"); private val first = ByteArrayOutputStream(); var size = 0L
        override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
        override fun write(b: ByteArray, off: Int, len: Int) { var p = off; val end = off + len; size += len; while (p < end) { val k = minOf(4096 - n, end - p); System.arraycopy(b, p, page, n, k); n += k; p += k; if (n == 4096) full() } }
        private fun full() { page.fill(0, n, 4096); first.write(m.digest(page)); n = 0 }
        /** The tree (the top first, whole pages) and the sum at its top. */
        fun done(): Pair<ByteArray, ByteArray> { if (n > 0) full(); if (size == 0L) return ByteArray(0) to ByteArray(0); if (size <= 4096) return ByteArray(0) to first.toByteArray(); fun whole(b: ByteArray) = b.copyOf((b.size + 4095) / 4096 * 4096)
            val levels = arrayListOf(whole(first.toByteArray()))
            while (levels.last().size > 4096) { val l = levels.last(); val o = ByteArrayOutputStream(); for (p in l.indices step 4096) { m.update(l, p, 4096); o.write(m.digest()) }; levels += whole(o.toByteArray()) }; val t = ByteArrayOutputStream(); levels.asReversed().forEach { t.write(it) }; return t.toByteArray() to m.digest(levels.last()) } }
    private fun packed(n: Int, f: ByteBuffer.() -> Unit): ByteArray = le(ByteArray(n)).apply(f).array()
    /** What the block says of one file; `at`: where its tree is in the package, 0 if it is not there. */
    private fun sealed(k: Keys, owner: String, size: Long, tree: ByteArray, root: ByteArray, at: Long): ByteArray { val inside = if (at > 0) 1 else 0
        val about = packed(256) { put(1); put(1); put(12); put(0); putInt(0); putLong(size); put(root.copyOf(64)); position(112); putInt(inside); putInt(0); putLong(at) }; val sum = hash(about); val s = pkcs7(k, packed(44) { put("FSVerity".toByteArray()); putShort(1); putShort(32); put(sum) }, owner); val gap = (4 - s.size % 4) % 4
        return packed(60 + s.size + gap + inside * 88) { putInt(0); putInt(s.size); putInt(inside); putLong(size); position(52); putInt(inside); putInt(60 + s.size + gap); put(s); position(60 + s.size + gap); if (inside > 0) { putInt(1); putInt(80); putLong(tree.size.toLong()); putLong(at); put(root.copyOf(64)) } } }
    /** The block itself, for its place `at` in the package: `code` is the seal of the part that is run, `libraries` those of the files HarmonyOS takes out. */
    private fun code(k: Keys, owner: String, at: Long, code: Seal, libraries: List<Pair<String, Seal>>): ByteArray { val head = 32 + 3 * 12; val gap = ((4096 - (at + head) % 4096) % 4096).toInt(); val (tree, root) = code.done(); val whole = packed(4) { putInt(0xc1b5cc66.toInt()) } + sealed(k, owner, code.size, tree, root, at + head + gap)
        val names = libraries.map { it.first.toByteArray() }; val infos = libraries.map { (_, s) -> val (t, r) = s.done(); sealed(k, owner, s.size, t, r, 0) }; val letters = names.sumOf { it.size }; val base = 12 + 16 * names.size; val from = base + (letters + 3) / 4 * 4; var a = base; var b = from
        val native = packed(from + infos.sumOf { it.size }) { putInt(0x0ed2e720); putInt(capacity()); putInt(names.size); for (i in names.indices) { putInt(a); putInt(names[i].size); putInt(b); putInt(infos[i].size); a += names[i].size; b += infos[i].size }; names.forEach { put(it) }; position(from); infos.forEach { put(it) } }
        val start = head + gap + tree.size; return packed(start + 64 + whole.size + native.size) { putLong(-0x1fb93739ac760333L); putInt(1); putInt(capacity()); putInt(3); putInt(if (names.isEmpty()) 1 else 3); position(32); var p = start; for ((i, n) in listOf(64, whole.size, native.size).withIndex()) { putInt(i + 1); putInt(p); putInt(n); p += n }
            position(head + gap); put(tree); putInt(0x1e3831ab); put(1); put(1); put(12); position(start + 64); put(whole); put(native) } }

    /** Writes `from` anew as `to`: code first and on pages, an earlier signature left out, Droidmony's put on. `permissions` are those of all packages of the app together. */
    fun hap(from: File, to: File, k: Keys, permissions: Collection<String> = emptyList(), acls: Collection<String>? = null, progress: (Float) -> Unit = {}): About = RandomAccessFile(from, "r").use { r -> val z = Zip(RafBytes(r)); val own = about(z); val a = About(own.bundle, (own.permissions + permissions).distinct()); to.delete(); RandomAccessFile(to, "rw").use { o ->
        val order = z.items.sortedBy { if (it.code) 0 else if (it.method == 0) 1 else 2 }; var at = 0L; var first = true; var run = 0L; val total = order.sumOf { it.packed }.coerceAtLeast(1); val buf = ByteArray(1 shl 18)
        for (i in order) { val page = i.code || first; if (!i.code) first = false; val step = if (page || i.method == 0 && i.packed >= 1 shl 20 && i.text.startsWith("resources/resfile/")) 4096 else if (i.method == 0) 4 else 1; val pad = ((step - (at + 30 + i.name.size) % step) % step).toInt(); i.to = at; val c = le(i.head); c.putShort(8, (c.getShort(8).toInt() and 8.inv()).toShort()); c.putShort(30, 0); c.putShort(32, 0); c.putInt(42, at.toInt())
            val h = le(ByteArray(30 + i.name.size + pad)); h.putInt(0x04034b50); h.put(i.head, 6, 22); h.putShort(i.name.size.toShort()); h.putShort(pad.toShort()); h.put(i.name); o.write(h.array()); at += h.capacity(); if (page && !i.code && i.to > 0) run = at; r.seek(i.at); var left = i.packed; while (left > 0) { val n = r.read(buf, 0, minOf(buf.size.toLong(), left).toInt()); if (n < 0) throw EOFException("$from"); o.write(buf, 0, n); left -= n; at += n; progress(at.toFloat() / total * .7f) }; if (at > 0xf0000000L) throw IOException("the HAP is too large") }
        val dir = ByteArrayOutputStream(); order.forEach { dir.write(it.head); dir.write(it.name) }; val cd = dir.toByteArray()
        fun end(where: Long) = le(ByteArray(22)).apply { putInt(0, 0x06054b50); putShort(8, order.size.toShort()); putShort(10, order.size.toShort()); putInt(12, cd.size); putInt(16, where.toInt()) }.array()
        if (first) run = at; if (run % 4096 != 0L) throw IOException("the HAP has nothing but code")
        val mb = ByteArray(1 shl 20); val seal = Seal(); o.seek(0); var left = run; while (left > 0) { val n = minOf(mb.size.toLong(), left).toInt(); o.readFully(mb, 0, n); seal.write(mb, 0, n); left -= n }
        val libraries = order.filter { (it.text.startsWith("libs/") || it.text.endsWith(".an")) && !it.text.endsWith("/") }.map { i -> val x = Seal(); z.stream(i) { b, n -> x.write(b, 0, n) }; i.text to x }
        val profile = pkcs7(k, profile(k, a, acls)); val property = code(k, number(k, a), at + 48, seal, libraries).let { packed(12 + it.size) { putInt(0x30000001); putInt(it.size); putInt((at + 48).toInt()); put(it) } }
        fun le32(vararg v: Int) = le(ByteArray(v.size * 4)).apply { v.forEach { putInt(it) } }.array()
        // the sums: of each piece of 1 MB of the contents, the table and its end (as if the signature were not there), then of all of them with what is signed beside them
        val sums = ByteArrayOutputStream(); var pieces = 0; val m = MessageDigest.getInstance("SHA-256")
        fun piece(b: ByteArray, from: Int, n: Int) { m.update(0xa5.toByte()); m.update(le32(n)); m.update(b, from, n); sums.write(m.digest()); pieces++ }
        fun all(b: ByteArray) { var p = 0; while (p < b.size) { val n = minOf(1 shl 20, b.size - p); piece(b, p, n); p += n } }
        o.seek(0); left = at; while (left > 0) { val n = minOf(mb.size.toLong(), left).toInt(); o.readFully(mb, 0, n); piece(mb, 0, n); left -= n; progress(.7f + .3f * (at - left) / at) }; all(cd); all(end(at)); val sum = hash(byteArrayOf(0x5a), le32(pieces), sums.toByteArray(), property, profile)
        val signature = pkcs7(k, le32(2, 1, 40, 0x201, 32) + sum); val heads = 36; val block = le32(0x20000003, property.size, heads, 0x20000002, profile.size, heads + property.size, 0x20000000, signature.size, heads + property.size + profile.size) + property + profile + signature; val size = block.size + 32; o.seek(at); o.write(block); o.write(le(ByteArray(32)).apply { putInt(3); putLong(size.toLong()); put(magic); putInt(3) }.array()); o.write(cd); o.write(end(at + size)) }; a }
}

/** For trying: KEYS IN OUT. On a phone: CLASSPATH=the apk, app_process / droidmony.SignerKt */
fun main(a: Array<String>) { val x = Signer.hap(File(a[1]), File(a[2]), Signer.keys(File(a[0]))); println("${x.bundle} ${x.permissions}") }
