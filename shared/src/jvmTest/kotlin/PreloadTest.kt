import droidmony.*
import java.io.*
import java.nio.channels.FileChannel
import java.util.zip.Deflater
import kotlin.random.Random
import kotlin.test.*

/** One app out of a package without reading all of it. */
class PreloadTest {
    private val whole = Random(3).nextBytes(900_000); private val head = 1000; private val starts = ArrayList<Int>()
    private val zip = File.createTempFile("preload", ".zip").apply { deleteOnExit(); val o = ByteArrayOutputStream(); o.write(ByteArray(77)); val d = Deflater(6, true); val b = ByteArray(1 shl 16)
        for (k in 0 until 3) { starts += o.size(); d.setInput(whole, k * 300_000, 300_000); while (true) { val n = d.deflate(b, 0, b.size, Deflater.FULL_FLUSH); o.write(b, 0, n); if (n < b.size) break } }; starts += o.size(); writeBytes(o.toByteArray()) }
    private fun text(size: Long = zip.length(), to: Int = starts[2], made: Int = 1, folder: String = "A", host: String = "update.dbankcdn.com") = """{"format":1,"made":$made,"packages":[{"url":"https://$host/a.zip","size":$size,"image":$head,"length":900000}],"apps":[{"bundle":"a.b","name":"A","version":"2","code":2,"min":50000012,"types":["phone"],"package":0,"folder":"$folder","size":5,"files":{"A.hap":"00"},
        "parts":[[${starts[0]},${starts[1]},0,$head,3000],[${starts[1]},$to,300000,400000,450000]]},{"bundle":"a.b","name":"A","version":"3","code":3,"min":70100023,"types":["phone","tablet"],"package":0,"folder":"A","size":5,"files":{"A.hap":"00"},"parts":[]}]}"""
    private fun app(size: Long = zip.length(), to: Int = starts[2]) = Preload(text(size, to))
    private fun take(p: Preload): ByteArray { val f = File.createTempFile("preload", ".image"); try { FileSource(FileChannel.open(zip.toPath())).use { s -> RandomAccessFile(f, "rw").use { Preload.take(p.apps[0], s, it) { } } }; return f.readBytes() } finally { f.delete() } }

    @Test fun parts() { val r = take(app()); assertEquals(900_000 - head, r.size); assertContentEquals(whole.copyOfRange(head, 3000), r.copyOfRange(0, 3000 - head)); assertContentEquals(whole.copyOfRange(400_000, 450_000), r.copyOfRange(400_000 - head, 450_000 - head)); assertTrue(r.copyOfRange(3000 - head, 400_000 - head).all { it == 0.toByte() }) }
    @Test fun another() { assertFailsWith<IOException> { take(app(size = zip.length() + 1)) }; assertFailsWith<IOException> { take(app(to = starts[1] + 5000)) } }
    @Test fun fits() { val p = app(); assertEquals("2", p.of("phone", "7.0.0.107 SP8").single().version); assertEquals("3", p.of("phone", "7.1.0.1").single().version); assertTrue(p.of("2in1", "7.0.0.105").isEmpty()) }
    @Test fun newest() { assertEquals(2, Preload.newest(listOf(text(made = 1), text(made = 2), "", text(made = 9).replace("\"format\":1", "\"format\":2"), "404: Not Found"))!!.made)
        assertNull(Preload.newest(listOf(text(folder = "../x"), text(host = "example.com"), text(size = 10)))) }
    @Test fun list() { val p = Preload(File("../app/src/main/assets/preload.json").readText()); assertTrue(p.apps.isNotEmpty()); for (a in p.apps) { assertTrue(NetSource.good(a.pack.url)); assertTrue(a.files.isNotEmpty()); for (q in a.parts) assertTrue(q.from in 0 until q.to && q.to <= a.pack.size && q.out <= q.first && q.first < q.end && q.end <= a.pack.length, a.bundle) } }
}
