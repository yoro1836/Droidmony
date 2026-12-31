package droidmony

/**
 * One notification of HarmonyOS, as msh_notes (drivers/helpers/notes.cc) writes it into /dev/msh/notes. `app` is empty for those of the system itself, `name` what an app calls itself in it.
 * `slot` is HarmonyOS' kind of notification; `most` and `value` are a progress bar's, 0 without one. `lines`: a list instead of a text.
 */
class Notice(val app: String, val name: String, val title: String, val text: String, val more: String, val slot: Int, val at: Long, val fixed: Boolean, val once: Boolean, val icon: Boolean, val picture: Boolean, val most: Int, val value: Int, val lines: List<String>, val buttons: List<Button>) {
    /** `opens`: it leads to a window of HarmonyOS; the others do something without one. */
    class Button(val title: String, val opens: Boolean)
    /** What HarmonyOS shows as a banner too: messages, services, customer service, emergencies and calls. News and the rest come quietly. */
    val loud get() = slot in listOf(0, 1, 4, 5, 10)

    companion object {
        /** null: not a whole notification. */
        fun read(t: String): Notice? {
            val all = t.lines().mapNotNull { l -> l.indexOf('=').takeIf { it > 0 }?.let { l.substring(0, it) to plain(l.substring(it + 1)) } }; val m = all.toMap()
            fun n(k: String) = m[k]?.toIntOrNull() ?: 0
            val title = m["title"] ?: ""; val text = m["long"] ?: m["text"] ?: ""; if (title.isEmpty() && text.isEmpty() || "picture" !in m) return null
            return Notice(m["app"] ?: "", m["name"] ?: "", title, text, m["more"] ?: "", n("slot"), m["when"]?.toLongOrNull() ?: 0, n("fixed") == 1, n("once") == 1, n("icon") == 1, n("picture") == 1, n("most").coerceAtLeast(0), n("value").coerceAtLeast(0),
                all.filter { it.first == "line" }.map { it.second }, all.filter { it.first == "goes" || it.first == "does" }.map { Button(it.second, it.first == "goes") })
        }
        /** The name of a file in that folder that is a notification. */
        fun named(f: String) = f.length == 16 && f.all { it in '0'..'9' || it in 'a'..'f' }
        private fun plain(s: String): String { if ('\\' !in s) return s; val o = StringBuilder(); var i = 0; while (i < s.length) { if (s[i] == '\\' && i + 1 < s.length) { i++; o.append(if (s[i] == 'n') '\n' else s[i]) } else o.append(s[i]); i++ }; return o.toString() }
    }
}
