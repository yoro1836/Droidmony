package moe.n4tsu.ash

import android.content.*
import android.net.Uri
import android.os.*
import android.provider.Settings

/** What Android does to an app that runs a whole system: it puts it to sleep to save the battery, and ends its processes when they are many. An app may lift neither limit itself; here is how both stand, and the shortest way to the place where the user does. */
object Limits {
    /** Android leaves Droidmony alone while the screen is off. */
    fun battery(c: Context) = c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName)

    // The name Android asks before it counts child processes (FeatureFlagUtils.isEnabled): first the setting, which adb writes, then the property, which the switch in the developer options writes. "false" in the first of them that says something: nobody counts any more. In neither: the limit holds.
    data class ProcessState(val global: String?, val override: String?) {
        val disabled get() = droidmony.Phantom.disabled(global, override)
    }
    /** Current raw values read from Settings.Global and the developer-options override property. */
    fun processState(c: Context): ProcessState {
        val v = try { Settings.Global.getString(c.contentResolver, droidmony.Phantom.WATCH) } catch (_: SecurityException) { null }
        val o = property(droidmony.Phantom.OVERRIDE)
        return ProcessState(droidmony.Phantom.clean(v), droidmony.Phantom.clean(o))
    }
    /** The limit on child processes is off. One that was only made higher with adb (max_phantom_processes) cannot be seen from an app. */
    fun processes(c: Context): Boolean = processState(c).disabled
    @Suppress("PrivateApi") private val get = try { Class.forName("android.os.SystemProperties").getMethod("get", String::class.java) } catch (_: Exception) { null }
    private fun property(n: String) = try { get?.invoke(null, n) as? String ?: "" } catch (_: Exception) { "" }
    fun developer(c: Context) = Settings.Global.getInt(c.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) != 0
    /** What the switch is called on this phone, in its language; null: this phone's settings have none (Android 12 and 13, and some makers'). */
    fun switchName(c: Context): String? = try { val r = c.createPackageContext("com.android.settings", 0).resources; r.getIdentifier("disable_phantom_process_monitor_title", "string", "com.android.settings").let { if (it != 0) r.getString(it) else null } } catch (_: Exception) { null }
    /** For a phone without the switch, from a computer: the switch's value, the number itself for Android 12, kept from being set back, and a readback of both. */
    const val ADB = droidmony.Phantom.ADB
    val adbHint = droidmony.Phantom.hint(Build.MANUFACTURER, Build.BRAND)

    private fun me(c: Context) = Uri.parse("package:" + c.packageName)
    /** The first of them that this phone has. */
    private fun open(c: Context, vararg ways: Intent) { for (i in ways) try { c.startActivity(i); return } catch (_: ActivityNotFoundException) {} catch (_: SecurityException) {} }
    /** Settings scrolls to the row with this key and lights it up; where it does not know the key it just opens. */
    private fun Intent.at(key: String) = putExtra(":settings:fragment_args_key", key).putExtra(":settings:show_fragment_args", Bundle().apply { putString(":settings:fragment_args_key", key) })

    fun details(c: Context) = open(c, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, me(c)), Intent(Settings.ACTION_SETTINGS))
    /** Android's own question, or, when it has been answered, Droidmony's page about the battery. */
    fun openBattery(c: Context) { val page = Intent("android.settings.VIEW_ADVANCED_POWER_USAGE_DETAIL", me(c)); val list = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS); val app = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, me(c))
        if (battery(c)) open(c, page, list, app) else open(c, Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, me(c)), list, app) }
    fun openDeveloper(c: Context) = open(c, Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).at("disable_phantom_process_monitor"), Intent(Settings.ACTION_SETTINGS))
    /** Where the build number is, which opens the developer options when tapped seven times. */
    fun openAbout(c: Context) = open(c, Intent(Settings.ACTION_DEVICE_INFO_SETTINGS).at("build_number"), Intent(Settings.ACTION_SETTINGS))

    val samsung = Build.MANUFACTURER.equals("samsung", true); val xiaomi = Build.MANUFACTURER.equals("xiaomi", true)
    /** Some makers keep a list of their own beside Android's. Samsung documents its action (2: apps that never sleep); Xiaomi's is the page for apps that may start by themselves. */
    fun maker(c: Context): Intent? = when { samsung -> Intent("com.samsung.android.sm.ACTION_OPEN_CHECKABLE_LISTACTIVITY").setPackage("com.samsung.android.lool").putExtra("activity_type", 2)
        xiaomi -> Intent("miui.intent.action.OP_AUTO_START").setPackage("com.miui.securitycenter"); else -> null }?.takeIf { it.resolveActivity(c.packageManager) != null }
    fun openMaker(c: Context) { maker(c)?.let { open(c, it, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, me(c))) } }

    /** What Android calls the processor; Huawei's HarmonyOS 4.2 leaves SOC_MODEL unknown and names it in HARDWARE (kirin990, kirin9000). */
    val chip: String = listOf(Build.SOC_MANUFACTURER.replace("QTI", "Qualcomm"), Build.SOC_MODEL).filter { it.isNotBlank() && it != Build.UNKNOWN }.joinToString(" ").ifEmpty { listOf(Build.HARDWARE, Build.BOARD).firstOrNull { it.isNotBlank() && it != Build.UNKNOWN } ?: "" }
    /** Adreno and Mali use their device nodes; Xclipse requires the amdgpu render node. */
    val gpu = java.io.File("/dev/mali0").exists() || Build.SOC_MANUFACTURER.let { it.equals("QTI", true) || it.equals("Qualcomm", true) } || java.io.File("/dev/kgsl-3d0").exists() || Gpu.hasXclipse
    val kernel: String = android.system.Os.uname().release
    /** Linux 4.19: the runtime puts programs at fixed places with MAP_FIXED_NOREPLACE (4.17), and learns of a dead process by pidfd_open, which Qualcomm's 4.19 has. */
    val kernelGood = kernel.split('.', '-').mapNotNull { it.toIntOrNull() }.let { it.size > 1 && (it[0] > 4 || it[0] == 4 && it[1] >= 19) }
    /** Physical RAM Android reports, in bytes; 0 if unavailable. */
    fun memoryBytes(c: Context): Long = try {
        val m = android.app.ActivityManager.MemoryInfo()
        c.getSystemService(android.app.ActivityManager::class.java)?.getMemoryInfo(m)
        m.totalMem
    } catch (_: Exception) { 0L }
    fun memoryGb(c: Context): Int = droidmony.Meter.soldRamGb(memoryBytes(c))
    fun memorySupported(c: Context): Boolean = droidmony.Meter.ramSupported(memoryBytes(c))
}
