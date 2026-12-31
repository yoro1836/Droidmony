package droidmony

import java.io.*
import java.util.zip.*
import kotlin.test.*

/** The signer against OpenSSL and, if DROIDMONY_SIGNER names OpenHarmony's hap-sign-tool.jar, against that; DROIDMONY_HAP can name a real package. */
class SignerTest {
    private fun sh(d: File, vararg c: String): Pair<Int, String> { val p = ProcessBuilder(*c).directory(d).redirectErrorStream(true).start(); val t = p.inputStream.bufferedReader().readText(); return p.waitFor() to t }
    private fun made(f: File) = ZipOutputStream(f.outputStream()).use { z -> fun put(n: String, b: ByteArray, plain: Boolean) { val e = ZipEntry(n); if (plain) { e.method = ZipEntry.STORED; e.size = b.size.toLong(); e.crc = CRC32().apply { update(b) }.value }; z.putNextEntry(e); z.write(b); z.closeEntry() }
        put("module.json", """{"app":{"bundleName":"dev.msh.test"},"module":{"name":"entry","requestPermissions":[{"name":"ohos.permission.INTERNET"}]}}""".toByteArray(), false); put("resources/base/media/a.png", ByteArray(3001) { it.toByte() }, true); put("libs/arm64-v8a/libx.so", ByteArray(2_500_000) { (it * 7).toByte() }, true); put("ets/modules.abc", ByteArray(5000) { 3 }, true) }
    private fun contents(f: File) = ZipFile(f).use { z -> z.entries().asSequence().associate { it.name to z.getInputStream(it).readBytes().contentHashCode() } }

    @Test fun signs() { val d = File(System.getProperty("java.io.tmpdir"), "sign-test-" + System.nanoTime()); d.mkdirs()
        try { val k = Signer.keys(File(d, "keys")); assertContentEquals(k.leaf, Signer.keys(File(d, "keys")).leaf); val a = File(d, "a.hap"); made(a); assertFalse(Signer.signed(a))
            for (from in listOfNotNull(a, System.getenv("DROIDMONY_HAP")?.let { File(it) })) { val b = File(d, "b.hap"); val x = Signer.hap(from, b, k, listOf("ohos.permission.CAMERA")); assertTrue(Signer.signed(b)); assertTrue("ohos.permission.CAMERA" in x.permissions); assertEquals(contents(from), contents(b))
                val again = File(d, "c.hap"); Signer.hap(b, again, k); assertEquals(contents(b), contents(again))
                RandomAccessFile(b, "r").use { r -> val t = ByteArray(r.length().toInt()); r.readFully(t); if (from === a) for (n in listOf("libs/arm64-v8a/libx.so", "ets/modules.abc")) { val i = String(t, Charsets.ISO_8859_1).indexOf(n); val extra = (t[i - 2].toInt() and 255) or (t[i - 1].toInt() and 255 shl 8); assertEquals(0, (i + n.length + extra) % 4096, n) } }
                System.getenv("DROIDMONY_SIGNER")?.let { val r = sh(d, "java", "-jar", it, "verify-app", "-inFile", b.path, "-outCertChain", "o.cer", "-outProfile", "o.p7b", "-inForm", "zip"); assertTrue(r.first == 0 && "verify-app success" in r.second.lowercase(), r.second); val v = sh(d, "/usr/bin/openssl", "smime", "-verify", "-inform", "DER", "-in", "o.p7b", "-noverify"); assertEquals(0, v.first, v.second); assertTrue(x.bundle in v.second, v.second) } }
            File(d, "keys/root.der").copyTo(File(d, "root.der")); val v = sh(d, "/bin/sh", "-c", "O=/usr/bin/openssl; \$O x509 -inform DER -in root.der -out r.pem && \$O x509 -inform DER -in keys/app.der -out l.pem && \$O verify -CAfile r.pem l.pem"); assertEquals(0, v.first, v.second)
            val bad = File(d, "bad.hap"); bad.writeBytes(ByteArray(100)); assertFailsWith<IOException> { Signer.hap(bad, File(d, "x.hap"), k) }
        } finally { d.deleteRecursively() } }

