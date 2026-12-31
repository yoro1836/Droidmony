package moe.n4tsu.ash.ui

import android.content.Context
import android.net.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import moe.n4tsu.ash.*
import moe.n4tsu.ash.R
import droidmony.*
import droidmony.State
import kotlinx.coroutines.*
import java.net.*

private class Result(val name: String, val value: String?, val ok: Boolean)

@Composable fun NetPage(d: Device, back: () -> Unit) { val l = LocalLive.current; val c = LocalContext.current; val on = l.on(d.id)
    val told by produceState<Map<String, String>>(emptyMap(), d.id, on) { while (true) { value = withContext(Dispatchers.IO) { told(c, d.id) }; delay(2000) } }
    Page(t(R.string.network), back, d.name) { p -> Column(p) {
        Group(t(R.string.what_harmonyos_sees), if (on) null else t(R.string.from_the_last_start_it)) {
            info(R.drawable.ic_lan, t(R.string.connection), listOf(t(R.string.none_net), t(R.string.cable), "Wi-Fi", t(R.string.mobile)).getOrElse(told["kind"]?.toIntOrNull() ?: 0) { "?" }); told["ssid"]?.let { info(R.drawable.ic_wifi, "Wi-Fi", it) }
            for (k in 0..1) told["sim$k"]?.let { info(R.drawable.ic_signal_cellular_alt, if (d.pc) "SIM ${k + 1}" else "SIM ${k + 1}", it) }; told["address"]?.let { info(R.drawable.ic_dns, t(R.string.address), it) } }
        val note = t(R.string.these_change_what_harmonyos_displays)
        Group(t(R.string.connection_net), note) { choice(R.drawable.ic_lan, t(R.string.show_as), (if (d.lies) Link.modes - "mobile" else Link.modes).map { it to if (it == "auto") l.t(R.string.auto) else modeName(it) }, d.conf[Settings.NET]) { l.set(d.id, Settings.NET, it) }
            edit(R.drawable.ic_wifi, t(R.string.wi_fi_name), d.conf[Settings.WIFI], l.t(R.string.as_androids), check = { if (Link.fits(it, true)) null else l.t(R.string.n_32_bytes_at_most) }) { l.set(d.id, Settings.WIFI, it) } }
        Text(t(R.string.a_new_wi_fi_name), Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!d.lies) for (k in 0..1) Group("SIM ${k + 1}") {
            edit(R.drawable.ic_sell, t(R.string.network_name), d.conf["sim.$k.name"], l.t(R.string.as_androids), check = { if (Link.fits(it, false)) null else l.t(R.string.too_long) }) { l.set(d.id, "sim.$k.name", it) }
            choice(R.drawable.ic_network_check, t(R.string.kind), listOf("" to l.t(R.string.auto)) + Link.kinds.map { it.first to it.second.substringBefore(" (") }, d.conf["sim.$k.type"]) { l.set(d.id, "sim.$k.type", it) }
            choice(R.drawable.ic_signal_cellular_alt, t(R.string.signal), listOf("" to l.t(R.string.auto)) + (0..5).map { "$it" to "$it" }, d.conf["sim.$k.level"]) { l.set(d.id, "sim.$k.level", it) } }
        val changed = d.conf.keys.filter { it.startsWith("net.") || it.startsWith("sim.") }
        if (changed.isNotEmpty()) FilledTonalButton({ changed.forEach { l.set(d.id, it, "") }; if (Settings.NET in changed) l.set(d.id, Settings.NET, "auto") }, shapes = ButtonDefaults.shapes()) { Sign(R.drawable.ic_restart_alt); Spacer(Modifier.width(8.dp)); Text(t(R.string.back_to_androids_values)) }
        Tests(d)
    } } }

/** The files Net.java makes for HarmonyOS, read back. */
private fun told(c: Context, id: String): Map<String, String> { val m = HashMap<String, String>(); val r = Store.folder(c, id); val n = Store.read(java.io.File(r, "run/net")).trim().split(' ')
    if (n.size >= 5) { m["kind"] = n[4]; n[0].toLongOrNull()?.let { a -> if (n[4] != "0") m["address"] = (0..3).joinToString(".") { "${(a shr (8 * it)) and 255}" } } }
    val lines = { f: String -> Settings(Store.read(java.io.File(r, "root/dev/msh/$f"))) }
    lines("wifi")["ssid"].let { if (it.isNotEmpty()) m["ssid"] = it }
    for (k in 0..1) { val s = lines(if (k == 0) "sim" else "sim1"); if (s["sim"].isNotEmpty()) m["sim$k"] = listOf(s["netname"].ifEmpty { s["simname"] }, Link.kinds.firstOrNull { it.first == s["type"] }?.second ?: "").filter { it.isNotEmpty() }.joinToString(" · ").ifEmpty { "SIM" } }; return m }

