package droidmony

import java.io.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import kotlin.test.*

/** Containers from an older Droidmony meet a newer one. With small stand-ins for the firmware's files; DROIDMONY_LIBC can name a real C library. */
class UpgradeTest {
    private val d = File(System.getProperty("java.io.tmpdir"), "upgrade-test-" + System.nanoTime()).also { it.mkdirs() }
    @AfterTest fun end() { d.deleteRecursively() }
    private fun File.put(p: String, t: String): File { val f = File(this, p); f.parentFile.mkdirs(); f.writeText(t); return f }
    private fun File.text(p: String) = File(this, p).let { if (it.isFile) it.readText() else null }

    /** One executable segment: "mov x8, #nr; svc #0" for each number, and a jump within. */
    private fun library(vararg nr: Int): ByteArray { val b = ByteBuffer.allocate(4096).order(ByteOrder.LITTLE_ENDIAN); b.putInt(0, 0x464c457f); b.putLong(32, 64); b.putShort(56, 1); b.putInt(64, 1); b.putInt(68, 5); b.putLong(72, 0); b.putLong(80, 0); b.putLong(96, 4096); b.putLong(104, 5000); var o = 512; for (n in nr) { b.putInt(o, 0xd2800008.toInt() or (n shl 5)); b.putInt(o + 4, 0xd4000001.toInt()); b.putInt(o + 8, 0x14000001); o += 12 }; return b.array() }
    private fun archive(name: String, calls: String = "X(1) X(2)", entry: String = "0x7000", vararg files: Pair<String, String>): () -> InputStream { val x = File(d, name); for (n in listOf("root", "phone", "pc", "recovery")) File(x, n).mkdirs(); x.put("numbers/calls", calls); x.put("numbers/entry", entry); for ((p, t) in files) x.put(p, t)
        val p = ProcessBuilder("/bin/sh", "-c", "COPYFILE_DISABLE=1 tar -C $name -cf $name.tar --format ustar root phone pc recovery numbers").directory(d).start(); assertEquals(0, p.waitFor()); return { File(d, "$name.tar").inputStream() } }
    private val mic = """<adapter name="primary">
        <pipe name="primary_input" role="input">
            <paProp lib="libmodule-hdi-source.z.so" role="source" moduleName="Built_in_mic"/>
            <streamProps>
                <streamProp format="s16le" sampleRates="48000" channelLayout="CH_LAYOUT_STEREO" bufferSize="3840" supportDevices="Builtin_Mic_In"/>
                <streamProp format="s16le" sampleRates="16000" channelLayout="CH_LAYOUT_MONO" bufferSize="640" supportDevices="Builtin_Mic_In, Bt_SCO_In"/>
            </streamProps>
            <attributes><attribute name="flag" value="AUDIO_INPUT_FLAG_NORMAL"/></attributes>
        </pipe>
        <device name="Builtin_Mic_In" type="DEVICE_TYPE_MIC" supportPipes="primary_input,primary_input_AI"/>
        <device name="Bt_SCO_In" type="DEVICE_TYPE_SCO" supportPipes="primary_input"/>
    </adapter>"""