    @Test fun trusted() { val d = File(System.getProperty("java.io.tmpdir"), "trust-test-" + System.nanoTime()); d.mkdirs()
        try { val k = Signer.keys(File(d, "keys")); assertFalse(Signer.trusted(d, k)); assertFalse(File(d, "trusted_root_ca.json").exists()); File(d, "trusted_root_ca.json").writeText("{\"C=A\":\"x\"}"); File(d, "trusted_apps_sources.json").writeText("{\"version\":\"1\",\"trust-app-source\":[{\"name\":\"one\"}]}")
            assertFalse(Signer.trusted(d, k)); assertTrue(Signer.trust(d, k)); assertTrue(Signer.trusted(d, k)); assertFalse(Signer.trust(d, k)); val s = (Json.parse(File(d, "trusted_apps_sources.json").readText()) as Map<*, *>)["trust-app-source"] as List<*>; assertEquals(2, s.size); assertEquals("one", (s[0] as Map<*, *>)["name"]); assertEquals("x", (Json.parse(File(d, "trusted_root_ca.json").readText()) as Map<*, *>)["C=A"])
            assertTrue(Signer.trust(d, Signer.keys(File(d, "other")))); assertEquals(2, ((Json.parse(File(d, "trusted_apps_sources.json").readText()) as Map<*, *>)["trust-app-source"] as List<*>).size)
        } finally { d.deleteRecursively() } }

    @Test fun trustRootsAddsWithoutOverwriting() { val d = File(System.getProperty("java.io.tmpdir"), "roots-test-" + System.nanoTime()); d.mkdirs()
        try { val k = Signer.keys(File(d, "keys")); val f = File(d, "trusted_root_ca.json"); f.writeText("{\"C=A\":\"keep\"}")
            val pem = "-----BEGIN CERTIFICATE-----\n" + java.util.Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(k.root) + "\n-----END CERTIFICATE-----\n"
            assertTrue(Signer.trustRoots(d, listOf(pem.toByteArray())))
            assertFalse(Signer.trustRoots(d, listOf(pem.toByteArray())))
            val m = Json.parse(f.readText()) as Map<*, *>
            assertEquals("keep", m["C=A"])
            assertTrue(m.containsKey("C=ZZ, O=msh, OU=Droidmony, CN=Droidmony Sideload Root"))
        } finally { d.deleteRecursively() } }

    @Test fun inspectAndAcls() { val d = File(System.getProperty("java.io.tmpdir"), "inspect-test-" + System.nanoTime()); d.mkdirs()
        try { val k = Signer.keys(File(d, "keys")); val unsigned = File(d, "u.hap"); made(unsigned)
            java.nio.channels.FileChannel.open(unsigned.toPath()).use { ch ->
                val i = Signer.inspect(ch, "u.hap"); assertEquals("dev.msh.test", i.bundle); assertFalse(i.signed); assertEquals(listOf("ohos.permission.INTERNET"), i.permissions) }
            val fullAcl = File(d, "full.hap"); Signer.hap(unsigned, fullAcl, k, listOf("ohos.permission.CAMERA"))
            val emptyAcl = File(d, "noacl.hap"); Signer.hap(unsigned, emptyAcl, k, listOf("ohos.permission.CAMERA"), acls = emptyList())
            java.nio.channels.FileChannel.open(emptyAcl.toPath()).use { ch ->
                val i = Signer.inspect(ch, "noacl.hap"); assertTrue(i.signed); assertEquals("dev.msh.test", i.bundle) }
            val fullBytes = String(fullAcl.readBytes(), Charsets.ISO_8859_1).filter { !it.isWhitespace() }
            val emptyBytes = String(emptyAcl.readBytes(), Charsets.ISO_8859_1).filter { !it.isWhitespace() }
            assertTrue("\"allowed-acls\":[\"ohos.permission.INTERNET\",\"ohos.permission.CAMERA\"]" in fullBytes)
            assertTrue("\"allowed-acls\":[]" in emptyBytes)
            assertEquals(contents(unsigned), contents(emptyAcl))

            // .app with one STORED unsigned .hap and one DEFLATED signed .hsp
            val appFile = File(d, "bundle.app"); val uBytes = unsigned.readBytes(); val sBytes = emptyAcl.readBytes()
            ZipOutputStream(appFile.outputStream()).use { z ->
                val stored = ZipEntry("entry-unsigned.hap").apply { method = ZipEntry.STORED; size = uBytes.size.toLong(); crc = CRC32().apply { update(uBytes) }.value }
                z.putNextEntry(stored); z.write(uBytes); z.closeEntry()
                val deflated = ZipEntry("sub/feature-signed.hsp").apply { method = ZipEntry.DEFLATED }
                z.putNextEntry(deflated); z.write(sBytes); z.closeEntry()
            }
            val scratch = File(d, "scratch")
            val mods = java.nio.channels.FileChannel.open(appFile.toPath()).use { Signer.inspectApp(it, scratch) }
            assertEquals(2, mods.size)
            assertEquals("entry-unsigned.hap", mods[0].name); assertFalse(mods[0].signed); assertEquals("dev.msh.test", mods[0].bundle)
            assertEquals("feature-signed.hsp", mods[1].name); assertTrue(mods[1].signed); assertEquals("dev.msh.test", mods[1].bundle)
            assertTrue(scratch.listFiles().orEmpty().isEmpty())
        } finally { d.deleteRecursively() } }

