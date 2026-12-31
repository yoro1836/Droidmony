package moe.n4tsu.ash.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import java.io.File
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import moe.n4tsu.ash.*
import moe.n4tsu.ash.R
import droidmony.*
import kotlinx.coroutines.*

@Composable fun AppsPage(d: Device, back: () -> Unit, more: () -> Unit) { val l = LocalLive.current; val c = LocalContext.current; val scope = rememberCoroutineScope(); val up = l.answers(d.id); var apps by remember { mutableStateOf<List<Installer.App>?>(null) }; var wrong by remember { mutableStateOf("") }; var again by remember { mutableIntStateOf(0) }; var find by remember { mutableStateOf("") }; var all by remember { mutableStateOf(false) }
    val done = Installer.jobs.count { it.device == d.id && it.done }; var say by remember { mutableStateOf<String?>(null) }; var gone by remember { mutableStateOf<String?>(null) }; val bar = remember { SnackbarHostState() }
    var inspecting by remember { mutableStateOf(false) }; var pendingUris by remember { mutableStateOf<Pair<List<Uri>, List<Installer.CheckedPkg>>?>(null) }
    val inside = remember { Inside.here(c) }; var lanOpen by remember { mutableStateOf(false) }; var pendingFiles by remember { mutableStateOf<Pair<List<File>, List<Installer.CheckedPkg>>?>(null) }
    LaunchedEffect(up, again, done) { if (up) { val r = withContext(Dispatchers.IO) { Installer.apps(c, d.id) }; apps = r.first; wrong = r.second } else apps = null }; LaunchedEffect(say) { say?.let { bar.showSnackbar(it); say = null } }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) { inspecting = true; scope.launch { val checked = withContext(Dispatchers.IO) { Installer.inspectUris(c, uris) }; inspecting = false; pendingUris = uris to checked } }
    }
    val pickCa = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) scope.launch { say = try { val dn = withContext(Dispatchers.IO) { Installer.importCa(c, uri) }; l.t(R.string.ca_imported_restart, dn.take(80)) } catch (e: Exception) { e.message ?: "$e" } } }
    gone?.let { b -> Sure(t(R.string.uninstall), b, t(R.string.uninstall_apps), true, { gone = null }) { scope.launch { say = withContext(Dispatchers.IO) { Installer.uninstall(c, d.id, b) }.lines().lastOrNull(); again++ } } }
    if (inspecting) AlertDialog({ }, { }, title = { Text(t(R.string.inspecting_packages)) }, text = { Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) { Busy(36.dp) } })
    pendingUris?.let { (uris, pkgs) ->
        val resign = !d.conf.on(Settings.KEEP_SIG)
        InstallConfirmDialog(pkgs, resign, { pendingUris = null }) { grantAcls ->
            val okUris = uris.zip(pkgs).filter { it.second.ok }.map { it.first }
            pendingUris = null
            if (okUris.isNotEmpty()) Installer.hap(c, d.id, okUris, l.say, resign = resign, grantAcls = grantAcls)
        }
    }
    pendingFiles?.let { (files, pkgs) ->
        val resign = !d.conf.on(Settings.KEEP_SIG)
        InstallConfirmDialog(pkgs, resign, { files.forEach { it.delete() }; pendingFiles = null }) { grantAcls ->
            val okFiles = files.zip(pkgs).filter { it.second.ok }.map { it.first }
            val badFiles = files.zip(pkgs).filterNot { it.second.ok }.map { it.first }
            badFiles.forEach { it.delete() }; pendingFiles = null
            if (okFiles.isNotEmpty()) Installer.hapFiles(c, d.id, okFiles, l.say, resign = resign, grantAcls = grantAcls, deleteAfter = true)
        }
    }
    if (lanOpen) LanDropDialog({ lanOpen = false }) { files ->
        lanOpen = false; inspecting = true
        scope.launch { val checked = withContext(Dispatchers.IO) { Installer.inspectFiles(c, files) }; inspecting = false; pendingFiles = files to checked }
    }
    Page(t(R.string.apps), back, d.name, actions = { if (up) IconButton({ apps = null; again++ }, shapes = IconButtonDefaults.shapes()) { Sign(R.drawable.ic_refresh, t(R.string.refresh)) } }, bottom = { SnackbarHost(bar, Modifier.navigationBarsPadding()) },
        fab = { if (up) ExtendedFloatingActionButton({ Text(t(R.string.install_hap_apps)) }, { Sign(R.drawable.ic_upload_file, t(R.string.install_hap_apps)) }, { pick.launch(arrayOf("*/*")) }) }) { p -> Column(p) {
        for (j in Installer.jobs.filter { it.device == d.id }) key(System.identityHashCode(j)) { JobCard(j) }
        Group {
            if (up && inside) tap(R.drawable.ic_apps, t(R.string.droidmony_in_harmonyos), t(if (Inside.installed(c, d.id)) R.string.droidmony_in_harmonyos_there else R.string.droidmony_in_harmonyos_note)) { if (Inside.installed(c, d.id)) scope.launch { val r = withContext(Dispatchers.IO) { Installer.open(c, d.id, Inside.BUNDLE) }; if ("successfully" in r) l.show(d.id) else say = r.take(200) } else if (Installer.jobs.none { it.device == d.id && it.running }) Inside.install(c, d.id, l.say) }
            tap(R.drawable.ic_download, t(R.string.preload_apps), d.conf[Settings.APPS].let { if (it.isEmpty()) t(R.string.preload_apps_note) else t(R.string.preload_waiting, "${it.split(',').size}") }, onClick = more)
            if (up) tap(R.drawable.ic_lan, t(R.string.send_from_browser), t(R.string.send_from_browser_note)) { lanOpen = true }
            switch(R.drawable.ic_key, t(R.string.keep_original_signature), t(R.string.keep_original_signature_note), d.conf.on(Settings.KEEP_SIG)) { l.set(d.id, Settings.KEEP_SIG, if (it) "1" else "0") }
            tap(R.drawable.ic_lock, t(R.string.import_trusted_ca), t(R.string.import_trusted_ca_note)) { pickCa.launch(arrayOf("*/*")) }
        }
        val a = apps
        if (!up) Nothing(R.drawable.ic_apps, t(R.string.harmonyos_is_not_running), t(R.string.its_own_bundle_manager_installs)) { val power = rememberPower(); Button({ power.start(d.id) }, shapes = ButtonDefaults.shapes()) { Text(t(R.string.start)) } }
        else if (a == null) Box(Modifier.fillMaxWidth().padding(48.dp), Alignment.Center) { Busy(36.dp) } else if (a.isEmpty()) Nothing(R.drawable.ic_error, t(R.string.no_list), wrong)
        else { OutlinedTextField(find, { find = it }, Modifier.fillMaxWidth(), placeholder = { Text(t(R.string.search)) }, leadingIcon = { Sign(R.drawable.ic_search) }, singleLine = true, shape = MaterialTheme.shapes.extraLarge)
            Choice(listOf(false to t(R.string.added), true to t(R.string.all)), all) { all = it }
            val s = a.filter { (all || !Installer.system(it.bundle)) && it.bundle.contains(find.trim(), true) }
            if (s.isEmpty()) Text(t(R.string.none), Modifier.padding(8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Group { for (x in s) row { sh -> SegmentedListItem({ scope.launch { val r = withContext(Dispatchers.IO) { Installer.open(c, d.id, x.bundle) }; if ("successfully" in r) l.show(d.id) else say = r.take(200) } }, sh, colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceBright), leadingContent = { Sign(R.drawable.ic_apps) }, trailingContent = { IconButton({ gone = x.bundle }, shapes = IconButtonDefaults.shapes()) { Sign(R.drawable.ic_delete, t(R.string.uninstall_apps)) } }) { Text(x.bundle) } } } }
        Text(t(R.string.packages_without_a_signature_work), Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant); Spacer(Modifier.height(72.dp))
    } } }

