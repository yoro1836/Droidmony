import com.sun.net.httpserver.HttpServer
import droidmony.FileSource
import droidmony.Firmware
import droidmony.NetSource
import droidmony.Settings
import java.io.IOException
import java.io.InterruptedIOException
import java.net.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random
import kotlin.test.*

/** The download in parts, against a server that breaks connections, refuses and is slow. */
class NetTest {
    private var data = Random(7).nextBytes(41_234_567); private val minFrom = AtomicInteger(Int.MAX_VALUE); private val asked = AtomicInteger(); private val now = AtomicInteger(); private val most = AtomicInteger(); @Volatile private var tag = "\"a\""; @Volatile private var bad = false; @Volatile private var down = false
    /** Large parts wait here for each other: how many come side by side must not depend on how quickly the computer answers itself. */
    @Volatile private var meet: CountDownLatch? = null
    private val pool = Executors.newCachedThreadPool(); private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply { executor = pool; createContext("/") { x -> val k = asked.incrementAndGet(); most.accumulateAndGet(now.incrementAndGet(), ::maxOf); try {
        val (a, b) = Regex("bytes=(\\d+)-(\\d*)").find(x.requestHeaders.getFirst("Range"))!!.destructured.let { (a, b) -> a.toInt() to (b.toIntOrNull() ?: (data.size - 1)) }; if (b > 0) minFrom.accumulateAndGet(a, ::minOf)
        if (down || bad && k % 7 == 3) { x.sendResponseHeaders(503, -1) } else { x.responseHeaders.add("ETag", tag); x.responseHeaders.add("Content-Range", "bytes $a-$b/${data.size}"); val n = b - a + 1; if (n > 1 shl 20) meet?.let { it.countDown(); it.await(5, TimeUnit.SECONDS) }; x.sendResponseHeaders(206, n.toLong()); if (bad) Thread.sleep(Random.nextLong(30)); x.responseBody.write(data, a, if (bad && k % 5 == 1) n / 3 else n) } } catch (e: IOException) { } finally { now.decrementAndGet(); try { x.close() } catch (e: Exception) { } } }; start() }
    private fun source(stop: () -> Boolean = { false }, wait: (Boolean) -> Unit = {}, patience: Long = 20_000) = NetSource("https://update.dbankcdn.com/x.zip", stop, wait, patience, dial = { URL("http://127.0.0.1:${server.address.port}${it.file}").openConnection() as HttpURLConnection })
    @AfterTest fun end() { server.stop(0); pool.shutdownNow() }

    @Test fun whole() { val s = source(); assertEquals(data.size.toLong(), s.size); meet = CountDownLatch(5); assertContentEquals(data, s.open(0).use { it.readBytes() }); assertTrue(most.get() > 4, "side by side: $most"); assertContentEquals(data.copyOfRange(12_345_678, data.size), s.open(12_345_678).use { it.readBytes() }) }
    @Test fun broken() { val s = source(); bad = true; assertContentEquals(data, s.open(0).use { it.readBytes() }) }
    @Test fun littleLook() { val s = source(); val k = asked.get(); val b = ByteArray(56); s.open(20_000_000).use { var n = 0; while (n < 56) n += it.read(b, n, 56 - n) }; Thread.sleep(300); assertEquals(1, asked.get() - k); assertContentEquals(data.copyOfRange(20_000_000, 20_000_056), b) }
    @Test fun upTo() { val s = source(); assertContentEquals(data.copyOfRange(1_000_000, 9_000_001), s.open(1_000_000, 9_000_001).use { it.readBytes() }); Thread.sleep(300); val k = asked.get(); s.open(5, 105).use { assertEquals(100, it.readBytes().size) }; Thread.sleep(300); assertEquals(1, asked.get() - k) }
    @Test fun changed() { val s = source(); s.open(0).use { it.read(ByteArray(300_000)); tag = "\"b\""; assertFailsWith<IOException> { it.readBytes() } } }
    @Test fun stopped() { var x = false; val s = source({ x }); s.open(0).use { it.read(ByteArray(1000)); x = true; assertFailsWith<InterruptedIOException> { it.readBytes() } }; Thread.sleep(700); assertEquals(0, Thread.getAllStackTraces().keys.count { it.name == "part" && it.isAlive }) }
    @Test fun outage() { val told = mutableListOf<Boolean>(); val s = source(wait = { told.add(it) }); s.open(0).use { i -> val n = i.read(ByteArray(1000)); down = true; Thread { Thread.sleep(2500); down = false }.start(); assertEquals(data.size - n, i.readBytes().size) }; assertEquals(listOf(true, false), told) }
    @Test fun gone() { val s = source(patience = 1500); s.open(0).use { it.read(ByteArray(1000)); down = true; assertFailsWith<IOException> { it.readBytes() } } }

    private fun makeValidFirmwareZip(payloadBytes: Int): ByteArray {
        val baos = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(baos).use { z ->
            z.setLevel(java.util.zip.Deflater.NO_COMPRESSION)
            z.putNextEntry(java.util.zip.ZipEntry("package_info"))
            z.write("deviceModel=HBN-AL00\nversionCode=20700130\n".toByteArray())
            z.closeEntry()
            val u = java.util.zip.ZipEntry("update.bin").apply { method = java.util.zip.ZipEntry.DEFLATED }
            z.putNextEntry(u)
            // High-entropy random bytes remain ~payloadBytes even with DEFLATED
            z.write(Random(42).nextBytes(payloadBytes))
            z.closeEntry()
        }
        return baos.toByteArray()
    }

