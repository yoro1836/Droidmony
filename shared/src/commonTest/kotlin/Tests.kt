package droidmony

import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.*

class Tests {

    @Test fun graphics() {
        assertEquals(mapOf("PANVK_KBASE_TILER_IR" to "0"), Graphics.environment("Tensor G3", true) { error("not an Adreno") })
        assertTrue(Graphics.environment("Tensor G3", false) { -1 }.isEmpty())
        assertEquals(mapOf("PANVK_KBASE_TILER_IR" to "0"), Graphics.environment("Tensor G4", true) { error("not an Adreno") })
        assertTrue(Graphics.environment("Tensor G4", false) { -1 }.isEmpty())
        assertTrue(Graphics.environment("Tensor G2", true) { -1 }.isEmpty())
        assertTrue(Graphics.environment("unknown", false) { -1 }.isEmpty())
        assertTrue(Graphics.environment("SM8550", false) { 0 }.isEmpty())
        assertEquals(mapOf("FD_DEV_FEATURES" to "enable_tp_ubwc_flag_hint=1"), Graphics.environment("SM8550", false) { 1 })
    }

    @Test fun glow() {
        val g = Glow(); fun panel(n: Int) = n * Glow.FULL / 255
        assertEquals(143, g.android(143 / 255f, 0)); assertEquals(1, Glow().android(0f, 0)); assertEquals(255, Glow().android(1f, 0))
        assertEquals(-1f, g.harmony(panel(255), 5000)) // what it had kept is brighter than Android
        for (i in 0..10) assertEquals(-1f, g.harmony(panel(255 - i * 112 / 10), 20000L + i * 16)) // it follows
        assertEquals(.5f, g.harmony(Glow.FULL / 2, 30000), .001f) // its slider
        assertEquals(.01f, g.harmony(45, 30016)); assertEquals(-1f, g.harmony(0, 40000)); assertEquals(.01f, g.harmony(45, 41000))
        g.android(143 / 255f, 42000); assertEquals(.01f, g.harmony(46, 42016)) // no change in Android
        g.android(200 / 255f, 50000); for (i in 0..9) assertEquals(-1f, g.harmony(panel(20 * i + 20), 50100L + i * 16)) // Android's slider
        assertEquals(1f, g.harmony(Glow.FULL, 60000)); assertEquals(-1f, g.harmony(panel(200), 60100)) // moved, and back
        assertEquals(-1f, g.harmony(-1, 70000)); assertEquals(-1f, g.harmony(panel(90), 72000)); assertEquals(-1f, g.harmony(panel(200), 90000)) // started again
        g.android(100 / 255f, 200000); assertEquals(-1f, g.harmony(panel(200), 200100)); assertEquals(.1f, g.harmony(Glow.FULL / 10, 210000), .001f) // a system that does not follow: its slider still works
    }

    /** HarmonyOS' side as in the firmware of the MateBook Pro: libmmi_mouse_event_normalizer.z.so has these sizes and factors. */
    private fun gain(w: Int, h: Int, dots: Int, standard: Double): Double {
        val mm = kotlin.math.hypot((w * 254 / (dots * 10)).toDouble(), (h * 254 / (dots * 10)).toDouble()); val inches = (mm / 25.4).toInt()
        val factor = if (inches < 8) .7f else if (inches < 18) 1f else if (inches < 27) 1.2f else if (inches < 55) 1.6f else 2.4f
        return kotlin.math.hypot(w.toDouble(), h.toDouble()) * 25.4 / mm / standard * factor
    }
    @Test fun notice() {
        val n = Notice.read("app=a.b\ntitle=Two \\\\ lines\\nhere=1\ntext=short\nlong=all of it\nslot=1\nwhen=1798625531000\nfixed=0\nonce=1\nicon=0\npicture=0\nmost=100\nvalue=40\ngoes=Open\ndoes=Stop\nline=a\nline=b\n")!!
        assertEquals("Two \\ lines\nhere=1", n.title); assertEquals("all of it", n.text); assertEquals(1798625531000, n.at); assertTrue(n.loud && n.once && !n.fixed && !n.icon); assertEquals(40, n.value); assertEquals(listOf("Open" to true, "Stop" to false), n.buttons.map { it.title to it.opens }); assertEquals(listOf("a", "b"), n.lines)
        assertEquals(null, Notice.read("")); assertEquals(null, Notice.read("app=a.b\nslot=1\n")); assertEquals(null, Notice.read("title=cut off\n")); assertFalse(Notice.read("text=x\nslot=65535\npicture=0\n")!!.loud)
        assertTrue(Notice.named("00ff00ff00ff00ff")); for (f in listOf("do", "00ff00ff00ff00ff.new", "00FF00ff00ff00ff", "../f00ff00ff00ff0")) assertFalse(Notice.named(f)) }
    @Test fun mouse() {
        val screens = listOf(Triple(1080, 2340, 450), Triple(1440, 3200, 560), Triple(2560, 1600, 320), Triple(1920, 1080, 160), Triple(2560, 1440, 160), Triple(3840, 2160, 320), Triple(3840, 2160, 120))
        for ((w, h, dots) in screens) {
            val g = gain(w, h, dots, Mouse.standard(w, h, dots)); assertEquals(1.0, g, .0001, "$w x $h, $dots")
            // back and forth over the whole screen: HarmonyOS' pointer stays with Android's, also when it began elsewhere, from the first edge on
            var at = 0; var its = w / 3.0; val random = Random(7)
            for (i in 0..5000) { val to = if (i % 50 == 0) (if (i % 100 == 0) w - 1 else 0) else random.nextInt(w); its = (its + Mouse.step(at, to, w - 1) * g).coerceIn(0.0, w - 1.0); at = to; assertTrue(abs(its - at) < 1, "$w wide: $its for $at") }
        }
        assertEquals(1.42, gain(1920, 1080, 160, 160 * .704), .01) // what it was on a monitor
        assertEquals(0, Mouse.step(0, 0, 1919)); assertEquals(0, Mouse.step(1919, 1919, 1919)); assertEquals(-5, Mouse.step(10, 5, 1919))
    }

    @Test fun panel() {
        val corners = listOf(0 to 0, 1199 to 0, 1199 to 2669, 0 to 2669)
        for (r in 0..3) {
            val (w, h) = if (r % 2 == 0) 1200 to 2670 else 2670 to 1200
            val p = Panel(1200, 2670, w, h, r)
            fun touch(x: Int, y: Int) = p.x(x.toFloat(), y.toFloat()) to p.y(x.toFloat(), y.toFloat())
            assertEquals(corners.drop(r) + corners.take(r), listOf(touch(0, 0), touch(w-1, 0), touch(w-1, h-1), touch(0, h-1)))
        }
        val p = Panel(1200, 2670, 1335, 800, 1)
        assertFalse(p.contains(5f, 99f)); assertTrue(p.contains(0f, 100f)); assertFalse(p.contains(0f, 700f))
        assertEquals(999, p.x(300f, 200f)); assertEquals(600, p.y(300f, 200f))
        assertEquals(0, p.x(0f, 810f)); assertEquals(2669, p.y(1400f, 100f))
        assertEquals(listOf(-1, 0, 0, -1, 3, 3, 2, 1, 0), listOf(-1, 0, 30, 45, 60, 90, 180, 270, 359).map(Panel::posture))
        // Phone keeps 600 dp base; 13.2" tablet (3392x2400 @ 315 ppi) adapts to physical ~1220 dp (~315 dpi instead of 640)
        assertEquals(422, Panel.physicalPpi(422f, 422f, 420)); assertEquals(420, Panel.physicalPpi(0f, 420f, 420))
        assertEquals(600, Panel.pcBaseSize(1080, 422)); assertEquals(listOf("480", "auto", "720", "840"), Panel.pcSizes(1080, 422)); assertEquals(288, Panel.pcDpi(1080, 422, "auto"))
        assertEquals(315, Panel.physicalPpi(315.85f, 314.44f, 420))
        assertEquals(1220, Panel.pcBaseSize(2400, 315)); assertEquals(listOf("980", "auto", "1460", "1700"), Panel.pcSizes(2400, 315))
        assertEquals(315, Panel.pcDpi(2400, 315, "auto")); assertEquals(263, Panel.pcDpi(2400, 315, "1460")); assertEquals(457, Panel.pcDpi(2400, 315, "840"))
        assertEquals(listOf("auto", "auto", "720", "500"), listOf("600", "auto", "720", "500").map { Panel.pcChoice(1080, 422, it) })
        assertEquals(listOf("600", "auto", "980"), listOf("600", "auto", "980").map { Panel.pcChoice(2400, 315, it) }) // 600 is a size of its own there
    }