@Composable fun InstallConfirmDialog(pkgs: List<Installer.CheckedPkg>, resign: Boolean, close: () -> Unit, confirm: (Boolean) -> Unit) {
    val valid = pkgs.filter { it.ok }
    val maySign = valid.any { it.anyUnsigned } || (resign && valid.isNotEmpty())
    val perms = valid.flatMap { it.permissions }.distinct()
    var showPerms by remember { mutableStateOf(false) }
    var grantAcls by remember { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = close,
        confirmButton = { Button({ confirm(grantAcls) }, enabled = valid.isNotEmpty(), shapes = ButtonDefaults.shapes()) { Text(t(R.string.install_hap_apps)) } },
        dismissButton = { TextButton(close, shapes = ButtonDefaults.shapes()) { Text(t(R.string.cancel)) } },
        title = { Text(t(R.string.install_hap_apps)) },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 440.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                Group {
                    for (p in pkgs) {
                        if (p.ok) {
                            val sig = if (p.signed) t(R.string.package_signed) else t(R.string.package_unsigned)
                            line(R.drawable.ic_apps, p.name, "${p.bundle}\n${Meter.size(p.size)} · $sig")
                        } else {
                            line(R.drawable.ic_error, p.name, p.error ?: "")
                        }
                    }
                }
                if (valid.isNotEmpty()) {
                    Group {
                        if (perms.isEmpty()) line(R.drawable.ic_lock, t(R.string.no_permissions_requested), null)
                        else tap(R.drawable.ic_lock, t(R.string.declared_permissions, "${perms.size}"), if (showPerms) perms.joinToString("\n") else null) { showPerms = !showPerms }
                        if (maySign && perms.isNotEmpty()) {
                            switch(R.drawable.ic_key, t(R.string.grant_acl_permissions), t(R.string.grant_acl_permissions_note), grantAcls) { grantAcls = it }
                        }
                    }
                }
            }
        }
    )
}