    @Test fun resumeEtagAndVerify() {
        val dir = java.io.File(System.getProperty("java.io.tmpdir"), "fw-resume-" + System.nanoTime()); dir.mkdirs()
        try {
            assertEquals("Droidmony_pura70-7.0.0.130_update_full_base.zip", Firmware.cacheName(Firmware.offers.first(), null, ""))
            data = makeValidFirmwareZip(18 * 1024 * 1024)
            val part = java.io.File(dir, "fw.zip.part"); val dest = java.io.File(dir, "fw.zip"); val meta = java.io.File(dir, "fw.zip.meta")
            val url = "https://update.dbankcdn.com/x.zip"

            // 1. Stop after crossing first 8 MiB checkpoint
            var halt = false
            val s1 = source({ halt })
            assertFailsWith<InterruptedIOException> {
                Firmware.FileSink(part, dest).use { sink ->
                    Firmware.download(s1, sink, meta, url, s1.etag, { halt }) { done, _ -> if (done >= 10L shl 20) halt = true }
                }
            }
            assertFalse(dest.exists()); assertTrue(part.exists()); assertTrue(meta.exists())
            val saved = Settings(meta.readText())["written"].toLong()
            assertTrue(saved >= 8L shl 20, "checkpoint written: $saved")

            // 2. Resume and finish without re-fetching from byte 0
            val s2 = source()
            minFrom.set(Int.MAX_VALUE)
            val pack = Firmware.FileSink(part, dest).use { sink ->
                Firmware.download(s2, sink, meta, url, s2.etag)
            }
            assertTrue(minFrom.get() >= (8 shl 20), "resumed at ${minFrom.get()} instead of >= 8 MiB")
            assertEquals("pura70-7.0.0.130", pack.offer?.id)
            assertEquals("pura70-7.0.0.130", pack.exactOffer?.id)
            assertEquals("7.0.0.130 SP6", pack.offerVersion)
            assertTrue(dest.isFile); assertFalse(part.exists()); assertFalse(meta.exists())
            assertContentEquals(data, dest.readBytes())

            // 3. ETag mismatch resets partial download cleanly from byte 0
            dest.delete()
            part.writeBytes(ByteArray(9 shl 20) { 0x7f })
            meta.writeText("url=$url\nsize=${data.size}\netag=\"old\"\nwritten=${9L shl 20}\n")
            tag = "\"new-etag\""
            val s3 = source()
            minFrom.set(Int.MAX_VALUE)
            Firmware.FileSink(part, dest).use { sink -> Firmware.download(s3, sink, meta, url, s3.etag) }
            assertEquals(0, minFrom.get())
            assertContentEquals(data, dest.readBytes())

            // 4. Corrupt non-firmware payload aborts and cleans up
            dest.delete()
            data = Random(99).nextBytes(200_000)
            val s4 = source()
            assertFailsWith<IOException> {
                Firmware.FileSink(part, dest).use { sink -> Firmware.download(s4, sink, meta, url, s4.etag) }
            }
            assertFalse(dest.exists()); assertFalse(part.exists()); assertFalse(meta.exists())

            // 5. Write-only channel sink (like MediaStore FileOutputStream.channel) verifies via openRead()
            val woPart = java.io.File(dir, "wo.zip.part"); val woDest = java.io.File(dir, "wo.zip"); val woMeta = java.io.File(dir, "wo.zip.meta")
            data = makeValidFirmwareZip(300_000)
            val s5 = source()
            val woSink = object : Firmware.DownloadSink {
                private val fos = java.io.FileOutputStream(woPart)
                override val channel = fos.channel
                override val uriText = woPart.path
                override fun openRead(): droidmony.Source {
                    val r = java.io.RandomAccessFile(woPart, "r")
                    return FileSource(r.channel, r)
                }
                override fun commit() { close(); java.nio.file.Files.move(woPart.toPath(), woDest.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING) }
                override fun abort() { close(); woPart.delete() }
                override fun close() { try { fos.close() } catch (_: IOException) {} }
            }
            val woPack = woSink.use { Firmware.download(s5, it, woMeta, url, s5.etag) }
            assertEquals("pura70-7.0.0.130", woPack.offer?.id)
            assertEquals("pura70-7.0.0.130", woPack.exactOffer?.id)
            assertTrue(woDest.isFile); assertFalse(woPart.exists())
            val customA = "https://update.dbankcdn.com/a/update_full_base.zip"
            val customB = "https://update.dbankcdn.com/b/update_full_base.zip"
            val customName = Firmware.cacheName(null, null, customA)
            assertNotEquals(customName, Firmware.cacheName(null, null, customB))
            assertFalse("_update_full_base_update_full_base" in customName)
            val customPack = droidmony.Pack("ALN-AL00", "20500100", 0L, 0L, 0L)
            assertEquals(customName, Firmware.cacheName(null, customPack, customA))
            val oldP70 = droidmony.Pack("HBN-AL00;HBN-AL10;HBN-AL80", "20700107", 0L, 0L, 0L)
            assertEquals("Pura 70 Pro+", oldP70.offer?.name)
            assertEquals("phone", oldP70.offer?.kind)
            assertNull(oldP70.exactOffer)
            assertEquals("7.0.0.107", oldP70.offerVersion)
            assertEquals(customName, Firmware.cacheName(null, oldP70, customA))

            // 6. FileSource.close() closes underlying channel and closer
            val tmp = java.io.File(dir, "close.bin").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            var closerCalled = false
            val raf = java.io.RandomAccessFile(tmp, "r")
            val fs = FileSource(raf.channel, java.io.Closeable { closerCalled = true; raf.close() })
            fs.close()
            assertTrue(closerCalled); assertFalse(raf.channel.isOpen)
        } finally { dir.deleteRecursively() }
    }
}
