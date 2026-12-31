package moe.n4tsu.ash.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import moe.n4tsu.ash.*
import moe.n4tsu.ash.R
import droidmony.*
import kotlinx.coroutines.*

@Composable fun PackagesPage(back: () -> Unit, createFrom: (String) -> Unit) {
    val c = LocalContext.current; val l = LocalLive.current; val scope = rememberCoroutineScope()
    var appConf by remember { mutableStateOf(Store.app(c)) }
    var round by remember { mutableIntStateOf(0) }
    var scanning by remember { mutableStateOf(true) }
    var scan by remember { mutableStateOf(FirmwareStore.ScanResult(emptyList(), emptyList())) }
    var dropPkg by remember { mutableStateOf<FirmwareStore.LocalZip?>(null) }
    var dropPart by remember { mutableStateOf<FirmwareStore.PartialZip?>(null) }

    LaunchedEffect(round) {
        scanning = true
        scan = withContext(Dispatchers.IO) { FirmwareStore.scan(c) }
        scanning = false
    }
    val addFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { u ->
        if (u != null) { FirmwareStore.rememberFolder(c, u); round++ }
    }
    dropPkg?.let { pkg ->
        Sure(t(R.string.delete_files, pkg.name), "${pkg.location} · ${Meter.size(pkg.size)}", t(R.string.delete_device), true, { dropPkg = null }) {
            scope.launch { withContext(Dispatchers.IO) { FirmwareStore.deletePackage(c, pkg) }; l.look(); round++ }
        }
    }
    dropPart?.let { pt ->
        Sure(t(R.string.delete_files, pt.fileName), "${Meter.size(pt.downloaded)} / ${Meter.size(pt.total)}", t(R.string.delete_device), true, { dropPart = null }) {
            scope.launch { withContext(Dispatchers.IO) { FirmwareStore.deletePartial(c, pt) }; l.look(); round++ }
        }
    }

    val busy = Installer.jobs.any { it.running }
    val totalBytes = scan.packages.sumOf { it.size } + scan.partials.sumOf { it.downloaded }
    Page(
        t(R.string.local_firmware_packages),
        back,
        actions = {
            IconButton({ addFolder.launch(null) }, shapes = IconButtonDefaults.shapes()) { Sign(R.drawable.ic_folder, t(R.string.add_firmware_folder)) }
            IconButton({ round++ }, enabled = !scanning, shapes = IconButtonDefaults.shapes()) { Sign(R.drawable.ic_refresh, t(R.string.refresh)) }
        }
    ) { p -> Column(p) {
        Surface(Modifier.fillMaxWidth(), RoundedCornerShape(36.dp), MaterialTheme.colorScheme.primaryContainer) {
            Box(Modifier.padding(24.dp)) {
                Head(
                    Meter.size(totalBytes),
                    t(R.string.firmware_cache_folder_note, FirmwareStore.PUBLIC_DIR),
                    { Art(R.drawable.ic_storage, 64.dp) }
                )
            }
        }
        Group {
            switch(R.drawable.ic_save, t(R.string.keep_firmware_zip), t(R.string.keep_firmware_zip_note), appConf.on(Settings.KEEP_ZIP)) {
                Store.app(c, Settings.KEEP_ZIP, if (it) "1" else "0"); appConf = Store.app(c)
            }
            tap(R.drawable.ic_folder, t(R.string.add_firmware_folder), t(R.string.add_firmware_folder_note)) { addFolder.launch(null) }
        }
        if (scanning) {
            Box(Modifier.fillMaxWidth().padding(36.dp), Alignment.Center) { Busy(36.dp) }
        } else {
            if (scan.packages.isEmpty() && scan.partials.isEmpty()) {
                Nothing(R.drawable.ic_folder, t(R.string.no_local_firmware), t(R.string.no_local_firmware_note))
            }
            if (scan.packages.isNotEmpty()) {
                Group(t(R.string.saved_firmware_list)) {
                    for (pkg in scan.packages) {
                        val model = pkg.pack.offer?.name ?: pkg.pack.model.substringBefore(';').ifEmpty { "HarmonyOS" }
                        val ver = pkg.pack.offerVersion
                        tap(
                            outline(pkg.pack.offer?.kind ?: "phone"),
                            "$model ($ver)",
                            "${Meter.size(pkg.size)} · ${pkg.location}\n${pkg.name}",
                            end = if (pkg.deletable) ({
                                IconButton({ dropPkg = pkg }, enabled = !busy, shapes = IconButtonDefaults.shapes()) { Sign(R.drawable.ic_delete, t(R.string.delete_device)) }
                            }) else null
                        ) { createFrom(pkg.key) }
                    }
                }
            }
            if (scan.partials.isNotEmpty()) {
                Group(t(R.string.incomplete_downloads)) {
                    for (pt in scan.partials) {
                        line(
                            R.drawable.ic_download,
                            pt.fileName,
                            t(R.string.resume_progress_line, Meter.size(pt.downloaded), Meter.size(pt.total))
                        )
                        tap(R.drawable.ic_delete, t(R.string.discard_partial_download), pt.fileName, enabled = !busy, danger = true) { dropPart = pt }
                    }
                }
            }
        }
    } }
}
