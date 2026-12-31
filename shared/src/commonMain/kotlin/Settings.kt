package droidmony

/** The settings of one device (or of the app) as lines "key=value", in a file that Droidmony writes and the runtime's process reads. Unknown keys are kept. */
class Settings(text: String = "") {
    private val map = LinkedHashMap<String, String>()

    init {
        for (l in text.lines()) {
            val i = l.indexOf('=')
            if (i > 0 && !l.startsWith("#")) map[l.substring(0, i).trim()] = l.substring(i + 1).trim()
        }
    }

    operator fun get(k: String): String = map[k] ?: DEFAULTS[k] ?: ""
    operator fun set(k: String, v: String) {
        val c = v.filter { it >= ' ' }.trim()
        if (c == (DEFAULTS[k] ?: "")) map.remove(k) else map[k] = c
    }

    fun has(k: String) = map.containsKey(k)
    fun on(k: String) = get(k) == "1"
    fun number(k: String, or: Int) = get(k).toIntOrNull() ?: or
    val keys: Set<String> get() = map.keys.toSet()

    /** The computer's HarmonyOS lies on its side and has a desktop with windows. */
    val pc get() = get(KIND) == "pc"
    /** So does a tablet's, without the windows. Neither has a place for a SIM card. */
    val lies get() = pc || get(KIND) == "tablet"
    override fun toString() = map.entries.joinToString("") { "${it.key}=${it.value}\n" }

    companion object {
        const val NAME = "name"
        /** "phone", "tablet" or "pc" */
        const val KIND = "kind"
        /** The folder whose system files this device uses; empty: its own. */
        const val BASE = "base"
        const val AWAKE = "screen.awake"; const val CAMERA = "camera.on"; const val MIC = "mic.on"; const val LOOK = "camera.look"; const val STRENGTH = "camera.strength"
        const val SIZE = "pc.size"; const val FULL = "pc.full"; const val VOLUME = "volume.keys"; const val OVERLAY = "overlay"; const val ZONE = "zone"
        /** How rich HarmonyOS draws glass: 0 all of it, 1 less, 2 the least, "firmware" what this model has of itself. */
        const val GLASS = "glass"
        /** HarmonyOS' notifications appear among Android's. */
        const val NOTES = "notes"
        /** Phone display cutout passed to HarmonyOS: "auto" (follow phone), "center" (centered punch-hole), "none". */
        const val CUTOUT = "screen.cutout"
        const val HDR = "hdr"
        /** Which build of Droidmony's app for HarmonyOS was installed last. */
        const val INSIDE = "inside"
        /** HarmonyOS' own log is written to a file all the time (Journal.kt). */
        const val JOURNAL = "log.all"
        /** Keep the original signature of signed HAP packages when installation fails instead of re-signing. */
        const val KEEP_SIG = "hap.keep_sig"
        /** Preinstalled apps chosen when the container was made and not installed yet, with commas between them. */
        const val APPS = "apps.first"
        const val NET = "net.mode"; const val WIFI = "net.wifi"
        // of the app itself
        const val LAST = "last"; const val AUTOSTART = "start.auto"; const val SETUP = "setup"; const val PIP = "pip"
        /** What opens the menu over HarmonyOS: "swipe" (three fingers), "button" (on the screen), "both". */
        const val MENU = "menu"
        /** Whether GitHub is asked for a new Droidmony at the start; the version the user has put off, and the last one a notification told of. */
        const val CHECK = "update.check"; const val LATER = "update.later"; const val TOLD = "update.told"
        /** Keep downloaded firmware zips on the phone for byte-level resume and reuse. */
        const val KEEP_ZIP = "zip.keep"

        val DEFAULTS = mapOf(
            KIND to "phone", AWAKE to "1", CAMERA to "1", MIC to "1", LOOK to "natural", STRENGTH to "100", SIZE to "auto", FULL to "1", VOLUME to "1",
            OVERLAY to "0", PIP to "0", GLASS to "0", CUTOUT to "auto", HDR to "0", NOTES to "1", JOURNAL to "0", KEEP_SIG to "0", NET to "auto", AUTOSTART to "0", MENU to "swipe", CHECK to "1", KEEP_ZIP to "0",
        )
    }
}