    @Test fun settingsKeepWhatTheyDoNotKnow() { val s = Settings("a=1\nstart.auto=1\n#x=2\nb = c=d \n"); assertEquals("c=d", s["b"]); assertTrue(s.on(Settings.AUTOSTART)); s[Settings.AUTOSTART] = "0"; assertEquals("a=1\nb=c=d\n", s.toString()); s["a"] = "x\ny"; assertEquals("xy", s["a"]) }
    private val notes = "## English\n\nA line.\n\n### Before updating\n- Switch `it` off\n\n### New\n- **One** and [two](https://x)\n- Three\n\n### Container system\n- Mesa\n\n## 日本語\n\n### 新機能\n- 一つ\n- 二つ\n### なぞ\n- x\n### コンテナのシステム\n- メサ\n"
    @Test fun notes() { val e = Notes.read(notes, "en"); assertEquals("A line.", e.intro); assertEquals(listOf(Notes.Kind.BEFORE, Notes.Kind.NEW, Notes.Kind.SYSTEM), e.parts.map { it.first }); assertEquals(listOf("One and two", "Three"), e[Notes.Kind.NEW]); assertEquals(listOf("Switch it off"), e[Notes.Kind.BEFORE])
        val j = Notes.read(notes.replace("\n", "\r\n"), "ja"); assertEquals("", j.intro); assertEquals(listOf("メサ"), j[Notes.Kind.SYSTEM]); assertEquals(listOf("一つ", "二つ"), j[Notes.Kind.NEW]); assertEquals("A line.", Notes.read(notes, "fr").intro)
        val o = Notes.read("Free **text**\n\n---\n\n- a\n", "ja"); assertEquals("Free text\n\n- a", o.intro); assertTrue(o.parts.isEmpty()); assertTrue(Notes.read("", "en").empty)
        // GitHub's page: without Japanese, and with the contributors after the last language
        val p = "## English\n\nA line.\n\n### New\n- One\n\n## 简体中文\n\n一行。\n\n### 新功能\n- 一\n\n---\n\n## Contributors / 贡献者\n\n- @somebody: x\n"
        for ((l, first, entry) in listOf(Triple("en", "A line.", "One"), Triple("ja", "A line.", "One"), Triple("zh", "一行。", "一"))) { val n = Notes.read(p, l); assertEquals(first, n.intro); assertEquals(listOf(Notes.Kind.NEW to listOf(entry)), n.parts) } }
    @Test fun releases() { fun v(s: String) = Version.of(s)!!
        assertTrue(v("0.1.10") > v("v0.1.9")); assertEquals(v("0.1.0"), v("0.1.0 (1)")); assertNull(Version.of("v0.1")); assertNull(Version.of("0.1.0-mali.1")); val s = Release.SOURCE
        fun one(t: String, more: String = "", page: String = "$s/releases/tag/$t") = "{\"tag_name\":\"$t\",\"html_url\":\"$page\",\"body\":\"## English\\r\\n\",\"draft\":false,\"prerelease\":false,\"assets\":[{\"name\":\"SHA256SUMS\",\"size\":1,\"browser_download_url\":\"$s/releases/download/$t/SHA256SUMS\"},{\"name\":\"droidmony-${t.drop(1)}.apk\",\"size\":11364786,\"browser_download_url\":\"$s/releases/download/$t/a.apk\"}]$more}"
        val l = Release.newer("[${one("v0.1.1")},${one("v0.2.0")},${one("v0.1.0")},${one("v0.3.0", ",\"draft\":true")},${one("v0.4.0", ",\"prerelease\":true")},${one("v0.5.0", page = "https://example.com/")},${one("nightly")}]", v("0.1.0 (1)")); assertEquals(listOf("0.2.0", "0.1.1"), l.map { "${it.version}" }); assertEquals(11364786L, l[0].size); assertEquals("$s/releases/download/v0.2.0/a.apk", l[0].apk)
        assertTrue(Release.newer("[]", v("0.1.0")).isEmpty()); assertFailsWith<IllegalArgumentException> { Release.newer("{\"message\":\"rate limit\"}", v("0.1.0")) }
        assertTrue(Release.official("moe.n4tsu.ash")); assertFalse(Release.official("com.example.clone")) }
    @Test fun phantom() {
        assertFalse(Phantom.disabled(null, null)); assertFalse(Phantom.disabled("", "")); assertFalse(Phantom.disabled("null", "")); assertFalse(Phantom.disabled("true", "false"))
        assertTrue(Phantom.disabled("false", null)); assertTrue(Phantom.disabled("FALSE", "true")); assertTrue(Phantom.disabled("0", null))
        assertTrue(Phantom.disabled(null, "false")); assertTrue(Phantom.disabled("null", "false")); assertFalse(Phantom.disabled("1", "false")); assertFalse(Phantom.disabled("garbage", null))
        assertNull(Phantom.clean("null")); assertNull(Phantom.clean("  ")); assertEquals("false", Phantom.clean(" false "))
        // PowerShell 5.1 / 7.1.1 / CMD compatibility: single outer double-quoted string, no $, %, &, or inner quotes
        assertTrue(Phantom.ADB.startsWith("adb shell \"") && Phantom.ADB.endsWith("\""))
        val inner = Phantom.ADB.removePrefix("adb shell \"").removeSuffix("\"")
        for (bad in listOf("\"", "'", "$", "%", "&", "`")) assertFalse(bad in inner, "forbidden char $bad in ADB")
        assertTrue("settings get global ${Phantom.WATCH}" in inner && "/system/bin/device_config get activity_manager max_phantom_processes" in inner)
        assertEquals(Phantom.Hint.OPLUS, Phantom.hint("OPPO")); assertEquals(Phantom.Hint.OPLUS, Phantom.hint("OnePlus")); assertEquals(Phantom.Hint.OPLUS, Phantom.hint("realme"))
        assertEquals(Phantom.Hint.XIAOMI, Phantom.hint("Xiaomi")); assertEquals(Phantom.Hint.XIAOMI, Phantom.hint("Xiaomi", "Redmi")); assertEquals(Phantom.Hint.XIAOMI, Phantom.hint("Black Shark"))
        assertEquals(Phantom.Hint.HUAWEI, Phantom.hint("HUAWEI")); assertEquals(Phantom.Hint.HUAWEI, Phantom.hint("HONOR"))
        assertEquals(Phantom.Hint.VIVO, Phantom.hint("vivo", "iQOO")); assertNull(Phantom.hint("Google", "google")); assertNull(Phantom.hint("samsung"))
    }
    @Test fun changed() { val l = Changed.between(mapOf("a" to "1", "b" to "1", "c" to "1"), mapOf("a" to "1", "b" to "2", "d" to "1")); assertEquals("~ b\n- c\n+ d\n", Changed.write(l)); assertEquals(Changed.write(l), Changed.write(Changed.read(Changed.write(l))))
        for ((p, a) in listOf("vendor/lib64/passthrough/vulkan.tu.so" to Changed.Area.GPU, "chip_prod/etc/init/CameraDaemon.cfg" to Changed.Area.CAMERA, "recovery/lib64/libmsh_recovery.so" to Changed.Area.RECOVERY, "system/etc/init/teecd.cfg" to Changed.Area.SECURITY, "vendor/bin/hdfload" to Changed.Area.START, "vendor/lib64/libmsh_ril.z.so" to Changed.Area.SIM, "vendor/etc/audio/audio_policy_config.xml" to Changed.Area.SOUND)) assertEquals(a, Changed.Area.of(p), p) }
    private fun begins(vararg n: String) = n.joinToString("") { "<6>[pid=1][Init][INFO][init_common_service.c:7]ServiceStart started info $it(pid 7 uid 0)" }
    private fun ends(n: String, how: String) = "<4>[pid=1][Init][WARNING][init_signal_handler.c:63]Child process $n(pid 5313) exit with $how\n"
    private fun waits(vararg n: String) = n.joinToString("") { "<6>[pid=1][Init][INFO][boot_detector_init.cpp:235]bootfail ServiceLaunch name: bootevent.$it[bootfail]bootfail StartTimer serviceName x, paramName x" }
    private fun reaches(n: String) = "<6>[pid=1][PARAM][INFO][param_service.c:195]Handle set param msgId 2 pid 9 key: bootevent.$n[pid=1][SELINUX][ERROR] Unknown class parameter_service\n"
    @Test fun startup() { val s = Startup(); assertNull(s.load); val log = waits("samgr.ready", "wms.ready", "launcher.ready", "bms.main.bundles.ready") + begins("samgr", "render_service", "foundation") + reaches("samgr.ready") + reaches("bootanimation.ready")
        for (c in log.chunked(37)) s.feed(c); s.feed(""); assertEquals(Load(s.load!!.part, "foundation", 3, 1, 4), s.load); assertTrue(s.load!!.part in .1f..0.3f); s.feed(ends("render_service", "signal : 11") + ends("foundation", "signal : 9") + ends("appspawn", "code : 0") + ends("rgm_engine", "code : 1").repeat(9)); assertNull(s.fault); s.feed(begins("render_service") + ends("render_service", "signal : 11")); s.feed("")
        val f = s.fault!!; assertEquals(Fault.Kind.CRASH, f.kind); assertEquals("render_service", f.program); assertEquals("signal 11", f.how) }
    @Test fun startupUp() { val s = Startup(); s.feed(waits("launcher.ready") + begins("render_service") + reaches("launcher.ready") + ends("render_service", "signal : 6").repeat(5)); s.feed(""); assertTrue(s.up); s.driver("TU: error: x: device (chip_id = 1, gpu_id = 2) is unsupported"); s.over(1, false, listOf("x")); assertNull(s.fault); assertEquals(.99f, s.load!!.part) }
    @Test fun startupFaults() { fun of(x: Startup.() -> Unit) = Startup().also { it.x() }.fault
        assertEquals(Fault.Kind.KILLED, of { feed(ends("samgr", "signal : 9").repeat(3)); feed("") }!!.kind); assertNull(of { feed(ends("samgr", "signal : 9").repeat(2)); feed("") })
        val g = of { driver("TU: warning: clock\nTU: error: tu_device.cc:1709: device (chip_id = 44030000, gpu_id = 6830) is unsupported (VK_ERROR_INCOMPATIBLE_DRIVER)\n") }!!; assertEquals(Fault.Kind.GPU, g.kind); assertTrue("44030000" in g.lines[0]); assertNull(of { without("x") }); assertEquals(Fault.Kind.GPU, of { feed(begins("render_service")); feed(""); without("x") }!!.kind)
        assertEquals("code 127", of { over(127, false, listOf("msh: bad root")) }!!.how); assertEquals(Fault.Kind.KILLED, of { over(137, false, emptyList()) }!!.kind); assertNull(of { over(1, true, emptyList()) }); assertEquals(Fault.Kind.CRASH, of { feed(ends("foundation", "signal : 6")); over(1, true, emptyList()) }!!.kind) }
    @Test fun serial() { val a = Identity.serial(Random(1)); assertEquals(16, a.length); assertFalse(Identity.wrong(Identity.SERIAL, a)); assertNotEquals(a, Identity.serial(Random(2))); assertTrue(Identity.wrong(Identity.SERIAL, "a b")); assertTrue(Identity.wrong("device.name", "x\ny")); assertFalse(Identity.wrong("device.name", "HUAWEI Pura 70 Pro+")) }
    @Test fun modem() {
        val s = Settings("device.serial=DRMYTEST00000001\n"); assertEquals("baseband=x\nimei0=861622538260554\nmeid0=A0000061A3E941\nimei1=863524070247833\nmeid1=A0000061A3EE12\n", Identity.modem(s, "x"))
        val old = Identity.imei(s, 0); s[Identity.IMEI] = Identity.serial(Random(1)); assertNotEquals(old, Identity.imei(s, 0)); assertEquals("DRMYTEST00000001", s[Identity.SERIAL])
        for (i in 0 until 200) { s[Identity.IMEI] = Identity.serial(Random(i)); for (k in 0..1) { val n = Identity.imei(s, k); assertTrue(Regex("86[0-9]{13}").matches(n)); assertTrue(Regex("A00000[0-9A-F]{8}").matches(Identity.meid(s, k)))
            assertEquals(0, n.reversed().withIndex().sumOf { (j, c) -> val v = c.digitToInt() * (1 + j % 2); v / 10 + v % 10 } % 10, n) } }
        assertEquals("", Fleet.beside(Device("d1", s), "Second")[Identity.IMEI])
    }
    @Test fun parameters() { val g = "const.hds.immersive_material_level = 1\n"; assertEquals("const.hds.immersive_material_level=0\nconst.a=2\n", Identity.first(g, Settings(), listOf("const.a" to "2", "persist.b" to "3"))); assertEquals("", Identity.first(g, Settings("glass=firmware\n"))); assertEquals("", Identity.first("", Settings()))
        assertEquals("const.product.name=My Phone\nconst.product.marketname=My Phone\nconst.product.model=ABC-1\n", Identity.first("", Settings("device.name=My Phone\ndevice.model=ABC-1\n"))) }
    @Test fun folds() { val f = "const.window.foldscreen.type"; val o = "const.window.phyrotation.offset"; val x7 = "$f=1,2,0,0\n$o=0;270\n"; assertTrue(Identity.folds(x7)); for (t in listOf("", "$f=\n", "$f=0,0,0,0\n", "#$f=1,2,0,0\n")) assertFalse(Identity.folds(t))
        val l = Identity.first(x7, Settings()).lines(); assertTrue("$f=" in l); assertTrue("$o=0" in l); assertEquals("", Identity.first("$f=0,0,0,0\n", Settings())); assertTrue("$f=2" in Identity.first(x7, Settings(), listOf(f to "2")).lines()) }
    @Test fun fold() {
        val type = "const.window.foldscreen.type"; val x7 = "$type=1,2,0,0\nconst.window.phyrotation.offset=0;270\nconst.display.foldscreen.crease_region=1024,0,162,2416\n"
        val xml = "<dpi>500</dpi><defaultDeviceRotationOffset>270</defaultDeviceRotationOffset><defaultDisplayCutoutPath>M1 2</defaultDisplayCutoutPath>\n<subDisplayCutoutPath>M3 4</subDisplayCutoutPath><physicalDisplayResolution displayMode=\"FOLD_DISPLAY_MODE_MAIN\">1080:2444</physicalDisplayResolution><physicalDisplayResolution displayMode=\"FOLD_DISPLAY_MODE_FULL\">2416:2210</physicalDisplayResolution>"
        // a phone that does not fold: its own screen is the outer one, and the inner one has the real one's room
        val f = Fold.of(x7, xml, 1440, 3200, false)!!; assertEquals(listOf(1440, 3200, 640, 1), listOf(f.outerW, f.outerH, f.dpi, f.mount)); assertEquals(2210 * 160 / 500.0, f.innerW * 160.0 / f.dpi, 1.0); assertEquals(2416.0 / 2210, f.innerH.toDouble() / f.innerW, .002); assertEquals(f.innerW, f.panelH); assertEquals(f.innerH, f.panelW)
        val d = f.display(xml, "", "M9 9"); for (s in listOf("<dpi>640<", "<defaultDisplayCutoutPath><", "<subDisplayCutoutPath>M9 9<", "MAIN\">1440:3200<", "FULL\">${f.panelW}:${f.panelH}<", "Offset>270<")) assertTrue(s in d, s)
        val l = Json.parse(f.launcher("{\"defaultLayout\":{\"screenWidth\":1080,\"screenHeight\":2444},\"expand\":{\"screenWidth\": 1105,\"screenHeight\":2416},\"expandLand\":{\"screenWidth\":1208,\"screenHeight\":2210,\"spaceOfRow\":30},\"expandLandCompact\":{\"spaceOfRow\":30}}")) as Map<*, *>
        fun size(k: String): String { val m = l[k] as Map<*, *>; return listOf("screenWidth", "screenHeight", "spaceOfRow").joinToString(" ") { m[it].toString() } }
        assertEquals("1440 3200 null", size("defaultLayout")); assertEquals("${f.innerW / 2} ${f.innerH} null", size("expand")); assertEquals("${f.innerH / 2} ${f.innerW} 30", size("expandLand"))
        val p = Identity.first(x7, Settings(), emptyList(), f); assertEquals("const.display.foldscreen.crease_region=${1024 * f.innerW / 2210},0,${162 * f.innerW / 2210},${f.innerH}\n", p)
        // phones that fold: what is open is known, the other one from the last time, else from the firmware
        val o = Fold.of(x7, xml, 1968, 2184, true)!!; assertEquals(listOf(1968, 2184), listOf(o.innerW, o.innerH)); assertEquals(1968 * 360 / 707, o.outerW, "outer") ; assertEquals(2444.0 / 1080, o.outerH.toDouble() / o.outerW, .003)
        val b = Fold.of(x7, xml, 1968, 2184, true, 1080, 2520)!!; assertEquals(listOf(1080, 2520, 480), listOf(b.outerW, b.outerH, b.dpi)); val c = Fold.of(x7, xml, 1080, 2520, false, 1968, 2184)!!; assertEquals(listOf(b.innerW, b.innerH, b.dpi), listOf(c.innerW, c.innerH, c.dpi))
        assertTrue(Fold.large(1968, 2184, 420)); assertTrue(Fold.large(2184, 1968, 420)); for ((w, h, n) in listOf(Triple(1440, 3200, 560), Triple(1080, 2520, 420), Triple(948, 1048, 420))) assertFalse(Fold.large(w, h, n))
        for (t in listOf("", "$type=\n", "$type=0,0,0,0\n", "$type=4,2,0,0\nconst.window.phyrotation.offset=0;270\n", "$type=1,2,0,0\n")) assertNull(Fold.of(t, xml, 1440, 3200, false)); assertNull(Fold.of(x7, "<dpi>500</dpi>", 1440, 3200, false))
    }
    @Test fun side() { fun held(x: Float, y: Float) = Shake().apply { see(0, x, y, 0f) }.side()
        assertEquals(listOf(1, 3, 0, 0, 0), listOf(held(9.8f, 0f), held(-9.8f, 1f), held(0f, 9.8f), held(5.5f, 8f), held(.2f, .1f))) }

    @Test fun shake() {
        fun count(ms: Int, f: (Int) -> Triple<Double, Double, Double>): Int { val s = Shake(); return (0 until ms step 20).count { val (x, y, z) = f(it); s.see(it.toLong(), x.toFloat(), y.toFloat(), z.toFloat()) } }
        fun wave(at: Int, hz: Double, high: Double) = high * kotlin.math.sin(at / 1000.0 * hz * 2 * kotlin.math.PI)
        assertEquals(1, count(1500) { Triple(if (it < 1000) wave(it, 4.0, 25.0) else 0.0, 0.0, 9.8) }) // shaken once
        assertEquals(0, count(5000) { Triple(wave(it, 2.0, 5.0), 9.8 + wave(it, 2.0, 6.0), 0.0) }) // walking
        assertEquals(0, count(3000) { Triple(if (it in 1000..1040) 40.0 else 0.0, 0.0, 9.8) }); assertEquals(0, count(3000) { if (it < 1500) Triple(0.0, 9.8, 0.0) else Triple(9.8, 0.0, 0.0) }) // a knock; turned on its side
    }
    @Test fun tablet() { val t = Settings("kind=tablet\n"); assertTrue(t.lies); assertFalse(t.pc); assertTrue(Settings("kind=pc\n").lies); assertFalse(Settings().lies)
        t[Settings.NET] = "mobile"; assertEquals(Link.CABLE, Link.mode(t, 2)) }
    @Test fun variant() { val all = mapOf("B-AL80" to "const.product.name=HUAWEI X+\n", "B-AL00" to "a=b\n", "B-AL10" to "const.product.name=HUAWEI X+\n"); fun of(t: String) = Identity.variant(all, Settings(t))
        assertEquals("B-AL10", of("firmware.model=X+\n")); assertEquals("B-AL00", of("firmware.model=X\n")); assertEquals("B-AL80", of("firmware.model=X+\ndevice.model=B-AL80\n")); assertEquals("B-AL10", of("firmware.model=X+\ndevice.model=Z\n")); assertEquals("", Identity.variant(emptyMap(), Settings())) }
    @Test fun cmdline() { assertEquals("a=b mode=c ohos.boot.sn=0 quiet\n", Identity.cmdline("a=b ohos.boot.sn=7  mode=c\n", Settings())); assertEquals("a=b ohos.boot.msh_zone=Asia/Tokyo ohos.boot.sn=0 quiet\n", Identity.cmdline("a=b ohos.boot.msh_zone=UTC", Settings(), "Asia/Tokyo"))
        val s = Settings("device.serial=DRMY1"); val a = Identity.cmdline("a=b", s, "", "B-AL10", "hw/cn"); assertEquals("a=b devmodel=B-AL10 certifiedModel=B-AL10 vendorcountry=hw/cn oemSn=DRMY1 ohos.boot.sn=DRMY1 quiet\n", a); assertEquals(a, Identity.cmdline(a, s, "", "B-AL10", "hw/cn")) }
    @Test fun looks() { for (l in Look.all) { var last = -1.0; for (i in 0..100) { val c = l.apply(i / 100.0, i / 100.0, i / 100.0, 1.0); val y = 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2]; assertTrue(y >= last - 1e-9, "${l.id}: grey $i goes down"); last = y; assertTrue(c.all { it in 0.0..1.0 }); assertTrue(abs(c[0] - c[2]) < 0.04, "${l.id}: grey $i has a colour") } }
        val o = Look.of("off"); val c = o.apply(0.2, 0.5, 0.8, 1.0); assertTrue(abs(c[0] - 0.2) < 1e-6 && abs(c[1] - 0.5) < 1e-6 && abs(c[2] - 0.8) < 1e-6); val v = Look.of("vivid"); val a = v.apply(0.45, 0.5, 0.6, 1.0); assertTrue(a[2] - a[0] > 0.15); val z = v.apply(0.45, 0.5, 0.6, 0.0); assertTrue(abs(z[0] - 0.45) < 1e-9); assertEquals(17 * 17 * 17 * 4, v.table(1.0).size) }

    @Test fun adoptsBoth() {
        val t = "device.serial=DRMYAAAA\ndevice.name=Mine\npc.device.serial=DRMYBBBB\npc.device.name=Desk\nsystem=pc\npc.size=500\ncamera.on=0\n"
        val a = Fleet.adopt(t, "phone", "P"); val b = Fleet.adopt(t, "pc", "C")
        assertEquals("DRMYAAAA", a[Identity.SERIAL]); assertEquals("DRMYBBBB", b[Identity.SERIAL]); assertEquals("Mine", a["device.name"]); assertEquals("Desk", b["device.name"])
        assertTrue(b.pc); assertFalse(a.pc); assertEquals("500", b[Settings.SIZE]); assertFalse(a.on(Settings.CAMERA)); assertFalse(b.has("system"))
        val n = Fleet.beside(Device("msh-pc", b), "Third"); assertEquals("msh-pc", n[Settings.BASE]); assertNotEquals("DRMYBBBB", n[Identity.SERIAL]); assertEquals("", n["device.name"]); assertTrue(n.pc)
        assertEquals("msh-pc", Fleet.beside(Device("d1", n), "Fourth")[Settings.BASE]); assertEquals("d2", Fleet.fresh(listOf("msh", "d1", "d3"))); assertFalse(Fleet.valid("../x"))
    }
    @Test fun layout() {
        assertEquals(Fleet.How.SKIP, Fleet.how("data", true)); assertEquals(Fleet.How.SKIP, Fleet.how("dev", true)); assertEquals(Fleet.How.LINK, Fleet.how("system/lib64", true)); assertEquals(Fleet.How.DESCEND, Fleet.how("system/etc", true))
        assertEquals(Fleet.How.COPY, Fleet.how("sys_prod/etc/param/hw_defaults.para", false)); assertEquals(Fleet.How.LINK, Fleet.how("vendor/lib64", true)); assertEquals(Fleet.How.COPY, Fleet.how(".fake", true)); assertEquals(Fleet.How.LINK, Fleet.how("system/data", true))
        for (p in Fleet.own) if ('/' in p) assertTrue(p.substringBeforeLast('/') in Fleet.own, p)
    }
    @Test fun stages() {
        assertEquals(Stage.INIT, Stage.of(listOf("init"), false, false)); assertEquals(Stage.SERVICES, Stage.of(listOf("init", "samgr"), false, false)); assertEquals(Stage.PICTURE, Stage.of(listOf("render_service"), true, false)); assertEquals(Stage.READY, Stage.of(listOf(), true, true))
        val s = State(Stage.GRAPHICS, 77, mapOf(Stage.INIT to 1200L), Meter.Sample(119.5f, 12f, 1L shl 31, 5, 130), true); assertEquals(s, State.parse(s.toString())); val u = State(Stage.SERVICES, 5, load = Load(.375f, "foundation", 90, 7, 19)); assertEquals(u, State.parse(u.toString())); assertEquals(.375f, u.part); assertEquals(1f, State(Stage.READY, load = u.load).part); assertEquals(.05f, State(Stage.INIT).part); assertEquals(State(), State.parse("")); assertEquals(1f, Stage.READY.part)
    }
    @Test fun meter() {
        val w = Meter.Power(); assertEquals(0f, w.watts(-3125, 4400, false)); assertEquals(2.2f, w.watts(-500000, 4400, false), .001f); assertTrue(w.watts(-3125, 4400, false) < 2.2f); assertEquals(-1f, w.watts(550781, 4400, true)); assertEquals(.01375f, w.watts(-3125, 4400, false), .0001f)
        val o = Meter.Power(); repeat(9) { assertEquals(0f, o.watts(-500, 4000, false)) }; assertEquals(2f, o.watts(-500, 4000, false), .001f)
        assertEquals(listOf(1, 2, 0, 0, 1), listOf("cpu-1-0-0", "gpuss-3", "cpu-hw-trip-0", "battery", "cpu-0-0-usr").map { Meter.sensor(it) }); assertEquals(52f, Meter.chip(listOf(1 to 50000L, 1 to 54000L, 1 to -273000L, 2 to 49000L))); assertEquals(0f, Meter.chip(emptyList()))
        assertEquals(30, Meter.ticks("12 (a) b) (x) S 1 2 3 4 5 6 7 8 9 10 10 20 0 0 20")); assertEquals(3072, Meter.own("VmRSS: 9 kB\nRssAnon:\t 1 kB\nVmSwap: 2 kB\n"))
        assertEquals(50f, Meter.load(mapOf(1 to 0L, 2 to 500L), mapOf(1 to 100L, 3 to 900L), 1000, 2)); assertEquals("1.5 KB", Meter.size(1536)); assertEquals("4.1 GB", Meter.size(4444444444)); assertEquals("0 B", Meter.size(0))
    }
    @Test fun memory() {
        assertEquals(0, Meter.soldRamGb(0L)); assertEquals(0, Meter.soldRamGb(-1L)); assertTrue(Meter.ramSupported(0L))
        assertEquals(2, Meter.soldRamGb(1_900_000_000L)); assertFalse(Meter.ramSupported(1_900_000_000L))
        assertEquals(4, Meter.soldRamGb(3_700_000_000L)); assertFalse(Meter.ramSupported(3_700_000_000L))
        assertEquals(4, Meter.soldRamGb(4L shl 30)); assertFalse(Meter.ramSupported(4L shl 30))
        assertEquals(6, Meter.soldRamGb(5_600_000_000L)); assertTrue(Meter.ramSupported(5_600_000_000L))
        assertEquals(8, Meter.soldRamGb(7_500_000_000L)); assertTrue(Meter.ramSupported(7_500_000_000L))
        assertEquals(12, Meter.soldRamGb(11_500_000_000L)); assertEquals(32, Meter.soldRamGb(30_000_000_000L))
    }
    @Test fun link() {
        val s = Settings(); val real = "state=5\nsim=44010\nsimname=A\nnet=44010\nnetname=A\nlevel=3\ntype=13\nzone=32400\n"
        assertEquals(real, Link.sim(s, 0, real)); s["sim.0.type"] = "20"; s["sim.0.name"] = "My Net"; assertTrue(Link.sim(s, 0, real).contains("netname=My Net\nlevel=3\ntype=20\nzone=32400")); assertTrue(Link.sim(s, 0, "state=1\n").contains("sim=00101")); assertEquals(real, Link.sim(s, 1, real))
        assertEquals("", Link.wifi(s, "")); assertEquals(2, Link.mode(s, 2)); s[Settings.NET] = "wifi"; assertTrue(Link.wifi(s, "").contains("ssid=Droidmony Wi-Fi")); s[Settings.WIFI] = "家"; assertTrue(Link.wifi(s, "ssid=x\nrssi=-40\n").startsWith("ssid=家\nrssi=-40")); s[Settings.NET] = "mobile"; assertEquals("", Link.wifi(s, "ssid=x\n")); assertEquals(3, Link.mode(s, 2)); s[Settings.KIND] = "pc"; assertEquals(1, Link.mode(s, 2))
        assertFalse(Link.fits("あいうえおかきくけこさ", true)); assertTrue(Link.fits("あいうえお", true))
    }
    @Test fun logs() {
        val a = LogLine.parse("12-28 13:03:12.125   834  1152 E C01120/foundation/BMS: GoToFirstRow failed"); assertEquals(Level.ERROR, a.level); assertEquals("foundation/BMS", a.tag); assertEquals("GoToFirstRow failed", a.body); assertEquals("13:03:12.125", a.time)
        assertEquals(Level.WARN, LogLine.parse("[    4.149596] [pid=1][BEGET][WARNING][fstab_mount.c:942]Unsupported").level); assertTrue(a.matches(Level.WARN, "bms firstrow")); assertFalse(a.matches(Level.FATAL, "")); assertEquals("msh", LogLine.parse("12-28 13:03:12.125  1 2 I msh     : hello").tag)
        assertTrue(Params.valid("persist.sys.x_y", "1")); assertFalse(Params.valid("a b.c", "1")); assertFalse(Params.valid("abc", "1")); assertEquals(listOf("a.b" to "c = d"), Params.parse("# x.y=1\n    a.b = c = d\nz=1\n"))
        assertEquals(671, Params.token("""[{"processName":"x","tokenId":1},{"processName":"hdcd","APL":3,"tokenId":671,"dcaps":[]}]""")); assertNull(Params.token("[]"))
    }
    private fun term(s: String, c: Int = 10, r: Int = 4) = Term(c, r).also { it.feed(s) }
    @Test fun terminal() {
        assertEquals("ab\ncd", term("ab\r\ncd").text()); assertEquals("0123456789\nx", term("0123456789x").text()); assertEquals("1\n2\n3\n4\n5", term("1\r\n2\r\n3\r\n4\r\n5").text())
        val h = term("1\r\n2\r\n3\r\n4\r\n5"); assertEquals(1, h.history.size); assertEquals("a  d", term("abcd\u001b[1;2H  ").text()); assertEquals("ad", term("abcd\u001b[1;2H\u001b[2P").text()); assertEquals("a  bcd", term("abcd\u001b[1;2H\u001b[2@").text())
        val t = term("\u001b[1;38;5;196mA\u001b[48;2;1;2;3mB\u001b[0mC"); assertEquals(196, t.row(0).fg[0]); assertEquals(0x1010203, t.row(0).bg[1]); assertEquals(-1, t.row(0).fg[2]); assertEquals(1, t.row(0).look[0].toInt())
        val v = term("one\u001b[?1049h\u001b[2Jfull"); assertEquals(" ".repeat(3) + "full", v.row(0).text()); v.feed("\u001b[?1049l"); assertEquals("one", v.row(0).text()); assertEquals(3, v.x)
        val s = term("a\r\nb\r\nc\r\nd\u001b[2;3r\u001b[3;1H\n"); assertEquals("a\nc\n\nd", s.text()); s.feed("\u001b[2;1H\u001bM"); assertEquals("a\n\nc\nd", s.text())
        val w = term("日本"); assertEquals(4, w.x); assertEquals("日本", w.row(0).text()); val u = Term(10, 2); for (b in "é漢".encodeToByteArray()) u.feed(byteArrayOf(b)); assertEquals("é漢", u.row(0).text())
        var said = ""; Term(10, 4) { said += it }.feed("ab\u001b[6n\u001b]0;title\u0007c"); assertEquals("\u001b[1;3R", said); val z = term("1\r\n2\r\n3\r\n4"); z.resize(6, 2); assertEquals("1\n2\n3\n4", z.text()); assertEquals(1, z.y); term("\u001b[999999999;5H\u001b[;m\u001b[99999L\u001b[?9hX")
    }

    @Test fun threeFingers() {
        fun run(w: Int, h: Int, from: Pair<Float, Float>, by: Pair<Float, Float>, n: Int = 3): Pair<Int, Boolean> { val s = Swipe(1f); var opened = 0; fun p(k: Int, i: Int) = (from.first + 60 * i * (if (w > h) 0 else 1) + by.first * k / 10) to (from.second + 60 * i * (if (w > h) 1 else 0) + by.second * k / 10)
            for (c in 1..n) s.see(FloatArray(c) { p(0, it).first }, FloatArray(c) { p(0, it).second }, w, h, true, false); for (k in 1..10) if (s.see(FloatArray(n) { p(k, it).first }, FloatArray(n) { p(k, it).second }, w, h, false, false) == Swipe.Turn.OPEN) opened++
            val t = s.taken; s.see(FloatArray(1), FloatArray(1), w, h, false, true); assertFalse(s.taken); return opened to t }
        assertEquals(1 to true, run(400, 900, 80f to 60f, 0f to 200f)); assertEquals(0 to false, run(400, 900, 80f to 600f, 0f to 200f)) // from the middle: HarmonyOS' own
        assertEquals(0 to false, run(400, 900, 80f to 300f, 0f to -200f)); assertEquals(0 to false, run(400, 900, 80f to 60f, 200f to 20f)); assertEquals(0 to false, run(400, 900, 80f to 60f, 0f to 200f, 2)); assertEquals(0 to false, run(400, 900, 80f to 60f, 0f to 200f, 4))
        assertEquals(1 to true, run(900, 400, 40f to 80f, 200f to 0f)); assertEquals(0 to false, run(900, 400, 700f to 80f, -200f to 0f)); assertEquals(0 to false, run(900, 400, 40f to 80f, 0f to 200f)) // on its side: from the left only
    }

    /** What HarmonyOS gets of three fingers: nothing until it is clear that they are not for the menu. */
    @Test fun threeFingersHeld() { val P = Swipe.Turn.PASS; val T = Swipe.Turn.TAKE; val H = Swipe.Turn.HOLD; val O = Swipe.Turn.OPEN; val B = Swipe.Turn.BACK; val W = Swipe.Turn.WAIT; val G = Swipe.Turn.GIVE
        class Hand { val s = Swipe(1f); fun at(n: Int, dy: Float, dx: Float = 0f, fresh: Boolean = false, lifted: Boolean = false, top: Float = 60f) = s.see(FloatArray(n) { 80f + 60 * it + dx }, FloatArray(n) { top + dy }, 400, 900, fresh, lifted)
            fun down(top: Float = 60f) = (1..3).map { at(it, 0f, fresh = true, top = top) } }
        var h = Hand(); assertEquals(listOf(W, W, T), h.down()); assertFalse(h.s.given); assertEquals(listOf(H, H, O, H), listOf(5f, 25f, 45f, 90f).map { h.at(3, it) }); assertEquals(listOf(H, H), listOf(h.at(3, 90f, fresh = true), h.at(1, 90f, fresh = true, lifted = true))); assertEquals(W, h.at(1, 0f, fresh = true))
        h = Hand(); assertEquals(listOf(P, P, P), h.down(500f)); assertEquals(P, h.at(3, 60f, top = 500f)) // below: HarmonyOS' own from the start
        h = Hand(); h.down(); assertEquals(listOf(H, B, P), listOf(-8f, -20f, -60f).map { h.at(3, it) }); h = Hand(); h.down(); assertEquals(listOf(H, B, P), listOf(10f, 30f, 60f).map { h.at(3, 0f, it) })
        h = Hand(); h.down(); assertEquals(B, h.at(4, 0f, fresh = true)); assertEquals(listOf(P, P, P, P), listOf(h.at(4, 60f), h.at(4, 60f, fresh = true), h.at(3, 60f), h.at(3, 60f, fresh = true))); h = Hand(); h.down(); assertEquals(B, h.at(3, 0f, fresh = true)); assertEquals(P, h.at(2, 0f, fresh = true)); assertEquals(P, h.at(1, 0f, fresh = true, lifted = true)) // a fourth; a tap
        h = Hand(); h.down(); assertTrue(h.s.still()); assertEquals(P, h.at(3, 10f)); assertEquals(O, h.at(3, 45f)); h = Hand(); h.down(); h.at(3, 10f); assertFalse(h.s.still()); assertEquals(O, h.at(3, 45f)) // resting, then swiped after all; a slow swipe
        h = Hand(); assertEquals(listOf(W, W, G, P), listOf(h.at(1, 0f, fresh = true), h.at(1, 5f), h.at(1, 10f), h.at(1, 60f))); assertFalse(h.s.late()); assertEquals(P, h.at(1, 60f, fresh = true, lifted = true)) // one finger scrolls
        h = Hand(); assertEquals(listOf(W, G, W), listOf(h.at(1, 0f, fresh = true), h.at(1, 0f, fresh = true, lifted = true), h.at(1, 0f, fresh = true))); assertTrue(h.s.late()); assertTrue(h.s.given); assertEquals(P, h.at(1, 60f)) // a tap; one that stays
        h = Hand(); assertEquals(listOf(W, W, W, G, P), listOf(h.at(1, 0f, fresh = true), h.at(2, 0f, fresh = true), h.at(2, 20f), h.at(2, 30f), h.at(3, 30f, top = 500f, fresh = true))) // two fingers
        h = Hand(); h.at(1, 0f, fresh = true); assertTrue(h.s.late()); assertEquals(listOf(P, T, O), listOf(h.at(2, 0f, fresh = true), h.at(3, 0f, fresh = true), h.at(3, 45f))); assertTrue(h.s.given) // slowly put down: HarmonyOS has them already
    }

    @Test fun rate() { val r = Rate(); fun pic(t: Long, n: Int) = (t shl 20) or (n.toLong() and 0xfffff)
        assertFalse(r.ask(0, 5_000_000)); var n = 0xffff0; var t = 9_000_000L; var last = 0L; for (k in 1..200) { t += 8333; n++; last = pic(t, n); if (k % 12 == 0 || k % 25 == 0) r.ask(last, t + 3000) }; assertEquals(120, r.fps) // however unevenly it is asked, and over the end of the count
        assertFalse(r.ask(last, t + 200_000)); assertEquals(120, r.fps); assertTrue(r.ask(last, t + 301_000)); assertEquals(0, r.fps); assertFalse(r.ask(last, t + 400_000)) // it stands
        t += 2_000_000; for (k in 1..30) { t += 33333; n++; if (k % 3 == 0) r.ask(pic(t, n), t) }; assertEquals(30, r.fps) }

    @Test fun pane() {
        val f = Pane.first(800f, 360f, true); assertEquals(Pane(8f, 172f, 784f, 180f), f); assertEquals(f, Pane.read("", 800f, 360f, true)); assertEquals(f, Pane.read("1 2 x 4", 800f, 360f, true)); assertEquals(f, Pane.read(f.toString(), 800f, 360f, true))
        assertEquals(Pane(300f, 172f, 492f, 180f), f.pull(Pane.LEFT, 292f, 50f, 800f, 360f, true)); assertEquals(Pane(8f, 172f, 300f, 130f), f.pull(Pane.RIGHT or Pane.BOTTOM, -900f, -900f, 800f, 360f, true)); assertEquals(Pane(0f, 0f, 792f, 352f), f.pull(Pane.LEFT or Pane.TOP, -900f, -900f, 800f, 360f, true))
        assertEquals(Pane(16f, 0f, 784f, 180f), f.move(50f, -500f, 800f, 360f)); assertEquals(Pane(0f, 0f, 360f, 180f), Pane.read(f.toString(), 360f, 180f, false)) // on a smaller screen
    }

    @Test fun board() {
        val said = mutableListOf<String>(); val b = Board { k, on -> said += (if (on) "+" else "-") + k }
        fun told() = said.joinToString(" ").also { said.clear() }
        val all = Board.wide(false).flatten() + Board.wide(true).flatten() + Board.narrow(false).flatten() + Board.narrow(true).flatten()
        fun key(l: String) = all.first { it.low == l }
        fun tap(l: String) { b.press(0, key(l)); b.lift(0) }
        for (r in Board.wide(false) + Board.wide(true)) assertEquals(15f, Board.total(r)); for (p in listOf(false, true)) for (r in Board.narrow(p)) assertTrue(Board.total(r) <= 10f)
        for ((l, c) in listOf("a" to 30, "l" to 38, "z" to 44, "m" to 50, "p" to 25, "1" to 2, "0" to 11, "-" to 12, "=" to 13, "[" to 26, "]" to 27, ";" to 39, "'" to 40, "`" to 41, "\\" to 43, "," to 51, "/" to 53, "F1" to 59, "F10" to 68, "F11" to 87, "F12" to 88)) assertEquals(c, key(l).code, l)
        tap("a"); assertEquals("+30 -30", told())
        tap("⇧"); assertEquals("", told()); assertTrue(b.upper); tap("a"); tap("a"); assertEquals("+42 +30 -30 -42 +30 -30", told())                       // Shift for one key; never by itself
        tap("⇧"); tap("⇧"); assertTrue(b.locked); tap("a"); tap("s"); tap("⇧"); assertFalse(b.upper); assertEquals("+42 +30 -30 -42 +42 +31 -31 -42", told()) // it stays
        tap("⇧"); b.press(1, key("a")); b.press(2, key("s")); b.lift(1); b.lift(2); assertEquals("+42 +30 -42 +31 -30 -31", told())                             // quick typing: only the first is a capital
        b.press(1, key("Alt")); tap("Tab"); tap("Tab"); b.lift(1); assertEquals("+56 +15 -15 +15 -15 -56", told()); assertFalse(b.on(Board.ALT))              // held while others are typed
        tap("Ctrl"); tap("⇧"); tap("s"); assertEquals("+29 +42 +31 -31 -29 -42", told()); tap("Ctrl"); tap("Ctrl"); assertEquals("+29 -29", told()); tap("Win"); assertEquals("+125 -125", told()); tap("中/A"); assertEquals("+42 -42", told())
        b.press(1, key("Ctrl")); b.press(2, key("c")); b.reset(); assertEquals("+29 +46 -46 -29", told()); b.lift(2); b.lift(1); assertEquals("", told()); assertFalse(b.on(Board.CTRL))
        val w = Board.wide(false); assertEquals("Esc", Board.at(w, 0f, 0f).low); assertEquals("→", Board.at(w, 1f, 1f).low); assertEquals("a", Board.at(Board.narrow(false), 0f, .55f).low); assertEquals("l", Board.at(Board.narrow(false), 1f, .55f).low)
        tap("Fn"); assertTrue(b.fn); tap("#+="); assertTrue(b.signs); assertEquals("", told())
    }

    @Test fun licencesAreReadAndFlow() { val p = Licences.read("# x\n= @inside\nMesa|26|MIT|A, B|https://x|mesa.txt|@mesa\n\n= @libraries\n"); assertEquals(2, p.size); assertEquals("@inside", p[0].name); assertEquals("@mesa", p[0].list[0].about); assertEquals("mesa.txt", p[0].list.single().file); assertTrue(p[1].list.isEmpty())
        assertEquals(listOf("GNU GPL\nVersion 3", "The licenses for most software are designed to take away your freedom"), Licences.flow("      GNU GPL\n   Version 3\n\n  The licenses for most software are designed to take away your\nfreedom\n")) }

    @Test fun wifiScan() {
        assertEquals(0, WifiScan.secFromFlags("[ESS]"))
        assertEquals(1, WifiScan.secFromFlags("[WEP][ESS]"))
        assertEquals(2, WifiScan.secFromFlags("[WPA2-PSK-CCMP][ESS]"))
        assertEquals(3, WifiScan.secFromFlags("[WPA2-EAP/SHA1-CCMP][ESS]"))
        assertEquals(4, WifiScan.secFromFlags("[WPA2-PSK+SAE-CCMP][ESS]"))
        assertEquals(6, WifiScan.secFromFlags("[OWE-CCMP][ESS]"))
        assertEquals("open", WifiScan.cmdSecArg(0))
        assertEquals("owe", WifiScan.cmdSecArg(6))
        assertEquals("wpa3", WifiScan.cmdSecArg(4))
        assertEquals("wep", WifiScan.cmdSecArg(1))
        assertEquals("wpa2", WifiScan.cmdSecArg(2))

        val hex64 = "0123456789abcdef".repeat(4)
        assertTrue(WifiScan.isPlaceholderSecret("msh-no-password"))
        assertFalse(WifiScan.isPlaceholderSecret("real-password"))
        assertTrue(WifiScan.isRawHexPsk(hex64))
        assertFalse(WifiScan.isRawHexPsk(hex64.drop(1)))
        assertFalse(WifiScan.isRawHexPsk(hex64.drop(1) + "g"))
        assertTrue(WifiScan.validSecret(0, ""))
        assertTrue(WifiScan.validSecret(6, ""))
        assertFalse(WifiScan.validSecret(2, "msh-no-password"))
        assertFalse(WifiScan.validSecret(2, "short"))
        assertTrue(WifiScan.validSecret(2, "12345678"))
        assertTrue(WifiScan.validSecret(2, hex64))
        assertTrue(WifiScan.validSecret(4, "abc"))
        assertFalse(WifiScan.validSecret(4, ""))
        assertFalse(WifiScan.validSecret(1, "msh-no-password"))
        assertTrue(WifiScan.validSecret(1, "12345"))

        val cjk = "测试网络名称超长一二三四五六"
        val truncated = WifiScan.cleanSsid(cjk)
        assertTrue(truncated.encodeToByteArray().size <= 32)
        assertTrue(cjk.startsWith(truncated))
        assertEquals("a b c", WifiScan.cleanSsid("a\tb\nc"))

        val formatted = WifiScan.formatScan(listOf(
            WifiScan.Ap("Weak", "aa:bb:cc:dd:ee:01", 2412, -75, 2, 4),
            WifiScan.Ap("BadZero", "00:00:00:00:00:00", 2412, -30, 2, 4),
            WifiScan.Ap("Strong", "AA:BB:CC:DD:EE:02", 5180, -42, 4, 6),
            WifiScan.Ap("StrongDup", "aa:bb:cc:dd:ee:02", 5180, -60, 4, 6),
            WifiScan.Ap("BadFreq", "aa:bb:cc:dd:ee:03", 0, -50, 0, 0)
        ))
        assertEquals(
            "aa:bb:cc:dd:ee:02\t5180\t-42\t4\t6\tStrong\n" +
            "aa:bb:cc:dd:ee:01\t2412\t-75\t2\t4\tWeak\n",
            formatted
        )

        val parsed = WifiScan.parseCmdScanResults("""
            BSSID              Frequency  RSSI  Age(sec)  SSID                                 Flags
            11:22:33:44:55:66  5180       -48   1.23      My [5G] Home                         [WPA2-PSK-CCMP][ESS]
            aa:bb:cc:dd:ee:ff  2437       -62   2.50      客厅 Wi-Fi                           [WPA2-SAE-CCMP][ESS]
            00:11:22:33:44:55  2412       -70   0.50      Open Cafe                            [ESS]
            32:**:**:**:a0:a8  5745       -55   1.00      Masked AP                            [WPA2-PSK-CCMP][ESS]
            00:07:46:70:08:df  5200       -87(0:-92/1:-89)  2.062  Skyworth6676                [WPA2-PSK-CCMP-128][RSN-PSK-CCMP-128][ESS]
            da:31:2c:73:78:b1  5200       -86(0:-88/1:-90)  2.113                              [WPA2-PSK-CCMP-128][RSN-PSK+SAE-CCMP-128][ESS][MFPC]
            b6:6b:11:32:47:e3  5745       -71(0:-72/1:-81)  2.552  智慧平板显示终端              [WPA2-PSK-CCMP-128][RSN-PSK-CCMP-128][ESS]
        """.trimIndent())
        assertEquals(6, parsed.size)
        assertEquals(WifiScan.Ap("My [5G] Home", "11:22:33:44:55:66", 5180, -48, 2, 5), parsed[0])
        assertEquals(WifiScan.Ap("客厅 Wi-Fi", "aa:bb:cc:dd:ee:ff", 2437, -62, 4, 4), parsed[1])
        assertEquals(WifiScan.Ap("Open Cafe", "00:11:22:33:44:55", 2412, -70, 0, 4), parsed[2])
        assertEquals("Masked AP", parsed[3].ssid)
        assertTrue(WifiScan.validBssid(parsed[3].bssid))
        assertTrue(WifiScan.isSyntheticBssid(parsed[3].bssid))
        assertFalse(WifiScan.isSyntheticBssid("00:07:46:70:08:df"))
        assertTrue(WifiScan.isSyntheticBssid("02:00:00:00:00:00"))
        assertEquals(WifiScan.Ap("Skyworth6676", "00:07:46:70:08:df", 5200, -87, 2, 5), parsed[4])
        assertEquals(WifiScan.Ap("智慧平板显示终端", "b6:6b:11:32:47:e3", 5745, -71, 2, 5), parsed[5])

        val status = WifiScan.parseCmdStatus("""
            Wifi is enabled
            ==== ClientModeManager instance: ConcreteClientModeManager{id=1 iface=wlan1 role=ROLE_CLIENT_SECONDARY} ====
            Wifi is not connected
            ==== ClientModeManager instance: ConcreteClientModeManager{id=2 iface=wlan0 role=ROLE_CLIENT_PRIMARY} ====
            Wifi is connected to "Home 5G"
            WifiInfo: SSID: "Home 5G", BSSID: 32:**:**:**:a0:a8, Security type: 4, Supplicant state: COMPLETED, Wi-Fi standard: 11ax, RSSI: -51, Link speed: 866Mbps, Frequency: 5180MHz
        """.trimIndent())
        assertEquals(
            "ssid=Home 5G\nbssid=02:00:00:00:00:00\nrssi=-51\nfreq=5180\nspeed=866\nsecurity=4\nstandard=6\n",
            status
        )
        assertEquals("", WifiScan.parseCmdStatus("Wifi is enabled\nWifi is not connected\n"))
    }

    @Test fun displayCutout() {
        assertEquals("auto", Settings()[Settings.CUTOUT])

        // auto: uses exact pathBounds (top > 0) when strictly inside boundingTop
        val topRect = Cutout(577, 0, 66, 98)
        val realHole = Cutout(577, 32, 66, 66)
        assertEquals(realHole, Panel.cutout("auto", 1220, topRect, realHole))

        // auto: rejects multi-cutout pathBounds spanning outside boundingTop, keeps boundingTop
        val multiSpan = Cutout(577, 32, 66, 2600)
        assertEquals(topRect, Panel.cutout("auto", 1220, topRect, multiSpan))

        // auto: never fabricates a cutout when phone has none, a corner cutout, or a top-edge notch
        assertNull(Panel.cutout("auto", 1220, null, null))
        val corner = Cutout(24, 24, 60, 60)
        assertEquals(corner, Panel.cutout("auto", 1080, Cutout(0, 0, 96, 96), corner))
        assertEquals(topRect, Panel.cutout("auto", 1220, topRect, null))

        // center: preserves an already centered floating hole, or recovers top = bottom - width for single punch-hole ROMs without getCutoutPath()
        val realWideHole = Cutout(560, 28, 100, 64)
        assertEquals(realWideHole, Panel.cutout("center", 1220, Cutout(560, 0, 100, 92), realWideHole))
        assertEquals(Cutout(577, 32, 66, 66), Panel.cutout("center", 1220, topRect, null))
        assertEquals(Cutout(568, 28, 84, 84), Panel.cutout("center", 1220, Cutout(568, 0, 84, 112), null))
        // center: wide notch or missing cutout falls back to screen-scaled punch-hole
        assertEquals(Cutout(577, 32, 66, 66), Panel.cutout("center", 1220, Cutout(460, 0, 300, 98), null))
        assertEquals(Cutout(510, 29, 59, 59), Panel.cutout("center", 1080, null, null))
        assertEquals(Cutout(681, 38, 78, 78), Panel.cutout("center", 1440, null, null))
        // stays inside shallower physical bounding rect when width >= bottom or fallback applies
        assertEquals(Cutout(577, 14, 66, 66), Panel.cutout("center", 1220, Cutout(555, 0, 110, 80), null))

        // unrotateCutout maps rotated display cutouts back to portrait (rotation 0) coordinates
        val cornerPortrait = Cutout(20, 30, 60, 70) // left=20, top=30, right=80, bottom=100 on 1220x2712
        assertEquals(cornerPortrait, Panel.unrotateCutout(cornerPortrait, 1220, 2712, 0))
        assertEquals(cornerPortrait, Panel.unrotateCutout(Cutout(30, 1140, 70, 60), 1220, 2712, 1))
        assertEquals(cornerPortrait, Panel.unrotateCutout(Cutout(1140, 2612, 60, 70), 1220, 2712, 2))
        assertEquals(cornerPortrait, Panel.unrotateCutout(Cutout(2612, 20, 70, 60), 1220, 2712, 3))

        // none: clears cutout
        assertNull(Panel.cutout("none", 1220, topRect, realHole))

        // applyCutout handles normal tags, whitespace-padded tags, and self-closing tags
        val xmlSpaced = "<config><cutoutArea >1 2 3 4</cutoutArea><defaultDisplayCutoutPath >M1 2 Z</defaultDisplayCutoutPath></config>"
        assertEquals(
            "<config><cutoutArea>577 32 66 66</cutoutArea><defaultDisplayCutoutPath>M577 32 L643 32 v 66 h -66 Z</defaultDisplayCutoutPath></config>",
            Panel.applyCutout(xmlSpaced, Cutout(577, 32, 66, 66))
        )
        val xmlSelfClosing = "<config><cutoutArea/><defaultDisplayCutoutPath/></config>"
        assertEquals(
            "<config><cutoutArea>0 0 0 0</cutoutArea><defaultDisplayCutoutPath></defaultDisplayCutoutPath></config>",
            Panel.applyCutout(xmlSelfClosing, null)
        )
    }

    @Test fun runtimeOwners() {
        val rt = "/data/app/~~abc/moe.n4tsu.ash-def/lib/arm64/libmsh.so"
        val base = "/data/user/0/moe.n4tsu.ash/files/d1"
        // The app starts the runtime itself: init ("1ROOT"), the helper ("-d ROOT"), a command and a shell (ROOT, with the developer token when there is one)
        assertEquals("d1", Fleet.owner("$rt\u00001$base/root\u0000/system/bin/init\u0000/bin/init\u0000--second-stage\u00000\u0000"))
        assertEquals("d1", Fleet.owner("$rt\u0000-d\u0000$base/root\u0000"))
        assertEquals("d1", Fleet.owner("$rt\u0000$base/root\u0000/system/bin/sh\u0000sh\u0000-c\u0000id\u0000"))
        assertEquals("d1", Fleet.owner("$rt\u0000T123:$base/root\u0000/system/bin/sh\u0000sh\u0000"))
        assertEquals("$base/root", Fleet.runtimeRoot("$rt\u0000T123:$base/root\u0000/system/bin/sh\u0000sh\u0000"))
        // Programs inside HarmonyOS, as runtime/sys.cc starts them: "msh +ROOT", or "+!ROOT" when tracing
        assertEquals("d1", Fleet.owner("msh\u0000+$base/root\u0000/system/bin/init\u0000/bin/init\u0000"))
        assertEquals("d1", Fleet.owner("msh\u0000+!$base/root\u0000/system/bin/sh\u0000sh\u0000"))
        // Not a runtime process, or a command line without a root
        assertNull(Fleet.owner(""))
        assertNull(Fleet.owner("moe.n4tsu.ash\u0000android.app.ActivityThread\u0000"))
        assertNull(Fleet.owner("/system/bin/init\u0000second_stage\u0000"))
        assertNull(Fleet.owner("$rt\u0000-d\u0000"))
        assertNull(Fleet.owner("$rt\u0000--second-stage\u0000"))
        // The recovery program runs on the container's folder, not on its root
        assertEquals("recovery", Fleet.owner("$rt\u0000$base/recovery\u0000/bin/sh\u0000sh\u0000-c\u0000updater\u0000"))
    }
}