    @Test fun moduleDeviceTypes() { val d = File(System.getProperty("java.io.tmpdir"), "types-test-" + System.nanoTime()); d.mkdirs()
        fun hap(name: String, module: String): File { val f = File(d, name); ZipOutputStream(f.outputStream()).use { z -> z.putNextEntry(ZipEntry("module.json")); z.write("""{"app":{"bundleName":"dev.msh.test"},"module":$module}""".toByteArray()); z.closeEntry() }; return f }
        try {
            val phone = hap("phone.hap", """{"name":"entry","deviceTypes":["phone","tablet"]}""")
            val pc = hap("pc.hap", """{"name":"entry","deviceTypes":["2in1"]}""")
            val both = hap("both.hap", """{"name":"entry","deviceTypes":["phone","2in1"],"requestPermissions":[{"name":"ohos.permission.CAMERA"}]}""")
            val none = hap("none.hap", """{"name":"entry"}""")
            val legacy = hap("legacy.hap", """{"name":"entry","deviceType":"phone"}""")
            val generic = hap("generic.hap", """{"name":"entry","deviceTypes":["default"]}""")
            val i = Signer.inspect(phone); assertEquals(listOf("phone", "tablet"), i.deviceTypes); assertTrue(i.runsOn("phone")); assertFalse(i.runsOn("2in1"))
            assertTrue(Signer.inspect(pc).runsOn("2in1")); assertFalse(Signer.inspect(pc).runsOn("phone"))
            val b = Signer.inspect(both); assertTrue(b.runsOn("phone") && b.runsOn("2in1")); assertEquals(listOf("ohos.permission.CAMERA"), b.permissions)
            assertTrue(Signer.inspect(none).runsOn("phone") && Signer.inspect(none).runsOn("2in1")); assertTrue(Signer.inspect(legacy).runsOn("phone"))
            assertTrue(Signer.inspect(generic).runsOn("phone") && Signer.inspect(generic).runsOn("2in1"))
            // the types survive inspectApp for STORED and DEFLATED entries
            val app = File(d, "devices.app"); val wear = hap("wear.hap", """{"name":"entry","deviceTypes":["wearable"]}""")
            ZipOutputStream(app.outputStream()).use { z -> for ((n, f) in listOf("phone.hap" to phone, "wear.hap" to wear)) { val bytes = f.readBytes(); val e = ZipEntry(n); if (n == "phone.hap") { e.method = ZipEntry.STORED; e.size = bytes.size.toLong(); e.crc = CRC32().apply { update(bytes) }.value }; z.putNextEntry(e); z.write(bytes); z.closeEntry() } }
            val mods = java.nio.channels.FileChannel.open(app.toPath()).use { Signer.inspectApp(it, File(d, "scratch")) }
            assertEquals(listOf("phone", "tablet"), mods.first { it.name == "phone.hap" }.deviceTypes)
            assertFalse(mods.first { it.name == "wear.hap" }.runsOn("phone"))
            // Signer.select(): tablet falls back to phone modules when no tablet .hap is present, but prefers tablet .hap when available
            val phoneOnly = Signer.inspect(hap("entry-phone.hap", """{"name":"entry","deviceTypes":["phone"]}"""))
            val tabletOnly = Signer.inspect(hap("entry-tablet.hap", """{"name":"entry","deviceTypes":["tablet"]}"""))
            val sharedHsp = Signer.inspect(hap("common.hsp", """{"name":"common","deviceTypes":["phone","tablet"]}"""))
            val wearOnly = Signer.inspect(wear)
            val pcOnly = Signer.inspect(pc)
            assertEquals(setOf("p"), Signer.select("tablet", mapOf("p" to phoneOnly, "w" to wearOnly)).keys)
            assertEquals(setOf("p", "h"), Signer.select("tablet", mapOf("p" to phoneOnly, "h" to sharedHsp, "w" to wearOnly)).keys)
            assertEquals(setOf("t", "h"), Signer.select("tablet", mapOf("p" to phoneOnly, "t" to tabletOnly, "h" to sharedHsp, "w" to wearOnly)).keys)
            assertTrue(Signer.select("tablet", mapOf("w" to wearOnly, "c" to pcOnly)).isEmpty())
            assertEquals(setOf("p"), Signer.select("phone", mapOf("p" to phoneOnly, "t" to tabletOnly, "c" to pcOnly)).keys)
            assertEquals(setOf("c"), Signer.select("2in1", mapOf("p" to phoneOnly, "t" to tabletOnly, "c" to pcOnly)).keys)
        } finally { d.deleteRecursively() } }
}
