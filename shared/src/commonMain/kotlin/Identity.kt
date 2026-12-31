package droidmony

import kotlin.random.Random

/**
 * What HarmonyOS tells about the machine it runs on. The start values are those of the user's own firmware; every one can be changed.
 * The serial number is made here once: "DRMY" and twelve random characters, so that it belongs to no real device. HarmonyOS builds its device number (UDID) from it.
 */
object Identity {
    class Field(val key: String, val params: List<String>, val max: Int, val rule: Regex)

    private val words = Regex("[\\p{L}\\p{N} ()+\\-_./&']+"); private val code = Regex("[A-Za-z0-9._\\-]+")
    val fields = listOf(
        Field("device.name", listOf("const.product.name", "const.product.marketname"), 60, words),
        Field("device.model", listOf("const.product.model"), 40, code),
        Field("device.brand", listOf("const.product.brand"), 30, words),
        Field("device.maker", listOf("const.product.manufacturer"), 30, words),
        Field("device.hardware", listOf("const.product.hardwareversion"), 40, code),
        Field(SERIAL, listOf("ohos.boot.sn"), 32, Regex("[A-Z0-9]{6,32}")),
    )
    const val SERIAL = "device.serial"
    fun field(key: String) = fields.firstOrNull { it.key == key }

    private const val SIGNS = "0123456789ABCDEFGHJKLMNPQRSTUVWXYZ"
    fun serial(r: Random = Random.Default) = "DRMY" + (1..12).map { SIGNS[r.nextInt(SIGNS.length)] }.joinToString("")

    /** What the IMEI and MEID are made from. Empty until the user makes new ones: then the serial number is taken. They are only HarmonyOS'; the phone's own are neither read nor changed. */
    const val IMEI = "device.imei"
    private fun mix(s: Settings, salt: Int): ULong { var h = 14695981039346656037uL; for (c in s[IMEI].ifEmpty { s[SERIAL] }) h = (h xor c.code.toULong()) * 1099511628211uL; return (h xor salt.toULong()) * 1099511628211uL }
    /** Fifteen digits for one of the two cards, the last one a check digit. */
    fun imei(s: Settings, slot: Int): String {
        var h = mix(s, slot); val d = listOf(8, 6) + (1..12).map { h = h * 6364136223846793005uL + 1442695040888963407uL; ((h shr 32) % 10uL).toInt() }
        val sum = d.withIndex().sumOf { (i, v) -> if (i % 2 == 0) v else v * 2 / 10 + v * 2 % 10 }; return d.joinToString("") + (10 - sum % 10) % 10
    }
    fun meid(s: Settings, slot: Int): String { val h = mix(s, slot + 2); return "A00000" + (h xor (h shr 32)).toUInt().toString(16).uppercase().padStart(8, '0') }
    /** What drivers/sim reads about the modem. */
    fun modem(s: Settings, baseband: String) = "baseband=$baseband\n" + (0..1).joinToString("") { "imei$it=${imei(s, it)}\nmeid$it=${meid(s, it)}\n" }

    /** null if the value can be used; an empty one means "as in the firmware" (for the serial number: a new one). */
    fun wrong(key: String, v: String): Boolean { val f = field(key) ?: return true; return v.isNotEmpty() && (v.length > f.max || !f.rule.matches(v)) }

    /** Huawei gives every model a level of its glass material, by what its chip can do; the best one is 0. */
    private const val GLASS = "const.hds.immersive_material_level"
    private const val FOLD = "const.window.foldscreen.type"
    /** Whether the firmware is for a phone that folds; the type is four numbers, the first is 0 for one that does not. */
    fun folds(firmware: String) = firmware.lineSequence().firstOrNull { it.substringBefore('=').trim() == FOLD }?.substringAfter('=', "")?.trim()?.trim('"').let { !it.isNullOrEmpty() && !it.startsWith("0") }
    private const val PANEL = "const.window.phyrotation.offset"
    /**
     * What the user has changed, as a file of parameters of its own. HarmonyOS keeps the first value it reads of a "const." one, so it is put where init looks before the firmware's own files; those stay as they are.
     * `firmware` is the text of the firmware's files, `own` what the user has set by name, `fold` the two screens of a phone that folds.
     */
    fun first(firmware: String, s: Settings, own: List<Pair<String, String>> = emptyList(), fold: Fold? = null): String {
        val want = LinkedHashMap<String, String>(); for (f in fields) if (f.key != SERIAL && s[f.key].isNotEmpty()) for (p in f.params) want[p] = s[f.key]
        if (firmware.lineSequence().any { it.substringBefore('=').trim() == GLASS } && s[Settings.GLASS] in listOf("0", "1", "2")) want[GLASS] = s[Settings.GLASS]
        if (fold != null) { val c = Fold.value(firmware, Fold.CREASE); if (c.isNotEmpty()) want[Fold.CREASE] = fold.crease(c) }
        // of a phone that folds in another way there is only one screen here: without a type HarmonyOS takes it for one that does not fold
        else if (folds(firmware)) want += mapOf(FOLD to "", PANEL to "0", "const.window.device.rotate_policy" to "0", "const.fold.screen_rotation.offset" to "0")
        for ((k, v) in own) if (k.startsWith("const.")) want[k] = v
        return want.entries.joinToString("") { "${it.key}=${it.value}\n" }
    }
    /** One firmware is for several models, each with a folder of its own settings: `all` has the parameters in it by the model's number. The one the user has named, else the one with the firmware's name, else the first. */
    fun variant(all: Map<String, String>, s: Settings): String {
        val m = s[Fleet.MODEL]; for (k in listOf(s["device.model"], m)) if (k in all) return k
        val names = all.keys.sorted(); return names.firstOrNull { m.isNotEmpty() && original(all[it]!!, "device.name").removePrefix("HUAWEI ") == m.removePrefix("HUAWEI ") } ?: names.firstOrNull() ?: ""
    }
    private val ours = listOf("devmodel", "certifiedModel", "vendorcountry", "oemSn", "ohos.boot.sn", "ohos.boot.msh_zone", "quiet")
    /**
     * The kernel's command line, where HarmonyOS' init finds what a Huawei boot loader tells it: the serial number, the model (which chooses the settings for it) and the country the phone was made for; and our time zone.
     * The last word is one nobody reads: init takes the end of the line for a part of the last value and refuses it.
     */
    fun cmdline(original: String, s: Settings, zone: String = "", variant: String = "", country: String = ""): String {
        val rest = original.trim().split(Regex("\\s+")).filter { it.isNotEmpty() && it.substringBefore('=') !in ours }; val out = ArrayList(rest); val sn = s[SERIAL]
        if (variant.isNotEmpty()) { out += "devmodel=$variant"; out += "certifiedModel=${s["device.model"].ifEmpty { variant }}" }
        if (country.isNotEmpty()) out += "vendorcountry=$country"; if (sn.isNotEmpty()) out += "oemSn=$sn"; if (zone.isNotEmpty()) out += "ohos.boot.msh_zone=$zone"
        out += "ohos.boot.sn=${sn.ifEmpty { "0" }}"; out += "quiet"; return out.joinToString(" ") + "\n"
    }
    /** The value the firmware has. */
    fun original(file: String, key: String): String { val f = field(key) ?: return ""; for (p in f.params) for (l in file.lines()) if (l.substringBefore('=', "").trim() == p) return l.substringAfter('=').trim().trim('"'); return "" }
}
