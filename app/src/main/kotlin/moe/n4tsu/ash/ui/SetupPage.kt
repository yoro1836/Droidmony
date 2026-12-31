package moe.n4tsu.ash.ui

import android.Manifest
import android.content.*
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.*
import moe.n4tsu.ash.*
import moe.n4tsu.ash.R
import droidmony.*
import kotlinx.coroutines.*

/** How the phone stands to Droidmony; looked up anew all the time, because the user changes it in Android's settings and comes back. */
data class Leave(val battery: Boolean, val process: Limits.ProcessState, val developer: Boolean, val switch: String?, val note: Boolean, val media: Boolean, val wifi: Boolean) {
    val processes get() = process.disabled
}
private fun leave(c: Context): Leave { fun has(p: String) = c.checkSelfPermission(p) == android.content.pm.PackageManager.PERMISSION_GRANTED
    return Leave(Limits.battery(c), Limits.processState(c), Limits.developer(c), Limits.switchName(c), if (Build.VERSION.SDK_INT >= 33) has(Manifest.permission.POST_NOTIFICATIONS) else c.getSystemService(android.app.NotificationManager::class.java).areNotificationsEnabled(), has(Manifest.permission.CAMERA) && has(Manifest.permission.RECORD_AUDIO), has(Manifest.permission.ACCESS_FINE_LOCATION)) }
@Composable fun rememberLeave(): Leave { val c = LocalContext.current; var v by remember { mutableStateOf(leave(c)) }; LaunchedEffect(Unit) { while (true) { delay(700); v = leave(c) } }; return v }