@Composable private fun Tests(d: Device) { val l = LocalLive.current; val c = LocalContext.current; val scope = rememberCoroutineScope(); val out = remember { mutableStateListOf<Result>() }; var now by remember { mutableStateOf<String?>(null) }; var job by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }; val inside = l.answers(d.id)
    Group(t(R.string.test), t(R.string.the_speed_test_loads_about)) {
        for (r in out) row { s -> SegmentedListItem(s, colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceBright), leadingContent = { Sign(if (r.ok) R.drawable.ic_check_circle else R.drawable.ic_error, tint = if (r.ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error) }, trailingContent = { Text(r.value ?: "", style = MaterialTheme.typography.bodyMediumEmphasized) }) { Text(r.name) } }
        now?.let { x -> row { s -> SegmentedListItem(s, colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceBright), leadingContent = { Busy(28.dp, LocalContentColor.current) }) { Text(x) } } }
        row { s -> SegmentedListItem(s, colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceBright)) { FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            fun go(work: suspend () -> Unit) { job?.cancel(); out.clear(); job = scope.launch { try { work() } finally { now = null } } }
            suspend fun step(name: String, f: () -> String) { now = name; val r = withContext(Dispatchers.IO) { try { Result(name, f(), true) } catch (e: Exception) { Result(name, (e.message ?: "$e").take(60), false) } }; out += r }
            Button({ go { step(l.t(R.string.name_lookup)) { time { InetAddress.getAllByName("www.huawei.com") } }; step(l.t(R.string.delay)) { val ms = (1..4).map { val n = System.nanoTime(); Socket().use { it.connect(InetSocketAddress("one.one.one.one", 443), 4000) }; (System.nanoTime() - n) / 1e6 }; "${"%.0f".format(ms.min())} ms" }
                step(l.t(R.string.internet)) { val u = URL("https://connectivitycheck.gstatic.com/generate_204").openConnection() as HttpURLConnection; u.connectTimeout = 5000; u.readTimeout = 5000; try { if (u.responseCode == 204) "OK" else throw java.io.IOException("HTTP ${u.responseCode}") } finally { u.disconnect() } }
                if (inside) { step(l.t(R.string.from_inside_harmonyos)) { val a = Store.shell(c, d.id, "ping -c 3 -W 4 one.one.one.one", 20); Regex("= [\\d.]+/([\\d.]+)/").find(a.text)?.let { "${it.groupValues[1]} ms" } ?: throw java.io.IOException(a.text.lines().lastOrNull { it.isNotBlank() } ?: "?") } } } }, shapes = ButtonDefaults.shapes(), enabled = now == null) { Text(t(R.string.connection_2)) }
            FilledTonalButton({ go { step(l.t(R.string.download)) { load(false) }; step(l.t(R.string.upload)) { load(true) } } }, shapes = ButtonDefaults.shapes(), enabled = now == null) { Text(t(R.string.speed)) } } } }
    } }
private fun time(f: () -> Unit): String { val n = System.nanoTime(); f(); return "${(System.nanoTime() - n) / 1000000} ms" }
/** Megabits a second, over at most ten seconds. */
private fun load(up: Boolean): String { val u = URL(if (up) "https://speed.cloudflare.com/__up" else "https://speed.cloudflare.com/__down?bytes=25000000").openConnection() as HttpURLConnection; u.connectTimeout = 6000; u.readTimeout = 10000; val b = ByteArray(1 shl 16); var n = 0L
    try { val t0: Long; if (up) { u.requestMethod = "POST"; u.doOutput = true; u.setFixedLengthStreamingMode(5000000); val o = u.outputStream; t0 = System.nanoTime(); while (n < 5000000) { val k = minOf(b.size.toLong(), 5000000 - n).toInt(); o.write(b, 0, k); n += k }; o.close(); if (u.responseCode != 200) throw java.io.IOException("HTTP ${u.responseCode}") } else { if (u.responseCode != 200) throw java.io.IOException("HTTP ${u.responseCode}"); val i = u.inputStream; t0 = System.nanoTime(); while (true) { val k = i.read(b); if (k < 0 || System.nanoTime() - t0 > 10_000_000_000) break; n += k } }
        return "${"%.0f".format(n * 8e3 / (System.nanoTime() - t0))} Mbps" } finally { u.disconnect() } }