    @Test fun recognition() {
        val policy = "vendor/etc/audio/audio_policy_config.xml"
        val strategy = "system/etc/audio/audio_source_strategy.xml"
        val driver = archive("voice", files = arrayOf("root/vendor/lib64/libaudio_primary_impl.z.so" to "driver"))
        fun phone(id: String): File = firmware(id).also { File(it, "root").put(policy, mic); File(it, "root/system/etc/audio").mkdirs() }
        val c = phone("speech"); val r = File(c, "root")
        Firmware.adjust(c, "phone", old); born(c, "old")
        val box = Upgrade.Box(c, "phone", conf("speech"))
        assertTrue(Upgrade.run(box, null, "2", "driver", 1, mine = driver))
        val updated = r.text(policy)!!
        val parser = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
        val pipes = parser.parse(updated.byteInputStream()).getElementsByTagName("pipe")
        val route = parser.parse(r.text(strategy)!!.byteInputStream()).getElementsByTagName("item").item(0).attributes
        assertEquals(2, pipes.length); assertEquals("AUDIO_INPUT_FLAG_VOICE_RECOGNITION", route.getNamedItem("audioFlag").nodeValue)
        assertEquals(route.getNamedItem("pipe").nodeValue, pipes.item(1).attributes.getNamedItem("name").nodeValue)
        assertTrue(updated.contains(mic.substringAfter("<adapter name=\"primary\">").substringBefore("</pipe>") + "</pipe>"))
        assertTrue(updated.contains("""name="Bt_SCO_In" type="DEVICE_TYPE_SCO" supportPipes="primary_input""""))
        assertEquals(updated, Firmware.voice(updated))
        Firmware.overlay(c, "phone", null, false, mine = driver)
        assertEquals(updated, r.text(policy))
        assertTrue(Upgrade.run(box, null, "1", "old", 2, mine = old))
        assertEquals(mic, r.text(policy)); assertNull(r.text(strategy))
        val has = phone("other"); val custom = File(has, "root")
        custom.put(strategy, "existing")
        Firmware.adjust(has, "phone", driver)
        assertEquals("existing", custom.text(strategy)); assertEquals(mic, custom.text(policy))
        for ((id, other) in listOf("pc" to "pc", "vendor" to "phone", "edited" to "phone")) {
            val boxDir = phone(id); val files = File(boxDir, "root")
            val edited = File(boxDir, "edited")
            if (id == "vendor") files.put("vendor/etc/audio/audio_source_strategy.xml", "provided")
            if (id == "edited") { edited.put(policy, mic); files.put(policy, "custom") }
            Firmware.overlay(boxDir, other, edited, true, mine = driver)
            assertNull(files.text(strategy)); assertEquals(if (id == "edited") "custom" else mic, files.text(policy))
        }
        for (other in listOf(sound, mic.replace("16000", "48000"), mic.replace("Builtin_Mic_In,", "Other_Mic,"),
            mic.replace("primary_input_AI", "primary_input_voice_recognition"))) assertEquals(other, Firmware.voice(other))
    }

    private val sound = "<adapter name=\"primary\"><pipe name=\"a\">x</pipe>\n<pipe name=\"b\">FLAG_FAST</pipe><p supportPipes=\"a,b\"/></adapter>"
    private fun firmware(id: String): File { val c = File(d, id); val r = File(c, "root"); r.put("system/lib/ld-musl-aarch64.so.1", "").writeBytes(library(1, 2, 3)); r.put("system/etc/init/a.cfg", "firmware a"); r.put("system/etc/init/b.cfg", "firmware b"); r.put("vendor/lib64/theirs.so", "theirs"); r.put("vendor/etc/audio/audio_policy_config.xml", sound); r.put("data/user", "mine"); r.put("dev/msh_tee/key", "secret"); c.put("recovery/bin/updater", "u"); return c }
    private fun conf(id: String) = File(d, "$id.conf")
    private fun born(c: File, parts: String) { val r = Settings(); r[Record.LEVEL] = "${Upgrade.LEVEL}"; r[Record.PARTS] = parts; r[Record.APP] = "1.0"; Record.write(c, r) }
    private val old get() = archive("old", files = arrayOf("root/system/etc/init/a.cfg" to "off", "root/vendor/etc/fstab" to "one", "phone/vendor/lib64/m/l.so" to "one", "root/vendor/lib64/gone.so" to "x", "recovery/lib64/r.so" to "one"))
    private val new get() = archive("new", "X(1) X(3)", "0x9000", "root/system/etc/init/b.cfg" to "off", "root/vendor/etc/fstab" to "two", "phone/vendor/lib64/m/l.so" to "two", "root/vendor/etc/more" to "two", "recovery/lib64/r.so" to "two")

    private fun after(c: File) { val r = File(c, "root"); assertEquals("firmware a", r.text("system/etc/init/a.cfg")); assertEquals("off", r.text("system/etc/init/b.cfg")); assertEquals("two", r.text("vendor/etc/fstab")); assertEquals("two", r.text("vendor/lib64/m/l.so")); assertEquals("two", r.text("vendor/etc/more")); assertNull(r.text("vendor/lib64/gone.so")); assertEquals("theirs", r.text("vendor/lib64/theirs.so"))
        assertEquals("mine", r.text("data/user")); assertEquals("secret", r.text("dev/msh_tee/key")); val (l, s) = Firmware.library(library(1, 2, 3), 0x9000, setOf(1, 3)); assertContentEquals(l, File(r, "system/lib/ld-musl-aarch64.so.1").readBytes()); assertContentEquals(s, File(r, "system/lib/ld-musl-aarch64.so.1.stubs").readBytes()); assertTrue(File(c, "root").walk().none { it.name.endsWith(".msh-new") }) }

    @Test fun library() { for (x in listOfNotNull(library(1, 2, 3, 220), System.getenv("DROIDMONY_LIBC")?.let { File(it).readBytes() })) { val l = Firmware.library(x.copyOf(), 0x7000, setOf(1, 3, 56, 57)).first; assertFalse(x.contentEquals(l)); assertContentEquals(x, Firmware.pristine(l)); assertContentEquals(x, Firmware.pristine(x.copyOf())) } }

    @Test fun upgrades() { val c = firmware("d1"); Firmware.adjust(c, "phone", old); born(c, "old"); val r = File(c, "root"); assertEquals("off", r.text("system/etc/init/a.cfg")); assertEquals("firmware a", c.text("original/system/etc/init/a.cfg")); assertFalse("FLAG_FAST" in r.text("vendor/etc/audio/audio_policy_config.xml")!!); assertEquals(sound, c.text("original/vendor/etc/audio/audio_policy_config.xml"))
        val box = Upgrade.Box(c, "phone", conf("d1")); assertFalse(Upgrade.run(box, null, "1.0", "old", 5, mine = old)); assertTrue(Upgrade.due(Record.read(c), "new")); val seen = ArrayList<Float>(); assertTrue(Upgrade.run(box, null, "1.1", "new", 7, ear = { p, n, all -> seen += p.whole(n, all) }, mine = new)); after(c); assertEquals(seen.sorted(), seen); assertTrue(seen.size > 6 && seen.last() <= 1f); assertEquals(1f, Upgrade.Part.entries.last().whole(1, 1), .001f); assertEquals("two", c.text("recovery/lib64/r.so")); assertEquals("u", c.text("recovery/bin/updater"))
        val x = Record.read(c); assertEquals("1.1", x[Record.APP]); assertFalse(Upgrade.due(x, "new")); val e = Record.events(x).single(); assertEquals("1.0", e.from); assertEquals("1.1", e.to); assertEquals(7, e.at)
        assertTrue(Upgrade.run(box, null, "1.2", "old", 8, mine = old)); assertEquals("off", r.text("system/etc/init/a.cfg")); assertEquals("firmware b", r.text("system/etc/init/b.cfg")); assertNull(r.text("vendor/etc/more")); assertEquals(2, Record.events(Record.read(c)).size) }

    /** HUAWEI's file of camera names is put aside where it needs SVE, unchanged, and stays away with the next version; one without SVE stays where it is. */
    @Test fun cameraNames() { val p = "vendor/lib64/passthrough/libcamera_vendor_tag_service_1.0.z.so"; val nop = byteArrayOf(0x1f, 0x20, 0x03, 0xd5.toByte()); val cntw = byteArrayOf(0xeb.toByte(), 0xe3.toByte(), 0xa0.toByte(), 0x04)
        assertTrue(Firmware.sve(nop + cntw)); assertFalse(Firmware.sve(nop + nop)); assertFalse(Firmware.sve(byteArrayOf(0, 0) + cntw + byteArrayOf(0, 0))); assertFalse(Firmware.sve(byteArrayOf(1)))
        for (body in listOf(nop + cntw, nop + nop)) { val sve = body.contentEquals(nop + cntw); val c = firmware("names-$sve"); c.put("root/$p", "").writeBytes(body); Firmware.adjust(c, "phone", old); born(c, "old")
            for (again in listOf(false, true)) { if (again) assertTrue(Upgrade.run(Upgrade.Box(c, "phone", conf("names")), null, "1.1", "new", 1, mine = new)); assertEquals(!sve, File(c, "root/$p").exists()); assertContentEquals(body, File(c, if (sve) "original/$p" else "root/$p").readBytes()) } } }

    /** A list for the camera app that an earlier version shortened is the firmware's again after an upgrade. */
    @Test fun cameraProfiles() { val p = "sys_prod/etc/camera/CameraProfiles.json"; val c = firmware("cameras"); c.put("root/$p", "whole"); Firmware.adjust(c, "phone", old); assertEquals("whole", c.text("root/$p")); born(c, "old"); c.put("root/$p", "short"); c.put("original/$p", "whole")
        assertTrue(Upgrade.run(Upgrade.Box(c, "phone", conf("cameras")), null, "1.1", "new", 1, mine = new)); assertEquals("whole", c.text("root/$p")); assertEquals(null, c.text("original/$p")) }

    @Test fun rotationPlugin() {
        val sdk = "system/lib64/platformsdk"; val agent = "$sdk/libmotion_agent.z.so"; val driver = "$sdk/libmsh_rotation.z.so"
        val manager = "$sdk/libscreen_session_manager.z.so"; val original = "before\u0000/$agent\u0000after"
        val withRotation = archive("rotation", files = arrayOf("phone/$driver" to "motion"))
        for (kind in listOf("phone", "tablet", "pc")) {
            val c = firmware(kind); c.put("root/$agent", "other sensors"); c.put("root/$manager", original)
            Firmware.adjust(c, kind, old)
            Firmware.overlay(c, kind, null, false, mine = withRotation)
            assertEquals("other sensors", c.text("root/$agent"))
            assertEquals(if (kind != "pc") original.replace(agent, driver) else original, c.text("root/$manager"))
            Firmware.overlay(c, kind, null, false, mine = old)
            assertEquals(original, c.text("root/$manager")); assertNull(c.text("root/$driver"))
        }
    }

    @Test fun tablet() {
        fun of(name: String, type: String): String { val r = File(d, "kind-$name"); r.put("sys_prod/etc/param/hw_defaults.para", "const.a=1\nconst.product.devicetype=$type\n"); r.put("system/etc/param/ohos.para", "const.product.devicetype=default\n"); return Firmware.kind(r) }
        assertEquals(listOf("tablet", "phone", "pc", "phone"), listOf(of("t", "tablet"), of("p", "phone"), of("c", "2in1"), of("x", "tv")))
        val mine = archive("tablet", files = arrayOf("phone/vendor/etc/one" to "for a phone", "pc/vendor/etc/two" to "for a computer"))
        val c = firmware("tablet"); Firmware.adjust(c, "tablet", mine); assertEquals("for a phone", c.text("root/vendor/etc/one")); assertNull(c.text("root/vendor/etc/two"))
    }

    /** Broken off after any number of bytes of the archive, the next start gets it right. */
    @Test fun brokenOff() { val all = new().use { it.readBytes() }; for (pass in 1..4) for (n in listOf(600, 3000, 5000, 7000, 9000, 12000)) { val c = firmware("x$pass-$n"); Firmware.adjust(c, "phone", old); born(c, "old"); val box = Upgrade.Box(c, "phone", conf("x")); var k = 0
        val cut = { if (++k == pass) object : InputStream() { var at = 0; override fun read(): Int = if (at >= n) throw IOException("no space") else if (at >= all.size) -1 else all[at++].toInt() and 255 } else ByteArrayInputStream(all) }
        try { Upgrade.run(box, null, "1.1", "new", 1, mine = cut) } catch (e: IOException) { val r = Record.read(c); assertTrue("no space" in r[Record.FAILED]); assertTrue(Upgrade.due(r, "new")); assertTrue(Upgrade.run(box, null, "1.1", "new", 2, mine = new)) }
        after(c); assertEquals("", Record.read(c)[Record.FAILED]); assertEquals("firmware b", c.text("original/system/etc/init/b.cfg")); assertNull(c.text("original/vendor/etc/more")) } }

    /** Made before there was a record: what is there cannot be told from the firmware's, and is only replaced. */
    @Test fun soundChip() { val r = File(java.nio.file.Files.createTempDirectory("sound").toFile(), "root"); r.put("chip_prod/etc/audio/algorithm/algorithm_ABC_normal.xml", ""); r.put("chip_prod/etc/audio/voip/x.xml", ""); r.put("chip_prod/etc/audio/DA_x/mixer_paths_ABC.xml", "")
        assertTrue(Firmware.sound(r).isEmpty()); r.put("vendor/lib64/librecord_post_edit.z.so", ""); assertEquals(mapOf("product_name" to "ABC\u0000", "codec_name" to "DA_x\u0000"), Firmware.sound(r)); r.parentFile.deleteRecursively() }
    @Test fun withoutRecord() { val c = firmware("d3"); Firmware.adjust(c, "phone", old); File(c, "original").deleteRecursively(); File(c, "laid").delete(); c.put("msh.version", "1"); assertTrue(Upgrade.run(Upgrade.Box(c, "phone", conf("d3")), null, "1.1", "new", 1, mine = new)); assertNull(c.text("msh.version")); assertEquals("two", c.text("root/vendor/etc/fstab")); assertNull(c.text("original/system/etc/init/a.cfg")); assertContentEquals(library(1, 2, 3), File(c, "original/system/lib/ld-musl-aarch64.so.1").readBytes()); assertContentEquals(Firmware.library(library(1, 2, 3), 0x9000, setOf(1, 3)).first, File(c, "root/system/lib/ld-musl-aarch64.so.1").readBytes()); assertEquals(Upgrade.LEVEL, Record.level(Record.read(c))) }

    @Test fun linked() { val a = firmware("a"); Firmware.adjust(a, "phone", old); born(a, "old"); val b = File(d, "b"); File(a, "laid").copyTo(File(b, "laid")); File(a, "original").copyRecursively(File(b, "original")); File(a, "root/system/lib").copyRecursively(File(b, "root/system/lib")); File(a, "root/vendor/etc").copyRecursively(File(b, "root/vendor/etc")); Files.createSymbolicLink(File(b, "root/vendor/lib64").toPath(), File(a, "root/vendor/lib64").toPath()); File(a, "root/system/etc/init").copyRecursively(File(b, "root/system/etc/init")); born(b, "old"); b.put("root/data/user", "mine"); b.put("root/dev/msh_tee/key", "secret")
        assertTrue(Upgrade.run(Upgrade.Box(b, "phone", conf("b")), null, "1.1", "new", 1, mine = new)); assertEquals("one", a.text("root/vendor/lib64/m/l.so")); assertEquals("two", b.text("root/vendor/etc/fstab")); assertTrue(Upgrade.run(Upgrade.Box(a, "phone", conf("a")), null, "1.1", "new", 1, mine = new)); after(a); after(b); assertTrue(Files.isSymbolicLink(File(b, "root/vendor/lib64").toPath())) }

    /** Each upgrade says which files it changed, also one that was broken off and done again. */
    @Test fun changes() { val c = firmware("ch"); Firmware.adjust(c, "phone", old); c.put("recovery/lib64/libmsh_recovery.so", "one"); born(c, "old"); val box = Upgrade.Box(c, "phone", conf("ch")); fun list(n: Int) = Record.changes(c, n)!!.map { "${it.how.sign}${it.path}" }
        val want = listOf("+system/etc/init/b.cfg", "+vendor/etc/more", "-system/etc/init/a.cfg", "-vendor/lib64/gone.so", "~system/lib/ld-musl-aarch64.so.1", "~vendor/etc/fstab", "~vendor/lib64/m/l.so")
        val all = new().use { it.readBytes() }; var k = 0; assertFailsWith<IOException> { Upgrade.run(box, null, "1.1", "new", 1) { if (++k == 3) object : InputStream() { var at = 0; override fun read(): Int = if (at >= 7000) throw IOException("no space") else all[at++].toInt() and 255 } else ByteArrayInputStream(all) } }
        assertTrue(File(c, "before").isFile); assertNull(Record.changes(c, 1)); assertTrue(Upgrade.run(box, null, "1.1", "new", 2, mine = new)); assertFalse(File(c, "before").exists())
        // what the firmware had at the place of a.cfg is back, and b.cfg covers one of the firmware's: for Droidmony's own files that is one gone and one more
        assertEquals(want.sorted(), list(1).sorted()); assertTrue(Upgrade.run(box, null, "1.2", "old", 3, mine = old)); assertEquals(want.size, list(2).size); assertNull(Record.changes(c, 3))
        val b = firmware("ch2"); Firmware.adjust(b, "phone", old); File(b, "laid").delete(); File(b, "original").deleteRecursively(); assertTrue(Upgrade.run(Upgrade.Box(b, "phone", conf("ch2")), null, "1.1", "new", 1, mine = new)); assertNull(Record.changes(b, 1)) }

    /** What the user has changed stays, and "back to the original" then gives the new one. */
    @Test fun edited() { val c = firmware("d5"); Firmware.adjust(c, "phone", old); born(c, "old"); val e = File(d, "d5.backup"); e.put("vendor/etc/fstab", "one"); c.put("root/vendor/etc/fstab", "my own"); e.put("system/etc/init/b.cfg", "firmware b"); c.put("root/system/etc/init/b.cfg", "my b")
        Upgrade.run(Upgrade.Box(c, "phone", conf("d5")), e, "1.1", "new", 1, mine = new); assertEquals("my own", c.text("root/vendor/etc/fstab")); assertEquals("two", e.text("vendor/etc/fstab")); assertEquals("my b", c.text("root/system/etc/init/b.cfg")); assertEquals("off", e.text("system/etc/init/b.cfg")); assertEquals("firmware b", c.text("original/system/etc/init/b.cfg"))
        Upgrade.run(Upgrade.Box(c, "phone", conf("d5")), e, "1.2", "old", 2, mine = old); assertEquals("my b", c.text("root/system/etc/init/b.cfg")); assertEquals("firmware b", e.text("system/etc/init/b.cfg")) }

    @Test fun steps() { val c = firmware("d6"); Firmware.adjust(c, "phone", old); born(c, "old"); Record.write(c, Record.read(c).also { it[Record.LEVEL] = "1" }); val box = Upgrade.Box(c, "phone", conf("d6")); val did = ArrayList<Int>(); var bad = true; val s = listOf(Upgrade.Step(1) { did += 1 }, Upgrade.Step(2) { did += 2 }, Upgrade.Step(3) { did += 3; if (bad) throw IOException("three") })
        assertFailsWith<IOException> { Upgrade.run(box, null, "2.0", "new", 1, s, mine = new) }; assertEquals(2, Record.level(Record.read(c))); assertEquals("one", c.text("root/vendor/etc/fstab")); bad = false; assertTrue(Upgrade.run(box, null, "2.0", "new", 2, s, mine = new)); assertEquals(listOf(2, 3, 3), did); after(c); assertEquals(3, Record.level(Record.read(c)))
        assertEquals("2.0", assertFailsWith<Upgrade.Newer> { Upgrade.run(box, null, "1.0", "old", 3, s.take(1), mine = old) }.app); after(c); assertEquals(Upgrade.steps.indices.map { it + 1 }, Upgrade.steps.map { it.to }) }

    /** The system names the PIN's host without its arguments. That entry goes, in new containers and in those of an older Droidmony; the rest of the list stays. DROIDMONY_INIT can name the firmware's real list. */
    @Test fun pinHost() { val f = "system/etc/init/resource_schedule_service.cfg"; val list = "{\"jobs\":[{\"name\":\"boot\",\"cmds\":[\"mkdir /a\"]}],\"services\":[{\"name\":\"rss\",\"path\":[\"/system/bin/sa_main\",\"/r.json\"],\"once\":1},{\"name\":\"pin_auth_host\",\"path\":[\"/vendor/bin/hdf_devhost\"],\"writepid\":[\"/x\"]}]}"
        fun check(t: String, from: String) { val was = Json.parse(from) as Map<*, *>; val now = Json.parse(t) as Map<*, *>; val gone = (was["services"] as List<*>).filterNot { it in (now["services"] as List<*>) }.map { (it as Map<*, *>)["name"] }; assertEquals(listOf<Any?>("pin_auth_host"), gone); assertEquals(was - "services", now - "services") }
        val c = firmware("pin"); c.put("root/$f", list); Firmware.adjust(c, "phone", old); check(c.text("root/$f")!!, list); assertEquals(list, c.text("original/$f"))
        c.put("root/$f", list); File(c, "original/$f").delete(); born(c, "old"); assertTrue(Upgrade.run(Upgrade.Box(c, "phone", conf("pin")), null, "1.1", "new", 1, mine = new)); check(c.text("root/$f")!!, list); assertEquals(list, c.text("original/$f"))
        for (same in listOf("not a list", "{}", "{\"services\":[{\"name\":\"h\",\"path\":[\"/vendor/bin/hdf_devhost\",\"-i\",\"3\"]},{\"name\":\"n\"}]}")) assertEquals(same, Firmware.bare(same))
        System.getenv("DROIDMONY_INIT")?.let { val r = File(it).readText(); check(Firmware.bare(r), r) } }

    /** The numbers of the driver hosts are in a file of the firmware that one of ours covers. */
    @Test fun computer() { fun list(n: Int, more: String = "") = "{\"services\":[{\"name\":\"h\",\"path\":[\"/vendor/bin/hdf_devhost\",\"$n\"]}$more]}"
        fun ours(x: String) = arrayOf("pc/chip_prod/etc/init/hdf_devhost.cfg" to "{}", "root/vendor/etc/init.msh.cfg" to list(0, ",{\"name\":\"vibrator_host\",\"path\":[\"/vendor/bin/hdf_devhost\",\"-i\",\"13\"]},{\"name\":\"sensor_host\",\"path\":[\"/vendor/bin/hdf_devhost\",\"-i\",\"12\"]},{\"name\":\"$x\",\"path\":[\"/bin/$x\"]}"))
        val a = archive("pc1", files = ours("one")); val b = archive("pc2", files = ours("two"))
        for (kept in listOf(true, false)) { val c = firmware("pc-$kept"); c.put("root/chip_prod/etc/init/hdf_devhost.cfg", list(42, ",{\"name\":\"usb_host\",\"path\":[\"/u\"]}")); Firmware.adjust(c, "pc", a); born(c, "one"); if (!kept) { File(c, "original").deleteRecursively(); File(c, "laid").delete() }
            Upgrade.run(Upgrade.Box(c, "pc", conf("pc")), null, "1.1", "two", 1, mine = b); val t = c.text("root/vendor/etc/init.msh.cfg")!!; assertTrue("42" in t && "/bin/two" in t && "/bin/one" !in t && "vibrator_host" !in t && "sensor_host" !in t && t.split("usb_host").size == 2, t); assertEquals("{}", c.text("root/chip_prod/etc/init/hdf_devhost.cfg")) }
        val kept = Firmware.hosts(list(42, ",{\"name\":\"vibrator_host\",\"path\":[\"/vendor/bin/hdf_devhost\",\"-i\",\"27\"]}"), list(0, ",{\"name\":\"vibrator_host\",\"path\":[\"/vendor/bin/hdf_devhost\",\"-i\",\"13\"]}"))
        assertTrue("vibrator_host" in kept && "\"27\"" in kept && "\"13\"" !in kept, kept)
        val keptSensor = Firmware.hosts(list(42, ",{\"name\":\"sensor_host\",\"path\":[\"/vendor/bin/hdf_devhost\",\"-i\",\"28\"]}"), list(0, ",{\"name\":\"sensor_host\",\"path\":[\"/vendor/bin/hdf_devhost\",\"-i\",\"12\"]}"))
        assertTrue("sensor_host" in keptSensor && "\"28\"" in keptSensor && "\"12\"" !in keptSensor, keptSensor) }

    /** A phone's numbers come from the firmware too, from one list or from a file for each host; a host it does not have is not started. */
    @Test fun phone() { fun host(n: String, i: Int, more: String = "") = "{\"name\":\"$n\",\"path\":[\"/vendor/bin/hdf_devhost\",\"-i\",\"$i\",\"-n\",\"$n\"$more],\"uid\":\"$n\"}"
        fun list(vararg h: String) = "{\"services\":[${h.joinToString(",")}]}"
        val mine = list(host("audio_host", 2), host("composer_host", 8), host("user_auth_host", 27), "{\"name\":\"zone\",\"path\":[\"/vendor/bin/zone\"]}"); val a = archive("ph1", files = arrayOf("root/vendor/etc/init.msh.cfg" to mine)); val b = archive("ph2", files = arrayOf("root/vendor/etc/init.msh.cfg" to mine, "root/vendor/etc/more" to "x")); val dir = "root/chip_prod/etc/init"
        val whole = firmware("ph-whole"); whole.put("$dir/hdf_devhost.cfg", list(host("usb_host", 0), host("audio_host", 1), host("composer_host", 11, ",\"-p\",\"-8\",\"-s\",\"2\""), host("other_host", 27)))
        val split = firmware("ph-split"); split.put("$dir/hdf_devhost.cfg", "{\"import\":[\"/chip_prod/etc/init/hosts/a.cfg\",\"/chip_prod/etc/init/hosts/c.cfg\",\"/chip_prod/etc/init/hosts/gone.cfg\"]}"); split.put("$dir/hosts/a.cfg", list(host("audio_host", 1))); split.put("$dir/hosts/c.cfg", list(host("composer_host", 11), host("other_host", 27)))
        for (c in listOf(whole, split)) { Firmware.adjust(c, "phone", a); born(c, "ph1"); for (again in listOf(false, true)) { if (again) assertTrue(Upgrade.run(Upgrade.Box(c, "phone", conf("ph")), null, "1.1", "ph2", 1, mine = b)); assertEquals(Json.parse(list(host("audio_host", 1), host("composer_host", 11), "{\"name\":\"zone\",\"path\":[\"/vendor/bin/zone\"]}")), Json.parse(c.text("root/vendor/etc/init.msh.cfg")!!)) } }
        // the same numbers, no list or one that cannot be read: ours stays as it is, letter by letter
        for ((n, t) in listOf("same" to list(host("composer_host", 8), host("audio_host", 2), host("user_auth_host", 27), host("usb_host", 0)), "none" to null, "bad" to "{ // no", "empty" to "{}")) { val c = firmware("ph-$n"); if (t != null) c.put("$dir/hdf_devhost.cfg", t); Firmware.adjust(c, "phone", a); assertEquals(mine, c.text("root/vendor/etc/init.msh.cfg"), n) } }

    /** Only Droidmony's Vulkan driver is named; the firmware's are put aside as they are, and come back when Droidmony has none. */
    @Test fun vulkan() { val icd = "vendor/etc/vulkan/icd.d"; val a = archive("vk1", files = arrayOf("root/$icd/v200.json" to "ours")); val b = archive("vk2", files = arrayOf("root/$icd/v200.json" to "ours, newer")); val c = firmware("vk"); c.put("root/$icd/v200.json", "theirs 200"); c.put("root/$icd/v350.json", "theirs 350")
        fun names() = File(c, "root/$icd").list()!!.sorted()
        Firmware.adjust(c, "phone", a); born(c, "vk1"); assertEquals(listOf("v200.json"), names()); assertEquals("theirs 350", c.text("original/$icd/v350.json")); val box = Upgrade.Box(c, "phone", conf("vk"))
        for ((n, x) in listOf("vk2" to b, "vk1" to a)) { assertTrue(Upgrade.run(box, null, "1.1", n, 1, mine = x)); assertEquals(listOf("v200.json"), names()); assertEquals("theirs 350", c.text("original/$icd/v350.json")) }
        assertTrue(Upgrade.run(box, null, "1.2", "old", 2, mine = old)); assertEquals(listOf("v200.json", "v350.json"), names()); assertEquals("theirs 200", c.text("root/$icd/v200.json")); assertEquals("theirs 350", c.text("root/$icd/v350.json")) }

    /** Real logs, if there are any: DROIDMONY_STARTS names files, "+" before those of starts that came through and "-" before those that did not. */
    @Test fun starts() { for (x in System.getenv("DROIDMONY_STARTS")?.split(':') ?: return) { val s = Startup(); val t = File(x.drop(1)).readText(); var was = 0f; for (c in t.chunked(9000)) { s.feed(c); s.load?.let { assertTrue(it.part >= was); was = it.part } }; s.feed(""); println("$x ${s.load} up=${s.up} ${s.fault?.kind} ${s.fault?.program} ${s.fault?.how}"); assertEquals(x[0] == '-', s.fault != null, x) } }

    /** The computer's keyboard app, as 0.1 and 0.2 changed it, gets the bytes back that its signature is for. */
    @Test fun keyboard() { val path = "root/system/app/CeliaKeyboard/CeliaKeyboard.hap"; val call = byteArrayOf(0x2d, 0x9c.toByte(), 3)
        val code = ByteArray(3 shl 20) { (it * 7).toByte() }; "PANDA".toByteArray().copyInto(code); val names = byteArrayOf(0x3e, 1, 1, 0x7c, 4, 0x3e, 0x7b, 0x73, 0x7c, 9, 0x3e, 2, 2, 0x7c, 3); val asks = byteArrayOf(0x60, 3, 0x42, 0, 5, 5) + call + byteArrayOf(0x8b.toByte(), 0, 0x12); val o = 2000100; names.copyInto(code, o - 200); asks.copyInto(code, o - 6)
        fun sum(b: ByteArray) = java.util.zip.Adler32().run { update(b, 12, b.size - 12); value.toInt() }
        fun le(b: ByteArray) = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
        fun crc(b: ByteArray) = java.util.zip.CRC32().run { update(b); value }
        le(code).putInt(8, sum(code))
        val zip = File(d, "k.zip"); java.util.zip.ZipOutputStream(zip.outputStream()).use { z -> for ((n, b) in listOf("ets/modules.abc" to code, "module.json" to "{\"app\":{\"bundleName\":\"a.b\"},\"module\":{}}".toByteArray())) { z.putNextEntry(java.util.zip.ZipEntry(n).apply { method = 0; size = b.size.toLong(); setCrc(crc(b)) }); z.write(b); z.closeEntry() } }
        val hap = File(d, "k.hap"); Signer.hap(zip, hap, Signer.keys(File(d, "keys"))); val whole = hap.readBytes(); val text = String(whole, Charsets.ISO_8859_1); val body = text.indexOf("PANDA")
        fun changed(): ByteArray { val b = whole.copyOf(); byteArrayOf(0x3e, 0x7b, 0x73).copyInto(b, body + o); val c = b.copyOfRange(body, body + code.size); le(c).putInt(8, sum(c)); c.copyInto(b, body); val k = crc(c).toInt(); le(b).putInt(text.indexOf("PK\u0003\u0004") + 14, k); le(b).putInt(text.indexOf("PK\u0001\u0002") + 16, k); return b }
        fun lies(id: String, b: ByteArray) = File(d, "$id/$path").also { it.parentFile.mkdirs(); it.writeBytes(b) }
        assertFalse(changed().contentEquals(whole)); val c = firmware("k1"); Firmware.adjust(c, "pc", old); born(c, "old"); Record.write(c, Record.read(c).also { it[Record.LEVEL] = "1" }); val f = lies("k1", changed()); assertTrue(Upgrade.run(Upgrade.Box(c, "pc", conf("k1")), null, "1.1", "old", 1, mine = old)); assertContentEquals(whole, f.readBytes())
        assertTrue(Firmware.keyboard(f)); assertContentEquals(whole, f.readBytes()) // as the firmware has it: stays
        val half = changed().also { b -> whole.copyInto(b, 0, 0, body + 12) }; lies("k2", half).let { assertTrue(Firmware.keyboard(it)); assertContentEquals(whole, it.readBytes()) } // broken off before the instruction
        val other = changed().also { it[body + 50] = 1 }; lies("k3", other).let { assertFalse(Firmware.keyboard(it)); assertContentEquals(other, it.readBytes()) } // the user has changed something else too
        val n = firmware("k4"); val g = lies("k4", whole); Firmware.adjust(n, "pc", old); assertContentEquals(whole, g.readBytes()) // a new container: not touched
        val base = lies("k5", changed()); val l = firmware("k6"); File(l, "root/system/app").mkdirs(); Files.createSymbolicLink(File(l, "root/system/app/CeliaKeyboard").toPath(), base.parentFile.toPath()); born(l, "old"); Record.write(l, Record.read(l).also { it[Record.LEVEL] = "1" }); Upgrade.run(Upgrade.Box(l, "pc", conf("k6")), null, "1.1", "old", 1, mine = old); assertContentEquals(changed(), base.readBytes()) }
}
