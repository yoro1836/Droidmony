package moe.n4tsu.ash.ui

import android.Manifest
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.*
import moe.n4tsu.ash.*
import moe.n4tsu.ash.R
import moe.n4tsu.ash.Job
import droidmony.*
import kotlinx.coroutines.*

/** A new container, on pages of its own, one question on each: where its system comes from, which one, what it is called, and at last whether all is right. `from`: a container to copy. */
@Composable fun CreatePage(from: Device?, back: () -> Unit, preselectedKey: String? = null, made: (Job) -> Unit) {
    val l = LocalLive.current; val c = LocalContext.current; val home = androidx.activity.compose.LocalActivity.current as? Home; val scope = rememberCoroutineScope()
    var way by rememberSaveable { mutableStateOf(if (from != null) "share" else if (preselectedKey != null) "file" else "net") }
    var offer by rememberSaveable { mutableStateOf(Firmware.offers.first().id) }; var url by rememberSaveable { mutableStateOf("") }; var name by rememberSaveable { mutableStateOf("") }
    var src by rememberSaveable { mutableStateOf(from?.id ?: l.devices.firstOrNull()?.id ?: "") }; var data by rememberSaveable { mutableStateOf(from != null) }
    var keepZip by rememberSaveable { mutableStateOf(Store.app(c).on(Settings.KEEP_ZIP)) }
    var file by remember { mutableStateOf<Firm?>(null) }; var wrong by remember { mutableStateOf<String?>(null) }; var reading by remember { mutableStateOf(false) }; var mobile by remember { mutableStateOf(false) }
    var scanRound by remember { mutableIntStateOf(0) }
    var scan by remember { mutableStateOf(FirmwareStore.ScanResult(emptyList(), emptyList())) }

    val net = Firmware.offers.firstOrNull { it.id == offer }; val source = l.device(src)
    val targetUrl = net?.url ?: url
    val cachedHit = remember(scan, net, url) { FirmwareStore.findMatch(scan, net, targetUrl) }

    // the preinstalled apps that run on it; none for a package that is not known before it is read, and for a copy that brings its own
    val list = remember { Updates.preload(c) }; var want by rememberSaveable { mutableStateOf(listOf<String>()) }
    val fits = remember(way, net, cachedHit, file, source?.conf, data) { when (way) { "net" -> cachedHit?.pack?.let { p -> p.offer?.let { it.kind to p.offerVersion } } ?: net?.let { it.kind to it.version }; "file" -> file?.pack?.let { p -> p.offer?.let { it.kind to p.offerVersion } }; else -> source?.takeIf { !data }?.let { it.conf[Settings.KIND] to it.conf[Fleet.VERSION] } }?.let { (k, v) -> list.of(Installer.type(k), v) } ?: emptyList() }
    val chosen = fits.filter { it.bundle in want }

    val steps = (if (way == "share") listOf("way", "source", "contents", "name") else listOf("way", way, "name")) + (if (fits.isNotEmpty()) listOf("apps") else emptyList()) + "check"
    var step by rememberSaveable { mutableIntStateOf(if (from != null || preselectedKey != null) 2 else 0) }
    val at = steps[step.coerceIn(steps.indices)]

    LaunchedEffect(scanRound) {
        val res = withContext(Dispatchers.IO) { FirmwareStore.scan(c) }
        scan = res
        if (preselectedKey != null && file == null) {
            res.packages.firstOrNull { it.key == preselectedKey }?.let { file = it.toFirm() } ?: run { step = 1 }
        }
    }

    val choose = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u: Uri? ->
        if (u != null) {
            reading = true; wrong = null; file = null
            scope.launch {
                try {
                    FirmwareStore.rememberDoc(c, u)
                    file = withContext(Dispatchers.IO) { val f = Firm(Installer.name(c, u), uri = u); Firm(f.name, uri = u, pack = f.source(c, { false }) { }.use { Firmware.look(it) }) }
                } catch (e: Exception) { wrong = e.message ?: "$e" }
                reading = false
            }
        }
    }
    val chooseFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { u: Uri? ->
        if (u != null) { FirmwareStore.rememberFolder(c, u); scanRound++ }
    }

    val partialHit = remember(scan, net, url) { FirmwareStore.findPartial(scan, net, targetUrl) }
    LaunchedEffect(partialHit?.fileName) { if (partialHit != null) keepZip = true }

    val kind = when (way) { "net" -> cachedHit?.pack?.offer?.kind ?: net?.kind; "file" -> file?.pack?.offer?.kind; else -> source?.kind } ?: "phone"
    val hint = when (way) { "net" -> net?.name ?: cachedHit?.pack?.let { hint0(it) } ?: "HarmonyOS"; "file" -> file?.pack?.let { it.offer?.name ?: it.model.substringBefore(';') }?.ifEmpty { null } ?: "HarmonyOS"; else -> if (data) l.t(R.string.copy_of, source?.name) else source?.conf?.get(Fleet.MODEL)?.ifEmpty { null } ?: "HarmonyOS" }.let { h -> var n = h; var i = 2; while (l.devices.any { it.name == n }) n = "$h ${i++}"; n }
    val size by produceState(0L, way, src, data) { value = if (way == "share" && data) withContext(Dispatchers.IO) { Installer.size(c, java.io.File(Store.root(c, src), "data")) } else 0L }

    val baseRoom = if (way == "share") (size + (400L shl 20)) to (size + (100L shl 20)) else if (way == "net" && net == null && cachedHit == null) Firmware.room("pc") else if (way == "file" && file == null) null else (if (way == "net") cachedHit?.pack?.offer ?: net else file?.pack?.offer)?.room ?: Firmware.room(kind)
    val zipTotal = net?.size ?: partialHit?.total ?: if (kind == "pc") 12_000_000_000L else 7_100_000_000L
    val extraZipPeak = if (way == "net" && keepZip && cachedHit == null) maxOf(0L, zipTotal - (partialHit?.downloaded ?: 0L)) else 0L
    val extraZipKept = if (way == "net" && keepZip && cachedHit == null) zipTotal else 0L
    val appRoom = chosen.sumOf { it.size * 2 } // HarmonyOS keeps the package and what it unpacks out of it
    val room = baseRoom?.let { (it.first + extraZipPeak + appRoom) to (it.second + extraZipKept + appRoom) }
    val streamWouldFit = way == "net" && keepZip && cachedHit == null && baseRoom != null && l.free > baseRoom.first && (room != null && l.free <= room.first)

    val ramGb = remember { Limits.memoryGb(c) }
    val ramOk = ramGb == 0 || ramGb >= Meter.MIN_RAM_GB
    val ramGood = ramGb == 0 || ramGb >= Meter.GOOD_RAM_GB
    val enough = room == null || l.free == 0L || l.free > room.first
    val ready = ramOk && enough && when (way) { "net" -> net != null || NetSource.good(url); "file" -> file != null; else -> source != null && !(data && l.on(src)) }
    fun go() {
        val n = name.trim().ifEmpty { hint }; val apps = chosen.map { it.bundle }
        if (way != "share") home?.ask(Manifest.permission.POST_NOTIFICATIONS)
        made(when (way) {
            "net" -> if (cachedHit != null) Installer.install(c, cachedHit.toFirm(), n, cachedHit.pack.offer?.kind ?: net?.kind ?: "phone", l.say, apps = apps)
                else Installer.install(c, Firm(n, url = targetUrl), n, net?.kind ?: "phone", l.say, keepZip = keepZip, apps = apps)
            "file" -> Installer.install(c, file!!, n, file!!.pack?.offer?.kind ?: "phone", l.say, apps = apps)
            else -> Installer.create(c, source!!, n, data, l.say, apps)
        })
    }
    if (mobile) Sure(t(R.string.download_over_mobile_data), t(R.string.about_will_be_used_wi, net?.let { Meter.size(maxOf(0L, it.size - (partialHit?.downloaded ?: 0L))) } ?: "7–12 GB"), t(R.string.download), close = { mobile = false }) { go() }

    val before = { if (step > 0) step-- else back() }; BackHandler(step > 0) { step-- }; val keyboard = LocalSoftwareKeyboardController.current
    val next = when (at) { "net" -> net != null || NetSource.good(url); "file" -> file != null; "source" -> source != null; "contents" -> !(data && l.on(src)); "check" -> ready; else -> true }
    fun forward() {
        keyboard?.hide()
        if (at != "check") step++
        else {
            val m = c.getSystemService(android.net.ConnectivityManager::class.java)
            if (way == "net" && cachedHit == null && m.isActiveNetworkMetered) mobile = true else go()
        }
    }
    Steps(step, steps.size, { back() }, if (step > 0) ({ before() }) else null, next = { h -> Onward(if (at != "check") t(R.string.next) else if (!ramOk) t(R.string.not_enough_memory) else if (!enough) t(R.string.not_enough_space) else t(R.string.create), h, if (at == "check" && ramOk && enough) (if (way == "net" && cachedHit == null) R.drawable.ic_download else R.drawable.ic_add) else null, next) { forward() } }) { i ->
        when (steps[i.coerceIn(steps.indices)]) {
            "way" -> Question(R.drawable.ic_layers, t(R.string.where_does_the_system_come), t(R.string.a_container_is_one_harmonyos)) { Group {
                pick(R.drawable.ic_download, l.t(R.string.download_from_huawei), l.t(R.string.the_official_package_from_huaweis), way == "net") { way = "net" }
                pick(R.drawable.ic_upload_file, l.t(R.string.a_saved_firmware), l.t(R.string.choose_its_zip_file), way == "file") { way = "file" }
                if (l.devices.isNotEmpty()) pick(R.drawable.ic_content_copy, l.t(R.string.from_a_container), l.t(R.string.shares_its_system_or_copies), way == "share") { way = "share" } } }
            "net" -> Question(R.drawable.ic_download, t(R.string.which_harmonyos), t(R.string.a_phones_fits_this_screen)) {
                for (two in Firmware.offers.chunked(2)) Row(Modifier.height(IntrinsicSize.Max), Arrangement.spacedBy(12.dp)) { for (o in two) OfferCard(o, o.id == offer, Modifier.weight(1f).fillMaxHeight()) { offer = o.id }; if (two.size == 1) Spacer(Modifier.weight(1f)) }
                Group { pick(R.drawable.ic_lan, l.t(R.string.another_address), l.t(R.string.a_full_package_on_a), net == null) { offer = "" } }
                if (net == null) { val bad = url.isNotEmpty() && !NetSource.good(url); OutlinedTextField(url, { url = it.trim() }, Modifier.fillMaxWidth(), label = { Text("URL") }, placeholder = { Text("https://…/update_full_base.zip") }, isError = bad, supportingText = if (bad) { { Text(t(R.string.only_addresses_of_huaweis_servers)) } } else null, shape = MaterialTheme.shapes.large, maxLines = 4) }
                if (cachedHit != null) Notice(R.drawable.ic_check_circle, t(R.string.cached_firmware_found, cachedHit.name))
                else {
                    partialHit?.let { pt -> Notice(R.drawable.ic_download, t(R.string.resume_available_notice, Meter.size(pt.downloaded), Meter.size(pt.total))) }
                    Group { switch(R.drawable.ic_save, t(R.string.keep_firmware_zip), t(R.string.keep_firmware_zip_note), keepZip) { keepZip = it } }
                }
            }
            "file" -> Question(R.drawable.ic_upload_file, t(R.string.choose_the_zip), t(R.string.the_full_package_update_full)) {
                val f = file
                Card({ if (!reading) choose.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(36.dp), colors = if (f != null) CardDefaults.cardColors(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer) else CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceBright)) { Box(Modifier.padding(24.dp)) { Head(if (reading) t(R.string.reading) else if (f != null) hint0(f.pack!!) else t(R.string.tap_to_choose), if (f != null) "${f.pack!!.offerVersion} · ${Meter.size(f.pack.packed)}\n${f.name}" else "", { if (reading) Busy(64.dp) else if (f != null) Face(kind, true) else Art(R.drawable.ic_folder, 64.dp) }) } }
                if (scan.packages.isNotEmpty()) {
                    Group(t(R.string.saved_firmware_list)) {
                        for (pkg in scan.packages) {
                            val on = f?.name == pkg.name && ((f.uri != null && f.uri == pkg.uri) || (f.file != null && f.file == pkg.file))
                            pick(outline(pkg.pack.offer?.kind ?: "phone"), "${hint0(pkg.pack)} (${pkg.pack.offerVersion})", "${Meter.size(pkg.size)} · ${pkg.location}", on) { wrong = null; file = pkg.toFirm() }
                        }
                    }
                }
                Group { tap(R.drawable.ic_folder, t(R.string.add_firmware_folder), t(R.string.add_firmware_folder_note)) { chooseFolder.launch(null) } }
                wrong?.let { Notice(R.drawable.ic_error, it, true) }
            }
            "source" -> Question(R.drawable.ic_layers, t(R.string.which_container), t(R.string.the_new_one_uses_its)) { Group { for (d in l.devices) { pick(outline(d.kind), d.name, ("HarmonyOS " + d.conf[Fleet.VERSION]).trim(), d.id == src) { src = d.id } } } }
            "contents" -> Question(R.drawable.ic_content_copy, t(R.string.what_to_copy), t(R.string.from, source?.name)) { Group { pick(R.drawable.ic_add, l.t(R.string.system_only), l.t(R.string.starts_with_the_setup_guide), !data) { data = false }; pick(R.drawable.ic_content_copy, l.t(R.string.with_apps_and_data), l.t(R.string.as_it_is_now_with), data) { data = true } }
                if (data && l.on(src)) Notice(R.drawable.ic_warning, t(R.string.switch_off_first, source?.name), true) }
            "name" -> Question(outline(kind), t(R.string.what_is_it_called), t(R.string.can_be_changed_at_any)) { OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), placeholder = { Text(hint, style = MaterialTheme.typography.titleLarge) }, textStyle = MaterialTheme.typography.titleLarge, singleLine = true, shape = MaterialTheme.shapes.large, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Next), keyboardActions = androidx.compose.foundation.text.KeyboardActions { forward() }) }
            "apps" -> Question(R.drawable.ic_apps, t(R.string.preload_which), t(R.string.preload_which_note)) {
                Group(note = t(R.string.preload_first)) { every(t(R.string.all), fits, want.toSet()) { want = it.toList() } }
                Group { for (a in fits) tick(a.name, a.version + " · " + Meter.size(a.load), a.bundle in want) { want = if (it) want + a.bundle else want - a.bundle } } }
            else -> Question(R.drawable.ic_check_circle, t(R.string.create_it_like_this), if (way == "net" && cachedHit == null) t(R.string.the_download_goes_on_with) else t(R.string.a_moment_and_it_is)) {
                Group {
                    info(R.drawable.ic_sell, l.t(R.string.name), name.trim().ifEmpty { hint })
                    info(R.drawable.ic_layers, l.t(R.string.system), when (way) { "net" -> net?.let { "${it.name}\n${it.version}" } ?: l.t(R.string.from_an_address); "file" -> file?.pack?.let { hint0(it) + "\n" + it.offerVersion } ?: ""; else -> source?.name ?: "" })
                    if (way == "net") info(R.drawable.ic_download, l.t(R.string.download), when {
                        cachedHit != null -> l.t(R.string.using_cached_package)
                        partialHit != null && keepZip -> l.t(R.string.resume_progress_line, Meter.size(partialHit.downloaded), Meter.size(partialHit.total))
                        else -> net?.let { Meter.size(it.size) } ?: "—"
                    })
                    if (way == "net" && cachedHit == null) switch(R.drawable.ic_save, l.t(R.string.keep_firmware_zip), null, keepZip) { keepZip = it }
                    if (way == "share") info(R.drawable.ic_content_copy, l.t(R.string.copied), if (data) l.t(R.string.with_apps_and_data) else l.t(R.string.system_only))
                    if (chosen.isNotEmpty()) info(R.drawable.ic_apps, l.t(R.string.preload_apps), "${chosen.size} · ${Meter.size(chosen.sumOf { it.load })}")
                }
                if (room != null) Room(room, l.free, enough)
                if (!ramOk) Notice(R.drawable.ic_error, t(R.string.memory_too_low), true)
                else if (!ramGood) Notice(R.drawable.ic_warning, t(R.string.memory_tight), false)
                if (streamWouldFit) FilledTonalButton({ keepZip = false }, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth()) { Text(t(R.string.switch_to_stream_install, Meter.size(extraZipPeak))) }
            }
        }
    }
}
private fun hint0(p: Pack) = p.offer?.name ?: p.model.substringBefore(';').ifEmpty { "HarmonyOS" }
@Composable fun Notice(icon: Int, text: String, bad: Boolean = false) = Surface(Modifier.fillMaxWidth(), MaterialTheme.shapes.large, if (bad) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer) { Row(Modifier.padding(16.dp, 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Sign(icon); Text(text, style = MaterialTheme.typography.bodyMedium) } }

@Composable private fun OfferCard(o: Offer, on: Boolean, modifier: Modifier, pick: () -> Unit) { val m = MaterialTheme.motionScheme; val s = MaterialTheme.colorScheme
    val back by animateColorAsState(if (on) s.primaryContainer else s.surfaceBright, m.defaultEffectsSpec(), label = "offer"); val round by androidx.compose.animation.core.animateDpAsState(if (on) 40.dp else 24.dp, m.fastSpatialSpec(), label = "offer")
    Card(pick, modifier, shape = RoundedCornerShape(round.coerceAtLeast(0.dp)), colors = CardDefaults.cardColors(back, if (on) s.onPrimaryContainer else s.onSurface)) { Column(Modifier.padding(20.dp), Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Face(o.kind, on, 64.dp); RadioButton(on, null) }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) { Text(o.name, style = MaterialTheme.typography.titleLargeEmphasized); Text(o.version, style = MaterialTheme.typography.bodyMedium); Text(Meter.size(o.size), style = MaterialTheme.typography.bodyMedium) } } } }