@Composable private fun LanDropDialog(close: () -> Unit, onProceed: (List<File>) -> Unit) {
    val c = LocalContext.current; val view = LocalView.current
    val drop = remember { LanDrop(c) }
    val ips = remember { LanDrop.ipv4Candidates() }
    var selectedIp by remember { mutableIntStateOf(0) }
    var copiedNotice by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    DisposableEffect(Unit) {
        val was = view.keepScreenOn; view.keepScreenOn = true
        onDispose { view.keepScreenOn = was; drop.close() }
    }
    LaunchedEffect(drop.open) { if (!drop.open) close() }
    LaunchedEffect(Unit) { while (true) { delay(1000); now = System.currentTimeMillis() } }
    val host = ips.getOrNull(selectedIp)?.ip ?: "127.0.0.1"
    val url = "http://$host:${drop.port}/?token=${drop.token}"
    val secLeft = maxOf(0L, (drop.expiresAt - now) / 1000)
    val leftStr = "%d:%02d".format(secLeft / 60, secLeft % 60)
    AlertDialog(
        onDismissRequest = { drop.files.forEach { it.file.delete() }; close() },
        confirmButton = {
            Button({ onProceed(drop.files.map { it.file }) }, enabled = drop.files.isNotEmpty() && drop.activeFile == null, shapes = ButtonDefaults.shapes()) {
                Text(t(R.string.install_hap_apps))
            }
        },
        dismissButton = { TextButton({ drop.files.forEach { it.file.delete() }; close() }, shapes = ButtonDefaults.shapes()) { Text(t(R.string.cancel)) } },
        title = { Text(t(R.string.send_from_browser)) },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 440.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                if (ips.isEmpty()) Notice(R.drawable.ic_warning, t(R.string.no_lan_address))
                else if (ips.size > 1) Choice(ips.mapIndexed { idx, cand -> idx to "${cand.iface} (${cand.ip})" }, selectedIp) { selectedIp = it; copiedNotice = false }
                Group {
                    tap(R.drawable.ic_content_copy, t(R.string.open_address_in_browser), url) {
                        c.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Droidmony LAN", url))
                        copiedNotice = true
                    }
                    info(R.drawable.ic_schedule, t(R.string.lan_closes_in, leftStr), "")
                }
                if (copiedNotice) Notice(R.drawable.ic_check_circle, t(R.string.lan_url_copied))
                drop.activeFile?.let { active ->
                    Text(t(R.string.uploading_package, active), style = MaterialTheme.typography.bodyMedium)
                    LinearProgressIndicator({ drop.activeProgress }, Modifier.fillMaxWidth())
                }
                if (drop.files.isNotEmpty()) {
                    Group(t(R.string.received_packages, "${drop.files.size}")) {
                        for (r in drop.files) info(R.drawable.ic_upload_file, r.name, Meter.size(r.size))
                    }
                }
            }
        }
    )
}
