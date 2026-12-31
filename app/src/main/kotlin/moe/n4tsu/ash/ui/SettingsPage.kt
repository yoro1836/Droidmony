package moe.n4tsu.ash.ui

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
import droidmony.Settings
import kotlinx.coroutines.*

/** The second tab: what belongs to Droidmony and not to one container. */
@Composable fun SettingsPage(open: (String) -> Unit) { val c = LocalContext.current; val l = LocalLive.current; var s by remember { mutableStateOf(Store.app(c)) }; val home = androidx.activity.compose.LocalActivity.current as? Home; val g = rememberLeave(); val v = remember { c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: "" }
    val sizes by produceState(emptyMap<String, Long>(), l.devices.map { it.id }) { val m = LinkedHashMap<String, Long>(); for (d in l.devices) { m[d.id] = withContext(Dispatchers.IO) { Installer.size(c, Store.folder(c, d.id)) }; value = LinkedHashMap(m) } }
    val own = remember { Limits.maker(c) }; val yes = allowed(true); val no = allowed(false)
    val shizukuVer = ShizukuBridge.version
    var shizukuStatus by remember { mutableStateOf(ShizukuBridge.peekStatus(c)) }
    LaunchedEffect(shizukuVer) {
        while (true) {
            shizukuStatus = withContext(Dispatchers.IO) { ShizukuBridge.status(c) }
            delay(1000)
        }
    }
    val shizukuText = when (shizukuStatus) {
        ShizukuBridge.Status.READY -> yes
        ShizukuBridge.Status.NEEDS_PERMISSION -> no
        ShizukuBridge.Status.NOT_RUNNING -> l.t(R.string.shizuku_not_running)
        ShizukuBridge.Status.NOT_INSTALLED -> l.t(R.string.shizuku_not_installed)
    }
    Page(t(R.string.settings), null, large = true) { p -> Column(p) {
        Surface(Modifier.fillMaxWidth(), RoundedCornerShape(36.dp), MaterialTheme.colorScheme.primaryContainer) { Box(Modifier.padding(24.dp)) { Head("Droidmony", t(R.string.version_settings, v), { Logo(64.dp) }) } }
        val scope = rememberCoroutineScope(); val new = l.updates.firstOrNull(); Group(t(R.string.update_droidmony)) {
            tap(R.drawable.ic_download, if (new != null) l.t(R.string.droidmony_is_available, new.version) else l.t(R.string.check_for_updates), if (new != null) l.t(R.string.see_what_is_new) else when (l.asked) { Live.Asked.NOT -> null; Live.Asked.BUSY -> l.t(R.string.asking_github); Live.Asked.DONE -> l.t(R.string.this_is_the_newest_version); Live.Asked.FAILED -> l.t(R.string.github_could_not_be_reached) }, enabled = l.asked != Live.Asked.BUSY, end = if (l.asked == Live.Asked.BUSY) ({ Busy() }) else null) { if (new != null) l.news = true else scope.launch { l.check(true) } }
            switch(R.drawable.ic_refresh, l.t(R.string.check_when_the_app_starts), null, s.on(Settings.CHECK)) { Store.app(c, Settings.CHECK, if (it) "1" else "0"); s = Store.app(c) } }
        Group(t(R.string.start)) { switch(R.drawable.ic_play_arrow, t(R.string.start_the_last_container_with), null, s.on(Settings.AUTOSTART)) { Store.app(c, Settings.AUTOSTART, if (it) "1" else "0"); s = Store.app(c) } }
        Group(t(R.string.menu_over_harmonyos), t(R.string.if_three_fingers_already_do_settings)) {
            choice(R.drawable.ic_menu, t(R.string.open_it_with), listOf("swipe" to l.t(R.string.n_3_fingers), "button" to l.t(R.string.button), "both" to l.t(R.string.both)), s[Settings.MENU]) { Store.app(c, Settings.MENU, it); s = Store.app(c) } }
        Group { switch(R.drawable.ic_picture_in_picture, l.t(R.string.picture_in_picture), null, s.on(Settings.PIP)) { Store.app(c, Settings.PIP, if (it) "1" else "0"); s = Store.app(c) } }
        Group(t(R.string.storage)) { for (d in l.devices) info(outline(d.kind), d.name, sizes[d.id]?.let { Meter.size(it) } ?: "…"); info(R.drawable.ic_storage, l.t(R.string.free_in_android), Meter.size(l.free)); page(R.drawable.ic_folder, l.t(R.string.local_firmware_packages), l.t(R.string.local_firmware_packages_note)) { open("packages") } }
        Group(t(R.string.androids_permissions), t(R.string.location_is_only_for_the)) {
            tap(R.drawable.ic_battery_full, l.t(R.string.battery_limit), if (g.battery) l.t(R.string.no_limit) else l.t(R.string.limited_harmonyos_can_stop_with)) { Limits.openBattery(c) }
            if (own != null) maker(l) { Limits.openMaker(c) }
            tap(R.drawable.ic_account_tree, l.t(R.string.limit_on_processes), if (g.processes) l.t(R.string.no_limit) else l.t(R.string.limited_harmonyos_can_end_halfway)) { open("processes") }
            tap(R.drawable.ic_notifications, l.t(R.string.notifications), if (g.note) yes else no) { if (g.note) Limits.details(c) else askNotes(home) }; tap(R.drawable.ic_camera, l.t(R.string.camera_and_microphone), if (g.media) yes else no) { if (g.media) Limits.details(c) else askMedia(home) }
            tap(R.drawable.ic_wifi, l.t(R.string.name_of_the_wi_fi), if (g.wifi) yes else no) { if (g.wifi) Limits.details(c) else askWifi(home) }
            tap(R.drawable.ic_bolt, l.t(R.string.shizuku), shizukuText) {
                when (shizukuStatus) {
                    ShizukuBridge.Status.NEEDS_PERMISSION -> ShizukuBridge.requestPermission()
                    else -> ShizukuBridge.openShizuku(c)
                }
            }
            tap(R.drawable.ic_settings, l.t(R.string.all_in_androids_settings)) { Limits.details(c) } }
        Group(t(R.string.about_droidmony), t(R.string.runs_harmonyos_own_programs_as)) {
            if (!Release.official(c.packageName)) tap(R.drawable.ic_info, l.t(R.string.unofficial_package), "${c.packageName} · ${Release.SOURCE.removePrefix("https://")}") { web(c, Release.SOURCE) }
            tap(R.drawable.ic_open_in_new, l.t(R.string.source_code), Release.SOURCE.removePrefix("https://")) { web(c, Release.SOURCE) }
            tap(R.drawable.ic_license, l.t(R.string.licenses), "AGPL-3.0") { open("licenses") }
            tap(R.drawable.ic_restart_alt, l.t(R.string.go_through_the_setup_again)) { open("setup") } }
    } } }