/** Free space, and what of it goes. */
@Composable private fun Room(room: Pair<Long, Long>, free: Long, enough: Boolean) = Surface(Modifier.fillMaxWidth(), RoundedCornerShape(28.dp), if (enough) MaterialTheme.colorScheme.surfaceBright else MaterialTheme.colorScheme.errorContainer) { Column(Modifier.padding(20.dp), Arrangement.spacedBy(12.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) { Sign(R.drawable.ic_storage); Spacer(Modifier.width(12.dp)); Text(if (enough) t(R.string.space) else t(R.string.not_enough_space), Modifier.weight(1f), style = MaterialTheme.typography.titleMediumEmphasized); Text(t(R.string.free, Meter.size(free)), style = MaterialTheme.typography.bodyMedium) }
    LinearProgressIndicator({ if (free <= 0) 0f else (room.first.toFloat() / free).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().height(8.dp), if (enough) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
    Text(t(R.string.while_it_is_made_about, Meter.size(room.first), Meter.size(room.second)), style = MaterialTheme.typography.bodyMedium) } }

/** A container on its way: how far, how fast, which step. */
@Composable fun JobPage(j: Job, back: () -> Unit, open: (String) -> Unit) { val l = LocalLive.current; val power = rememberPower(); var stop by remember { mutableStateOf(false) }; val s = MaterialTheme.colorScheme; val bad = j.error != null; val h = ButtonDefaults.MediumContainerHeight
    if (stop) Sure(t(R.string.stop), t(R.string.what_has_been_made_so), t(R.string.stop_create), true, { stop = false }) { j.stop = true }
    LaunchedEffect(j.done) { if (j.done) l.look() }
    Page(j.title, back, if (j.big) t(R.string.creating_the_container) else null) { p -> Column(p) {
        Surface(Modifier.fillMaxWidth(), RoundedCornerShape(36.dp), if (bad) s.errorContainer else s.primaryContainer) { Column(Modifier.padding(24.dp).fillMaxWidth(), Arrangement.spacedBy(20.dp)) {
            if (j.running) Row(verticalAlignment = Alignment.CenterVertically) { Ring(j.whole, 112.dp); Spacer(Modifier.width(24.dp)); Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) { Text(if (j.waiting) t(R.string.waiting_for_the_network) else jobLeft(j) ?: jobLine(j), style = MaterialTheme.typography.headlineSmallEmphasized); if (j.speed > 0) Text("${Meter.size(j.speed)}/s", style = MaterialTheme.typography.bodyLarge) } }
            else Head(if (j.done) t(R.string.ready) else if (j.error == "stopped") t(R.string.stopped) else t(R.string.could_not_be_created), if (j.error == "stopped") "" else j.error ?: t(R.string.can_be_started_now), { if (bad) Sign(R.drawable.ic_error, modifier = Modifier.size(48.dp)) else Face(j.kind, true) })
            if (j.running) StepList(j.steps, j.step) { if (it == j.step) j.detail.ifEmpty { null } else null }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { val d = j.device?.let { l.device(it) }
                if (j.running) FilledTonalButton({ stop = true }, modifier = Modifier.weight(1f).heightIn(h), enabled = !j.stop, shapes = ButtonDefaults.shapesFor(h)) { Sign(R.drawable.ic_close); Spacer(Modifier.width(8.dp)); Text(if (j.stop) t(R.string.stopping) else t(R.string.stop_2)) }
                else if (j.done && d != null) { Button({ power.start(d.id) }, modifier = Modifier.weight(1f).heightIn(h), shapes = ButtonDefaults.shapesFor(h)) { Sign(R.drawable.ic_play_arrow); Spacer(Modifier.width(8.dp)); Text(t(R.string.start)) }; FilledTonalButton({ open("device/${d.id}") }, modifier = Modifier.heightIn(h), shapes = ButtonDefaults.shapesFor(h)) { Text(t(R.string.open)) } }
                else { j.again?.takeIf { bad }?.let { a -> Button({ Installer.jobs.remove(j); val n = a(); open("job/${n.number}") }, modifier = Modifier.weight(1f).heightIn(h), shapes = ButtonDefaults.shapesFor(h)) { Sign(R.drawable.ic_refresh); Spacer(Modifier.width(8.dp)); Text(t(R.string.try_again)) } }; FilledTonalButton({ Installer.jobs.remove(j); back() }, modifier = Modifier.heightIn(h), shapes = ButtonDefaults.shapesFor(h)) { Text(t(R.string.close)) } } }
        } }
        if (j.running && j.big) Notice(R.drawable.ic_info, t(R.string.goes_on_with_the_screen))
        if (j.log.isNotEmpty()) Group(t(R.string.log)) { for (x in j.log.takeLast(20)) info(null, x, "") }
    } } }
