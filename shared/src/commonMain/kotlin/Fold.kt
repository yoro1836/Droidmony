package droidmony

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The two screens of a phone that folds, for HarmonyOS made for one. The outer one is as large as the Android phone's own; the inner one has as much room, in HarmonyOS' units, as the real one:
 * HarmonyOS has one density for both, so on a phone that does not fold it is drawn larger than it is shown.
 * Android phones that fold have both, and only the one that is not seen at the start has to be worked out.
 */
class Fold private constructor(val outerW: Int, val outerH: Int, val innerW: Int, val innerH: Int, /** quarter turns by which the inner panel is built in */ val mount: Int, val dpi: Int, private val fullW: Int, private val fullH: Int) {
    /** The inner panel as it is built in, on its side. */
    val panelW get() = if (mount % 2 == 0) innerW else innerH
    val panelH get() = if (mount % 2 == 0) innerH else innerW

    /** display_manager_config.xml: the sizes, the density, and the hole of the camera in the screen that has one, as an SVG path. */
    fun display(s: String, inner: String, outer: String): String = s.replaceFirst(Regex("<dpi>\\d+</dpi>"), "<dpi>$dpi</dpi>")
        .replace(size("MAIN")) { it.groupValues[1] + "$outerW:$outerH<" }.replace(size("FULL")) { it.groupValues[1] + "$panelW:$panelH<" }
        .replaceFirst(Regex("<defaultDisplayCutoutPath>[^<]*<"), "<defaultDisplayCutoutPath>$inner<").replaceFirst(Regex("<subDisplayCutoutPath>[^<]*<"), "<subDisplayCutoutPath>$outer<")

    /** launcher_layout_rules.json: the home screen is laid out for the size that stands there, not for the screen's own. The unfolded one has two halves. */
    fun launcher(s: String): String = Regex("\"(defaultLayout|expand|expandLand)\"\\s*:\\s*\\{[^}]*\\}").replace(s) { m -> val out = m.groupValues[1] == "defaultLayout"; val lies = m.groupValues[1] == "expandLand"
        val w = if (out) outerW else (if (lies) innerH else innerW) / 2; val h = if (out) outerH else if (lies) innerW else innerH
        m.value.replace(Regex("(\"screenWidth\"\\s*:\\s*)\\d+")) { it.groupValues[1] + w }.replace(Regex("(\"screenHeight\"\\s*:\\s*)\\d+")) { it.groupValues[1] + h } }

    /** Where the screen bends, left, top, width and height: apps keep that strip free. */
    fun crease(s: String): String { val n = s.split(',').map { it.trim().toIntOrNull() ?: return s }; if (n.size != 4) return s
        return listOf(n[0] * innerW / fullW, n[1] * innerH / fullH, n[2] * innerW / fullW, n[3] * innerH / fullH).joinToString(",") }

    companion object {
        const val TYPE = "const.window.foldscreen.type"; const val PANEL = "const.window.phyrotation.offset"; const val CREASE = "const.display.foldscreen.crease_region"
        private fun size(mode: String) = Regex("(<physicalDisplayResolution displayMode=\"FOLD_DISPLAY_MODE_$mode\">\\s*)(\\d+):(\\d+)\\s*<")
        private fun even(d: Double) = (d / 2).roundToInt() * 2
        internal fun value(firmware: String, key: String) = firmware.lineSequence().firstOrNull { it.substringBefore('=').trim() == key }?.substringAfter('=', "")?.trim()?.trim('"') ?: ""

        /** Whether the firmware is for a phone with an outer and an inner screen of which one is on (type 1). */
        fun two(firmware: String) = value(firmware, TYPE).startsWith("1,")

        /** Android's phone is unfolded: a screen that is wide for its height, and no small one like that on the lid of a phone that folds the other way. `dpi` is Android's for the panel. */
        fun large(w: Int, h: Int, dpi: Int) = min(w, h) >= max(w, h) * .7 && min(w, h) * 160 / max(1, dpi) >= 520

        /**
         * Null if the firmware is not for a phone with an outer and an inner screen of which one is on (type 1).
         * `w` and `h`: the Android screen that is there, upright; `other`: the size of the other one, if the phone has shown it before, else 0.
         */
        fun of(firmware: String, display: String, w: Int, h: Int, large: Boolean, otherW: Int = 0, otherH: Int = 0): Fold? {
            if (!two(firmware) || w <= 0 || h <= 0) return null
            val turns = value(firmware, PANEL).split(';').map { it.trim().toIntOrNull() ?: return null }; if (turns.size != 2) return null; val mount = (4 - turns[1] / 90 % 4) % 4
            fun of(mode: String) = size(mode).find(display)?.let { it.groupValues[2].toInt() to it.groupValues[3].toInt() }
            val main = of("MAIN") ?: return null; val full = (of("FULL") ?: return null).let { if (mount % 2 == 0) it else it.second to it.first }; val theirs = Regex("<dpi>(\\d+)</dpi>").find(display)?.groupValues?.get(1)?.toInt() ?: return null
            if (main.first <= 0 || main.second <= 0 || full.first <= 0 || full.second <= 0 || theirs <= 0) return null
            val units = full.first * 160.0 / theirs // how wide the inner screen is for HarmonyOS
            val outer = if (!large) w to h else if (otherW > 0) otherW to otherH else (w * 360 / units).let { even(it) to even(it * main.second / main.first) }
            val dpi = (outer.first * 160.0 / 360).roundToInt().coerceIn(80, 640)
            val inner = if (large) w to h else if (otherW > 0) otherW to otherH else (units * dpi / 160).let { even(it) to even(it * full.second / full.first) }
            return Fold(outer.first, outer.second, inner.first, inner.second, mount, dpi, full.first, full.second)
        }
    }
}

/** The phone was shaken: four strong pushes, each against the one before, within a second. */
class Shake {
    private var gx = 0f; private var gy = 0f; private var gz = 0f; private var known = false
    private var px = 0f; private var py = 0f; private var pz = 0f; private var pushes = 0; private var first = 0L; private var rest = 0L

    /** One reading of the accelerometer (ms, m/s2); true once for each shaking. */
    fun see(t: Long, x: Float, y: Float, z: Float): Boolean {
        if (!known) { gx = x; gy = y; gz = z; known = true; return false }
        val a = .04f; gx += (x - gx) * a; gy += (y - gy) * a; gz += (z - gz) * a // what stays is the earth's pull
        val dx = x - gx; val dy = y - gy; val dz = z - gz; if (t < rest) return false
        if (pushes > 0 && t - first > 1000) pushes = 0
        if (sqrt(dx * dx + dy * dy + dz * dz) < PUSH) return false
        if (pushes > 0 && dx * px + dy * py + dz * pz > 0) return false // still the same push
        if (pushes == 0) first = t; pushes++; px = dx; py = dy; pz = dz
        if (pushes < 4) return false
        pushes = 0; rest = t + 1500; return true
    }

    /** Which side it is held on, as Android counts the turns of its screen (1 or 3); 0 upright or lying flat. */
    fun side() = if (abs(gx) < 5 || abs(gx) < abs(gy)) 0 else if (gx > 0) 1 else 3

    companion object { const val PUSH = 14f }
}
