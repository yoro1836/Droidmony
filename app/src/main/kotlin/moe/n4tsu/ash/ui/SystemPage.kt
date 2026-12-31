package moe.n4tsu.ash.ui

import android.Manifest
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.dp
import moe.n4tsu.ash.*
import moe.n4tsu.ash.R
import droidmony.*
import droidmony.State
import kotlinx.coroutines.*
import java.io.File

@Composable fun SystemPage(d: Device, back: () -> Unit, open: (String) -> Unit) { val l = LocalLive.current; val c = LocalContext.current; val home = androidx.activity.compose.LocalActivity.current as? Home; val power = rememberPower(); val base = remember(d.id) { Store.folder(c, d.id) }; val set = { k: String, v: String -> l.set(d.id, k, v) }; val s = d.conf; fun yes(k: String) = { v: Boolean -> set(k, if (v) "1" else "0") }
    val original = remember(d.id, s["device.model"]) { Store.firmware(base, s) }; val dev = File(base, "root/.fake/proc/dsmm/developer"); var developer by remember(d.id) { mutableStateOf("=true" in Store.read(dev)) }; var ask by remember { mutableStateOf<String?>(null) }; var zones by remember { mutableStateOf(false) }
    if (ask == "serial") Sure(t(R.string.new_serial_number), t(R.string.harmonyos_makes_its_device_number), t(R.string.make_a_new_one), true, { ask = null }) { set(Identity.SERIAL, Identity.serial()) }
    if (ask == "imei") Sure(t(R.string.new_imei), t(R.string.both_imei_are_replaced), t(R.string.make_a_new_one), true, { ask = null }) { set(Identity.IMEI, Identity.serial()) }
    if (zones) Zones(s[Settings.ZONE], { zones = false }) { zones = false; set(Settings.ZONE, it) }
    Page(t(R.string.system_device), back, d.name) { p -> Column(p) {
        if (l.on(d.id)) Surface(Modifier.fillMaxWidth(), MaterialTheme.shapes.large, MaterialTheme.colorScheme.secondaryContainer) { Row(Modifier.padding(16.dp, 12.dp), Arrangement.spacedBy(12.dp)) { Sign(R.drawable.ic_info); Text(t(R.string.harmonyos_is_running_identity_display), style = MaterialTheme.typography.bodyMedium) } }
        Group(t(R.string.identity), t(R.string.empty_as_in_the_firmware)) {
            for (f in Identity.fields) if (f.key != Identity.SERIAL) edit(when (f.key) { "device.name" -> R.drawable.ic_sell; "device.model" -> R.drawable.ic_phone_android; "device.hardware" -> R.drawable.ic_memory; else -> R.drawable.ic_badge }, l.t(f.text), s[f.key], Identity.original(original, f.key), check = { if (Identity.wrong(f.key, it.trim())) l.t(R.string.not_possible_here) else null }) { set(f.key, it) }
            val f = Identity.field(Identity.SERIAL)!!; edit(R.drawable.ic_key, l.t(f.text), s[f.key], "", check = { if (it.isBlank() || Identity.wrong(f.key, it.trim())) l.t(R.string.n_6_to_32_capitals_and) else null }) { set(f.key, it) }
            tap(R.drawable.ic_refresh, t(R.string.make_a_new_serial_number)) { ask = "serial" }
            if (!d.lies) { line(R.drawable.ic_signal_cellular_alt, "IMEI", "${Identity.imei(s, 0)}\n${Identity.imei(s, 1)}"); tap(R.drawable.ic_refresh, t(R.string.make_new_imei)) { ask = "imei" } } }
        Group(t(R.string.display)) {
            if (d.lies) {
                val (shortPx, ppi) = remember {
                    val dm = c.resources.displayMetrics
                    val b = c.getSystemService(android.view.WindowManager::class.java).maximumWindowMetrics.bounds
                    minOf(b.width(), b.height()) to Panel.physicalPpi(dm.xdpi, dm.ydpi, dm.densityDpi)
                }
                val sizes = Panel.pcSizes(shortPx, ppi)
                choice(outline(d.kind), t(R.string.size_of_the_desktop), listOf(sizes[0] to l.t(R.string.large_text), sizes[1] to l.t(R.string.usual), sizes[2] to l.t(R.string.wide), sizes[3] to l.t(R.string.widest)), Panel.pcChoice(shortPx, ppi, s[Settings.SIZE])) { set(Settings.SIZE, it) }
                switch(R.drawable.ic_fullscreen, t(R.string.full_screen), t(R.string.also_beside_the_camera), s.on(Settings.FULL), set = yes(Settings.FULL)) }
            else choice(R.drawable.ic_phone_android, t(R.string.camera_cutout), listOf("auto" to l.t(R.string.cutout_auto), "center" to l.t(R.string.cutout_center), "none" to l.t(R.string.cutout_none)), s[Settings.CUTOUT]) { set(Settings.CUTOUT, it) }
            choice(R.drawable.ic_layers, t(R.string.glass), listOf("0" to l.t(R.string.full), "1" to l.t(R.string.less), "2" to l.t(R.string.least), "firmware" to l.t(R.string.as_the_model)), s[Settings.GLASS]) { set(Settings.GLASS, it) }
            if (android.os.Build.VERSION.SDK_INT >= 34) switch(R.drawable.ic_contrast, "HDR", t(R.string.bright_parts_of_photos_and), s.on(Settings.HDR), set = yes(Settings.HDR))
            switch(R.drawable.ic_visibility, t(R.string.keep_the_screen_on), null, s.on(Settings.AWAKE), set = yes(Settings.AWAKE)) }
        Group(t(R.string.devices)) {
            switch(R.drawable.ic_camera, t(R.string.camera), null, s.on(Settings.CAMERA)) { set(Settings.CAMERA, if (it) "1" else "0"); if (it) home?.ask(Manifest.permission.CAMERA) }
            if (s.on(Settings.CAMERA)) { choice(R.drawable.ic_palette, t(R.string.colours), Look.all.map { it.id to l.t(it.text) }, s[Settings.LOOK]) { set(Settings.LOOK, it) }
                row { sh -> var v by remember { mutableFloatStateOf(s.number(Settings.STRENGTH, 100).toFloat()) }; SegmentedListItem(sh, colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceBright), leadingContent = { Sign(R.drawable.ic_contrast) }, supportingContent = { Slider(v, { v = it }, onValueChangeFinished = { set(Settings.STRENGTH, "${v.toInt()}") }, valueRange = 0f..100f) }, trailingContent = { Text("${v.toInt()}%") }) { Text(t(R.string.strength)) } } }
            switch(R.drawable.ic_mic, t(R.string.microphone), null, s.on(Settings.MIC)) { set(Settings.MIC, if (it) "1" else "0"); if (it) home?.ask(Manifest.permission.RECORD_AUDIO) }
            switch(R.drawable.ic_volume_up, t(R.string.volume_keys_for_harmonyos), t(R.string.its_volume_is_its_own), s.on(Settings.VOLUME), set = yes(Settings.VOLUME))
            switch(R.drawable.ic_notifications, t(R.string.notifications_on_android), t(R.string.notifications_on_android_note), s.on(Settings.NOTES)) { set(Settings.NOTES, if (it) "1" else "0"); if (it) askNotes(home) } }
        Group(t(R.string.time_system)) { tap(R.drawable.ic_schedule, t(R.string.time_zone), s[Settings.ZONE].ifEmpty { t(R.string.as_androids_system, java.util.TimeZone.getDefault().id) }) { zones = true } }
        Group(t(R.string.deeper)) {
            tap(R.drawable.ic_tune, t(R.string.parameters), "const.*, persist.* …") { open("para") }
            tap(R.drawable.ic_folder, t(R.string.system_files), t(R.string.the_original_of_a_changed)) { open("files") }
            switch(R.drawable.ic_bug_report, t(R.string.developer_mode), t(R.string.from_the_next_start), developer, enabled = !l.on(d.id)) { on -> dev.parentFile?.mkdirs(); Store.write(dev, "const.security.developermode.state=$on\n"); developer = on } }
        Group(t(R.string.recovery), t(R.string.huaweis_own_recovery_restart_factory)) { tap(R.drawable.ic_build, t(R.string.start_into_recovery), enabled = !l.on(d.id)) { power.start(d.id, true) } }
    } } }