fun askNotes(h: Home?) = if (Build.VERSION.SDK_INT >= 33) h?.ask(Manifest.permission.POST_NOTIFICATIONS) else h?.let { Limits.details(it) }
fun askMedia(h: Home?) = h?.ask(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
fun askWifi(h: Home?) = h?.ask(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
@Composable fun allowed(on: Boolean) = if (on) t(R.string.allowed) else t(R.string.not_allowed)
@Composable private fun Mark(on: Boolean) = if (on) Sign(R.drawable.ic_check_circle, null, tint = MaterialTheme.colorScheme.primary) else Sign(R.drawable.ic_expand_more, null, Modifier.turned(), MaterialTheme.colorScheme.onSurfaceVariant)

/** Droidmony's own setup, before the first container: what the phone is, the two limits that would stop HarmonyOS, and what it may use. `first`: nobody has been through it yet. */
@Composable fun SetupPage(first: Boolean, close: () -> Unit, create: (() -> Unit)?) {
    val c = LocalContext.current; val l = LocalLive.current; val home = androidx.activity.compose.LocalActivity.current as? Home; val v = rememberLeave()
    val ramGb = remember { Limits.memoryGb(c) }; val ramOk = ramGb == 0 || ramGb >= Meter.MIN_RAM_GB; val ramGood = ramGb == 0 || ramGb >= Meter.GOOD_RAM_GB
    val steps = listOf("hello", "phone", "battery", "processes", "allow", "swipe", "done"); var step by rememberSaveable { mutableIntStateOf(0) }; var tried by rememberSaveable { mutableStateOf(false) }; val at = steps[step]; var way by remember { mutableStateOf(Store.app(c)[Settings.MENU]) }; val practice = rememberPractice(at == "swipe", way) { tried = true }; val on = { if (step < steps.lastIndex) step++ }; BackHandler(step > 0) { step-- }
    val todo = at == "battery" && !v.battery || at == "processes" && !v.processes || at == "swipe" && !tried
    Box(Modifier.fillMaxSize()) { Steps(step - 1, steps.size - 1, if (first) null else close, if (step > 0) ({ step-- }) else null, if (todo) on else null, { h -> when {
        at == "hello" -> Onward(t(R.string.begin), h) { on() }
        at == "phone" -> Onward(if (ramOk) t(R.string.next) else t(R.string.not_enough_memory), h, enabled = ramOk) { on() }
        at == "battery" && todo -> Onward(t(R.string.lift_the_limit), h, R.drawable.ic_battery_full) { Limits.openBattery(c) }
        at == "processes" && todo -> ProcessButton(v, h)
        at == "swipe" -> Onward(t(R.string.next), h, enabled = tried) { on() }
        at == "done" -> if (create != null) Onward(t(R.string.create_a_container), h, R.drawable.ic_add) { create() } else Onward(t(R.string.done), h) { close() }
        else -> Onward(t(R.string.next), h) { on() } } }) { i -> when (steps[i + 1]) {
        "hello" -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.spacedBy(32.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Logo(176.dp)
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(t(R.string.welcome_to_droidmony), style = MaterialTheme.typography.headlineLargeEmphasized, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Text(t(R.string.free_and_open_source_note, Release.SOURCE.removePrefix("https://")), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center) } }
        "phone" -> { val room = Firmware.room("phone").first; val much = l.free == 0L || l.free > room; Question(R.drawable.ic_phone_android, t(R.string.requirements), t(R.string.what_it_takes_to_run)) {
            Group {
                line(R.drawable.ic_memory, l.t(R.string.chip), l.t(R.string.needs_adreno_or_mali, Limits.chip.ifEmpty { "—" })) { State(Limits.gpu) }
                line(R.drawable.ic_settings, "Android", l.t(R.string.needs_12_or_newer, Build.VERSION.RELEASE)) { State(true) }
                line(R.drawable.ic_terminal, l.t(R.string.kernel), l.t(R.string.needs_4_19_or_newer, Limits.kernel.substringBefore('-'))) { State(Limits.kernelGood) }
                line(R.drawable.ic_memory, l.t(R.string.memory), l.t(R.string.needs_6_gb_or_more, if (ramGb > 0) "$ramGb GB" else "—")) { if (ramGood) State(true) else if (ramOk) Sign(R.drawable.ic_warning, null, tint = MaterialTheme.colorScheme.tertiary) else State(false) }
                line(R.drawable.ic_storage, l.t(R.string.free_space), l.t(R.string.needs, Meter.size(l.free), Meter.size(room))) { State(much) }
            }
            if (!Limits.gpu) Notice(R.drawable.ic_error, t(R.string.only_adreno_and_mali_are_supported), true)
            if (!Limits.kernelGood) Notice(R.drawable.ic_error, t(R.string.linux_4_19_or_newer), true)
            if (!ramOk) Notice(R.drawable.ic_error, t(R.string.memory_too_low), true)
            else if (!ramGood) Notice(R.drawable.ic_warning, t(R.string.memory_tight), false)
            if (!much) Notice(R.drawable.ic_warning, t(R.string.creating_a_container_takes_make, Meter.size(room)), true) } }
        "battery" -> Question(R.drawable.ic_battery_full, t(R.string.lift_the_battery_limit), t(R.string.android_stops_apps_to_save)) {
            Standing(v.battery, t(R.string.no_limit), t(R.string.limited), if (v.battery) t(R.string.android_leaves_droidmony_running) else t(R.string.tap_lift_the_limit_and))
            if (remember { Limits.maker(c) } != null) Group(if (Limits.samsung) t(R.string.samsungs_own_setting) else t(R.string.xiaomis_own_setting)) { maker(l) { Limits.openMaker(c) } } }
        "processes" -> Question(R.drawable.ic_account_tree, t(R.string.lift_the_limit_on_processes), t(R.string.android_allows_32_child_processes)) { ProcessSteps(v) }
        "allow" -> Question(R.drawable.ic_notifications, t(R.string.what_droidmony_may_use), t(R.string.all_of_it_can_be)) { Group {
            tap(R.drawable.ic_notifications, l.t(R.string.notifications), l.t(R.string.progress_of_a_download_and), end = { Mark(v.note) }) { askNotes(home) }
            tap(R.drawable.ic_camera, l.t(R.string.camera_and_microphone), l.t(R.string.for_the_apps_inside_harmonyos), end = { Mark(v.media) }) { askMedia(home) }
            tap(R.drawable.ic_wifi, l.t(R.string.location), l.t(R.string.only_for_the_name_of), end = { Mark(v.wifi) }) { askWifi(home) } } }
        "swipe" -> PracticePage(practice, tried, way) { Store.app(c, Settings.MENU, it); way = it; tried = false }
        else -> { val all = v.battery && v.processes; Question(if (all) R.drawable.ic_check_circle else R.drawable.ic_warning, if (all) t(R.string.all_is_ready) else t(R.string.a_limit_is_still_on), if (all) t(R.string.next_comes_a_container_one) else t(R.string.android_can_stop_harmonyos_while)) { Group {
            tap(R.drawable.ic_battery_full, l.t(R.string.battery_limit), if (v.battery) l.t(R.string.no_limit) else l.t(R.string.limited), end = { State(v.battery) }) { step = steps.indexOf("battery") }
            tap(R.drawable.ic_account_tree, l.t(R.string.limit_on_processes), if (v.processes) l.t(R.string.no_limit) else l.t(R.string.limited), end = { State(v.processes) }) { step = steps.indexOf("processes") } }
            if (create != null) TextButton(close, modifier = Modifier.align(Alignment.CenterHorizontally), shapes = ButtonDefaults.shapes()) { Text(t(R.string.create_one_later)) } } }
    } }; practice?.let { PracticeMenu(it) } }
}
@Composable private fun State(good: Boolean) = Sign(if (good) R.drawable.ic_check_circle else R.drawable.ic_warning, null, tint = if (good) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
private fun Rows.line(icon: Int, title: String, below: String, end: (@Composable () -> Unit)? = null) = row { s -> SegmentedListItem(s, colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceBright), leadingContent = { Sign(icon, tint = MaterialTheme.colorScheme.onSurfaceVariant) }, supportingContent = { Text(below) }, trailingContent = end) { Text(title) } }
/** How one of the limits stands, large. */
@Composable fun Standing(good: Boolean, yes: String, no: String, below: String, icon: Int = R.drawable.ic_lock) = Surface(Modifier.fillMaxWidth(), RoundedCornerShape(36.dp), if (good) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceBright) { Box(Modifier.padding(24.dp)) { Head(if (good) yes else no, below, { Art(if (good) R.drawable.ic_check_circle else icon, 56.dp, good) }) } }

fun Rows.maker(l: Live, go: () -> Unit) = if (Limits.samsung) tap(R.drawable.ic_bolt, l.t(R.string.never_auto_sleeping_apps), l.t(R.string.add_droidmony_to_the_list), onClick = go) else tap(R.drawable.ic_bolt, l.t(R.string.background_autostart), l.t(R.string.switch_it_on_for_droidmony), onClick = go)

/** What the switch is called: as this phone writes it. */
@Composable private fun name(v: Leave) = v.switch ?: t(R.string.disable_child_process_restrictions)
/** The way to the switch, as many steps as this phone needs. */
@Composable private fun ProcessSteps(v: Leave) { val c = LocalContext.current; val l = LocalLive.current; val n = name(v)
    Standing(v.processes, t(R.string.no_limit), t(R.string.limited), if (v.processes) t(R.string.harmonyos_can_start_all_its) else if (v.switch == null) t(R.string.androids_settings_have_no_switch) else t(R.string.two_steps_in_androids_settings))
    if (v.processes) return
    if (v.switch != null) Group { val build = if (Limits.samsung) l.t(R.string.in_software_information_tap_build) else if (Limits.xiaomi) l.t(R.string.tap_os_version_seven_times) else l.t(R.string.tap_build_number_seven_times)
        tap(null, l.t(R.string.n_1_developer_options), if (v.developer) l.t(R.string.on) else build, end = { Mark(v.developer) }) { if (v.developer) Limits.openDeveloper(c) else Limits.openAbout(c) }
        tap(null, l.t(R.string.n_2_the_switch), l.t(R.string.quoted, n), enabled = v.developer, end = { Mark(false) }) { Limits.openDeveloper(c) } }
    val brandHint = when (Limits.adbHint) {
        Phantom.Hint.OPLUS -> t(R.string.adb_hint_oplus)
        Phantom.Hint.XIAOMI -> t(R.string.adb_hint_xiaomi)
        Phantom.Hint.HUAWEI -> t(R.string.adb_hint_huawei)
        Phantom.Hint.VIVO -> t(R.string.adb_hint_vivo)
        null -> null
    }
    val note = listOfNotNull(t(R.string.developer_options_stay_on_switched), t(R.string.adb_expected_output_note), brandHint).joinToString("\n")
    val unset = t(R.string.not_set)
    val stateText = "Global: ${v.process.global ?: unset} · Override: ${v.process.override ?: unset}"
    Group(if (v.switch == null) null else t(R.string.if_the_switch_is_not), note) {
        row { s -> SegmentedListItem({ copy(c) }, s, colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceBright), leadingContent = { Sign(R.drawable.ic_terminal) }, supportingContent = { Text(Limits.ADB, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) }, trailingContent = { Sign(R.drawable.ic_content_copy, l.t(R.string.copy)) }) { Text(l.t(R.string.with_adb_from_a_computer)) } }
        info(R.drawable.ic_info, l.t(R.string.current_setting_value), stateText) } }
private fun copy(c: Context) = c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("adb", Limits.ADB))
@Composable private fun RowScope.ProcessButton(v: Leave, h: Dp) { val c = LocalContext.current
    if (v.switch == null) Onward(t(R.string.copy_the_command), h, R.drawable.ic_content_copy) { copy(c) } else if (v.developer) Onward(t(R.string.open_developer_options), h, R.drawable.ic_open_in_new) { Limits.openDeveloper(c) } else Onward(t(R.string.open_about_phone), h, R.drawable.ic_open_in_new) { Limits.openAbout(c) } }

/** The same step by itself, from the settings. */
@Composable fun ProcessPage(back: () -> Unit) { val v = rememberLeave(); val h = ButtonDefaults.MediumContainerHeight
    Page(t(R.string.limit_on_processes), back, bottom = { if (!v.processes) Box(Modifier.fillMaxWidth().navigationBarsPadding(), Alignment.Center) { Row(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(20.dp, 12.dp)) { ProcessButton(v, h) } } }) { p -> Column(p) {
        Text(t(R.string.android_allows_32_child_processes), Modifier.padding(horizontal = 8.dp), MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium); ProcessSteps(v) } } }
