package droidmony

/** The network as HarmonyOS is told about it: what Android reports, with the user's changes over it. Only the display changes; the data takes Android's way. */
object Link {
    const val OFF = 0; const val CABLE = 1; const val WIFI = 2; const val MOBILE = 3

    /** The kinds of mobile network, by Android's numbers. */
    val kinds = listOf("20" to "5G", "19" to "4G+", "13" to "4G", "15" to "3G (HSPA+)", "2" to "2G (EDGE)")
    val modes = listOf("auto", "wifi", "mobile", "cable", "off")

    fun mode(s: Settings, real: Int): Int = when (s[Settings.NET]) { "wifi" -> WIFI; "mobile" -> if (s.lies) CABLE else MOBILE; "cable" -> CABLE; "off" -> OFF; else -> real }

    private fun lines(t: String) = LinkedHashMap<String, String>().apply { for (l in t.lines()) { val i = l.indexOf('='); if (i > 0) put(l.substring(0, i), l.substring(i + 1)) } }
    private fun text(m: Map<String, String>) = m.entries.joinToString("") { "${it.key}=${it.value}\n" }

    /** /dev/msh/wifi. `real` is empty when Android is not on Wi-Fi. */
    fun wifi(s: Settings, real: String): String {
        val mode = s[Settings.NET]
        if (mode == "mobile" || mode == "cable" || mode == "off") return ""
        if (real.isEmpty() && mode != "wifi") return ""
        val m = lines(real.ifEmpty { "ssid=Droidmony Wi-Fi\nbssid=02:6d:73:68:00:10\nrssi=-50\nfreq=5180\nspeed=866\nsecurity=2\nstandard=5\n" })
        if (s[Settings.WIFI].isNotEmpty()) m["ssid"] = s[Settings.WIFI]
        return text(m)
    }

    /** /dev/msh/sim and sim1. Without a card in the phone a name or a kind makes one of the test network 001-01. */
    fun sim(s: Settings, slot: Int, real: String): String {
        val name = s["sim.$slot.name"]; val type = s["sim.$slot.type"]; val level = s["sim.$slot.level"]
        if (name.isEmpty() && type.isEmpty() && level.isEmpty()) return real
        val m = lines(real)
        if (m["sim"].isNullOrEmpty()) { val zone = m["zone"]; m.clear(); m.putAll(lines("state=5\nsim=00101\nsimname=Test\ncountry=\nnet=00101\nnetname=Test\nroaming=false\nlevel=4\ndata=${if (slot == 0) 1 else 0}\ntype=13\n")); if (zone != null) m["zone"] = zone }
        if (name.isNotEmpty()) { m["simname"] = name; m["netname"] = name }
        if (type.isNotEmpty()) m["type"] = type
        if (level.isNotEmpty()) m["level"] = level
        return text(m)
    }

    /** What is wrong with a name, or null. A Wi-Fi name has 32 bytes, an operator's fits the card's file. */
    fun fits(name: String, wifi: Boolean) = name.none { it < ' ' } && name.encodeToByteArray().size <= if (wifi) 32 else 48
}