@Composable private fun Zones(now: String, close: () -> Unit, set: (String) -> Unit) { val l = LocalLive.current; var find by remember { mutableStateOf("") }; val ids = remember { java.util.TimeZone.getAvailableIDs().filter { '/' in it && !it.startsWith("Etc/") && !it.startsWith("SystemV/") }.sorted() }; val s = ids.filter { it.replace('_', ' ').contains(find.trim(), true) }
    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(true)) { Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp)) { OutlinedTextField(find, { find = it }, Modifier.fillMaxWidth(), placeholder = { Text(t(R.string.search)) }, leadingIcon = { Sign(R.drawable.ic_search) }, singleLine = true, shape = MaterialTheme.shapes.extraLarge)
        androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().heightIn(max = 520.dp)) { item { ListItem(selected = now.isEmpty(), onClick = { set("") }, colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent)) { Text(l.t(R.string.as_androids)) } }; items(s.size, { s[it] }) { i -> ListItem(selected = s[i] == now, onClick = { set(s[i]) }, colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent)) { Text(s[i]) } } } } } }

@Composable fun ParametersPage(d: Device, back: () -> Unit) { val l = LocalLive.current; val c = LocalContext.current; val scope = rememberCoroutineScope(); val up = l.answers(d.id); val file = Store.parameters(c, d.id); var mine by remember { mutableStateOf(Params.parse(Store.read(file))) }; var all by remember { mutableStateOf<List<Pair<String, String>>?>(null) }; var find by remember { mutableStateOf("") }; var edit by remember { mutableStateOf<Pair<String, String>?>(null) }; val bar = remember { SnackbarHostState() }
    LaunchedEffect(up, mine) { all = if (up) withContext(Dispatchers.IO) { Params.parse(Store.shell(c, d.id, "param get", 20).text) } else null }
    fun put(k: String, v: String?) { mine = mine.filter { it.first != k } + if (v == null) emptyList() else listOf(k to v); Store.write(file, mine.joinToString("") { "${it.first}=${it.second}\n" }); if (v != null && up) scope.launch { val r = withContext(Dispatchers.IO) { Store.shell(c, d.id, "param set ${Store.quote(k)} ${Store.quote(v)}", 8).text }; bar.showSnackbar(if ("success" in r) l.t(R.string.set_now_and_at_each) else l.t(R.string.counts_from_the_next_start)) } }
    edit?.let { (k0, v0) -> var k by remember { mutableStateOf(k0) }; var v by remember { mutableStateOf(v0) }; val ok = Params.valid(k.trim(), v)
        AlertDialog({ edit = null }, { Button({ put(k.trim(), v.trim()); edit = null }, shapes = ButtonDefaults.shapes(), enabled = ok) { Text("OK") } }, dismissButton = { TextButton({ edit = null }, shapes = ButtonDefaults.shapes()) { Text(t(R.string.cancel)) } }, title = { Text(t(R.string.parameter)) }, text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { OutlinedTextField(k, { k = it }, label = { Text(t(R.string.name)) }, singleLine = true, readOnly = k0.isNotEmpty(), shape = MaterialTheme.shapes.large); OutlinedTextField(v, { v = it }, label = { Text(t(R.string.value)) }, shape = MaterialTheme.shapes.large) } }) }
    Page(t(R.string.parameters), back, d.name, bottom = { SnackbarHost(bar, Modifier.navigationBarsPadding()) }, fab = { ExtendedFloatingActionButton({ Text(t(R.string.add)) }, { Sign(R.drawable.ic_add, t(R.string.add)) }, { edit = "" to "" }) }) { p ->
        val colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceBright); val a = all?.filter { (k, v) -> find.isBlank() || k.contains(find.trim(), true) || v.contains(find.trim(), true) } ?: emptyList()
        androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, p.calculateTopPadding() + 8.dp, 16.dp, p.calculateBottomPadding() + 96.dp), verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            item { Text(t(R.string.changed_by_you), Modifier.padding(8.dp), MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmallEmphasized) }
            if (mine.isEmpty()) item { Text(t(R.string.none), Modifier.padding(horizontal = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(mine.size, { "m" + mine[it].first }) { i -> val (k, v) = mine[i]; SegmentedListItem({ edit = k to v }, ListItemDefaults.segmentedShapes(i, mine.size), colors = colors, supportingContent = { Text(v) }, trailingContent = { IconButton({ put(k, null) }, shapes = IconButtonDefaults.shapes()) { Sign(R.drawable.ic_restart_alt, t(R.string.back_to_the_original)) } }) { Text(k) } }
            item { Column(Modifier.padding(top = 20.dp, bottom = 8.dp), Arrangement.spacedBy(8.dp)) { Text(t(R.string.all), Modifier.padding(horizontal = 8.dp), MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmallEmphasized); if (up) OutlinedTextField(find, { find = it }, Modifier.fillMaxWidth(), placeholder = { Text(t(R.string.search)) }, leadingIcon = { Sign(R.drawable.ic_search) }, singleLine = true, shape = MaterialTheme.shapes.extraLarge) else Text(t(R.string.listed_while_harmonyos_runs), Modifier.padding(horizontal = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) } }
            if (up && all == null) item { Busy(36.dp) }
            items(a.size, { "a$it" + a[it].first }) { i -> val (k, v) = a[i]; SegmentedListItem({ edit = k to v }, ListItemDefaults.segmentedShapes(i, a.size), colors = colors, supportingContent = { Text(v.ifEmpty { "—" }) }) { Text(k) } } } } }
