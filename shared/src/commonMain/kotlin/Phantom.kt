package droidmony

/** Android's phantom process killer (32 child processes): command, flag interpretation, and OEM ADB quirks. */
object Phantom {
    const val WATCH = "settings_enable_monitor_phantom_procs"
    const val OVERRIDE = "persist.sys.fflag.override.$WATCH"

    /**
     * Single-line `adb shell` command compatible with PowerShell 5.1, PowerShell 7.1.1, Windows CMD, and POSIX shells
     * (no $, %, &, or inner quotes). Writes both the FeatureFlag and Android 12 device_config ceiling, then prints both
     * values (`false` and `2147483647`) so the user can see immediately whether the write succeeded.
     */
    const val ADB = "adb shell \"settings put global $WATCH false; /system/bin/device_config set_sync_disabled_for_tests persistent; /system/bin/device_config put activity_manager max_phantom_processes 2147483647; settings get global $WATCH; /system/bin/device_config get activity_manager max_phantom_processes\""

    /** Normalizes a raw setting or property string: empty or literal "null" counts as unset. */
    fun clean(raw: String?): String? = raw?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", true) }

    /**
     * Matches Android's FeatureFlagUtils.isEnabled(): `Settings.Global` takes precedence over
     * `persist.sys.fflag.override.*`; only an explicit `false` or `0` disables monitoring.
     */
    fun disabled(global: String?, override: String?): Boolean {
        val effective = clean(global) ?: clean(override) ?: return false
        return effective.equals("false", true) || effective == "0"
    }

    /** Manufacturers whose ROMs block or hide ADB settings writes unless an extra developer toggle is enabled. */
    enum class Hint { OPLUS, XIAOMI, HUAWEI, VIVO }

    private val OPLUS = setOf("oppo", "oneplus", "realme")
    private val XIAOMI = setOf("xiaomi", "redmi", "poco", "blackshark")
    private val HUAWEI = setOf("huawei", "honor")
    private val VIVO = setOf("vivo", "iqoo")

    fun hint(manufacturer: String, brand: String = ""): Hint? {
        val words = "$manufacturer $brand".lowercase().split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }.toSet()
        return when {
            words.any { it in OPLUS } -> Hint.OPLUS
            words.any { it in XIAOMI } || ("black" in words && "shark" in words) -> Hint.XIAOMI
            words.any { it in HUAWEI } -> Hint.HUAWEI
            words.any { it in VIVO } -> Hint.VIVO
            else -> null
        }
    }
}
