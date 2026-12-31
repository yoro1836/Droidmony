package moe.n4tsu.ash.ui

import android.net.ConnectivityManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import moe.n4tsu.ash.*
import moe.n4tsu.ash.R
import droidmony.*
import kotlinx.coroutines.*

/** The apps of other makers that HUAWEI's devices come with, to be chosen and installed: out of HUAWEI's packages, of which only the parts for the chosen apps are fetched. */
@Composable fun PreloadPage(d: Device, back: () -> Unit) { val l = LocalLive.current; val c = LocalContext.current; val scope = rememberCoroutineScope(); val up = l.answers(d.id); val bar = remember { SnackbarHostState() }
    val job = Installer.jobs.firstOrNull { it.apps && it.device == d.id }; var list by remember { mutableStateOf(Updates.preload(c)) }; val all = remember(list) { list.of(Installer.type(d), d.conf[Fleet.VERSION]) }
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { try { Updates.askPreload(c) } catch (e: java.io.IOException) { android.util.Log.w("msh", "preload", e); null } }?.let { list = it } }
    var there by remember { mutableStateOf<Map<String, Pair<Long, String>>?>(null) }; var want by remember { mutableStateOf(d.conf[droidmony.Settings.APPS].split(',').toSet()) }; var zips by remember { mutableStateOf(mapOf<String, Uri>()) }; var mobile by remember { mutableStateOf(false) }
    LaunchedEffect(up, job?.step, job?.running) { there = if (up) withContext(Dispatchers.IO) { Installer.versions(c, d.id) } else null }
    val left = all.filter { a -> there?.get(a.bundle).let { it == null || it.first < a.code } } // not there, or there in an older version
    val chosen = left.filter { it.bundle in want }; val fetch = chosen.filter { it.pack.url !in zips }.sumOf { it.load }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> if (uris.isNotEmpty()) scope.launch {
        val found = withContext(Dispatchers.IO) { uris.mapNotNull { u -> val n = try { c.contentResolver.openFileDescriptor(u, "r")?.use { it.statSize } } catch (e: Exception) { null }; list.packs.firstOrNull { it.size == n }?.let { it.url to u } } }
        zips = zips + found; if (found.size < uris.size) bar.showSnackbar(l.t(R.string.preload_zip_unknown)) } }
    fun go() { Installer.addPreload(c, d.id, chosen, zips, l.say); want = emptySet() }
    if (mobile) Sure(t(R.string.download_over_mobile_data), t(R.string.about_will_be_used_wi, Meter.size(fetch)), t(R.string.download), close = { mobile = false }) { go() }
    Page(t(R.string.preload_apps), back, d.name, bottom = { SnackbarHost(bar, Modifier.navigationBarsPadding()) }, fab = { if (up && chosen.isNotEmpty() && job?.running != true) ExtendedFloatingActionButton({ Text(t(R.string.preload_add, "${chosen.size}", Meter.size(if (fetch > 0) fetch else chosen.sumOf { it.size }))) }, { Sign(R.drawable.ic_download) },
        { if (fetch > 0 && c.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered) mobile = true else go() }) }) { p -> Column(p) {
        if (job != null) { JobCard(job); if (job.running) FilledTonalButton({ job.stop = true }, modifier = Modifier.fillMaxWidth(), enabled = !job.stop, shapes = ButtonDefaults.shapes()) { Text(t(if (job.stop) R.string.stopping else R.string.stop_2)) } else if (job.error != null) job.again?.let { a -> FilledTonalButton({ Installer.jobs.remove(job); a() }, modifier = Modifier.fillMaxWidth(), enabled = up, shapes = ButtonDefaults.shapes()) { Text(t(R.string.try_again)) } } }
        if (!up) Nothing(R.drawable.ic_apps, t(R.string.harmonyos_is_not_running), t(R.string.its_own_bundle_manager_installs)) { val power = rememberPower(); Button({ power.start(d.id) }, shapes = ButtonDefaults.shapes()) { Text(t(R.string.start)) } }
        else if (there == null) Box(Modifier.fillMaxWidth().padding(48.dp), Alignment.Center) { Busy(36.dp) }
        else if (job?.running != true) {
            Group(note = t(R.string.preload_about) + "\n" + t(R.string.preload_made, java.text.DateFormat.getDateInstance().format(java.util.Date(list.made * 1000)))) { tap(R.drawable.ic_upload_file, t(R.string.preload_zip), if (zips.isEmpty()) t(R.string.preload_zip_note) else t(R.string.preload_zip_used, "${all.count { it.pack.url in zips }}")) { pick.launch(arrayOf("*/*")) }
                every(t(R.string.all), left, want) { want = it } }
            Group { for (a in left) tick(a.name, (there?.get(a.bundle)?.let { if (it.second == a.version) "${it.second} (${it.first}) → ${a.version} (${a.code})" else "${it.second} → ${a.version}" } ?: a.version) + " · " + Meter.size(if (a.pack.url in zips) a.size else a.load), a.bundle in want) { want = if (it) want + a.bundle else want - a.bundle } }
            Group(t(R.string.preload_there)) { for (a in all - left.toSet()) line(R.drawable.ic_check_circle, a.name, there?.get(a.bundle)?.second?.ifEmpty { null } ?: a.version) } }
        Spacer(Modifier.height(72.dp))
    } } }

/** One tick for all of these. */
fun Rows.every(title: String, all: List<Preload.App>, want: Set<String>, set: (Set<String>) -> Unit) { if (all.isNotEmpty()) tick(title, "${all.size} · ${Meter.size(all.sumOf { it.load })}", all.all { it.bundle in want }) { set(if (it) all.map { a -> a.bundle }.toSet() else emptySet()) } }
fun Rows.tick(title: String, below: String, on: Boolean, set: (Boolean) -> Unit) = row { s ->
    SegmentedListItem(on, set, s.copy(selectedShape = s.shape), colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceBright, selectedContainerColor = MaterialTheme.colorScheme.surfaceBright, selectedContentColor = MaterialTheme.colorScheme.onSurface, selectedSupportingContentColor = MaterialTheme.colorScheme.onSurfaceVariant),
        leadingContent = { Checkbox(on, null) }, supportingContent = { Text(below) }) { Text(title) } }
