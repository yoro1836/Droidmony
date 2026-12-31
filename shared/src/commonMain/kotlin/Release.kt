package droidmony

/**
 * What is new in a version, as docs/notes/VERSION.md says it (the form: docs/releasing.md; tools/notes.py checks it). The app reads it from GitHub's page of the release and shows it in the user's language, or in English if the page does not have that one. Parts under other headings, the contributors for example, are left out.
 * `intro`: the lines before the first heading; the whole text if it has not this form.
 */
class Notes(val intro: String, val parts: List<Pair<Kind, List<String>>>) {
    enum class Kind(val names: List<String>) {
        BEFORE(listOf("Before updating", "更新の前に", "更新之前")),
        NEW(listOf("New", "新機能", "新功能")),
        FIXED(listOf("Fixed", "修正", "修复")),
        SYSTEM(listOf("Container system", "コンテナのシステム", "容器系统")),
        KNOWN(listOf("Known issues", "既知の問題", "已知问题")),
    }
    operator fun get(k: Kind) = parts.firstOrNull { it.first == k }?.second ?: emptyList()
    val empty get() = intro.isEmpty() && parts.isEmpty()

    companion object {
        /** The languages in the order they stand in a text, by the code Android has for them. */
        val languages = listOf("en" to "English", "ja" to "日本語", "zh" to "简体中文")
        fun read(text: String, language: String): Notes {
            val all = LinkedHashMap<String, ArrayList<String>>(); var now: ArrayList<String>? = null
            for (l in text.replace("\r", "").lines()) if (l.startsWith("## ")) { val code = languages.firstOrNull { it.second == l.substring(3).trim() }?.first; now = code?.let { all.getOrPut(it) { ArrayList() } } } else now?.add(l)
            val mine = all[language] ?: all["en"] ?: return Notes(plain(text.replace("\r", "").lines().filter { it.trim() != "---" }.joinToString("\n") { it.trimStart('#', ' ') }.replace(Regex("\n{3,}"), "\n\n").trim()), emptyList())
            val intro = ArrayList<String>(); val parts = ArrayList<Pair<Kind, ArrayList<String>>>(); var skip = false
            for (l in mine) when {
                l.startsWith("### ") -> { val k = Kind.entries.firstOrNull { l.substring(4).trim() in it.names }; skip = k == null; if (k != null) parts += k to ArrayList() }
                skip || l.isBlank() -> {}
                parts.isEmpty() -> intro += plain(l.trim())
                l.startsWith("- ") -> parts.last().second += plain(l.substring(2).trim())
            }
            return Notes(intro.joinToString("\n"), parts.filter { it.second.isNotEmpty() })
        }
        private fun plain(s: String) = s.replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "$1").replace("**", "").replace("`", "")
    }
}

/** A version as numbers; null if it is not one like 1.2.3. What follows a space, "(12)", does not count. */
class Version private constructor(private val n: List<Int>) : Comparable<Version> {
    override fun compareTo(other: Version): Int { for (i in 0..2) if (n[i] != other.n[i]) return n[i].compareTo(other.n[i]); return 0 }
    override fun equals(other: Any?) = other is Version && other.n == n
    override fun hashCode() = n.hashCode()
    override fun toString() = n.joinToString(".")
    companion object { private val form = Regex("v?(\\d{1,6})\\.(\\d{1,6})\\.(\\d{1,6})"); fun of(s: String) = form.matchEntire(s.substringBefore(' '))?.let { m -> Version(m.groupValues.drop(1).map { it.toInt() }) } }
}

/** A release on GitHub: its page, and the app in it (empty if there is none). */
class Release(val version: Version, val text: String, val page: String, val apk: String, val size: Long) {
    companion object {
        const val SOURCE = "https://github.com/NarYuki/Droidmony"
        const val PACKAGE = "moe.n4tsu.ash"
        fun official(packageName: String) = packageName == PACKAGE
        const val ASK = "https://api.github.com/repos/NarYuki/Droidmony/releases?per_page=30"
        fun newer(answer: String, now: Version) = list(answer).filter { it.version > now }
        /** The releases in GitHub's answer, the newest first. Drafts and trials do not count, nor does anything that leads elsewhere. */
        fun list(answer: String): List<Release> = (Json.parse(answer) as? List<*> ?: throw IllegalArgumentException("no list of releases")).mapNotNull { x ->
            val r = x as? Map<*, *> ?: return@mapNotNull null; if (r["draft"] == true || r["prerelease"] == true) return@mapNotNull null
            val v = Version.of(r["tag_name"] as? String ?: "") ?: return@mapNotNull null
            val page = r["html_url"] as? String ?: ""; if (!page.startsWith("$SOURCE/releases/")) return@mapNotNull null
            val a = (r["assets"] as? List<*> ?: emptyList<Any?>()).mapNotNull { it as? Map<*, *> }.firstOrNull { it["name"] == "droidmony-$v.apk" && (it["browser_download_url"] as? String ?: "").startsWith("$SOURCE/releases/download/") }
            Release(v, r["body"] as? String ?: "", page, a?.get("browser_download_url") as? String ?: "", (a?.get("size") as? Num)?.text?.toLongOrNull() ?: 0) }.sortedByDescending { it.version }
    }
}

/** One of Droidmony's files in a container that an upgrade has changed. */
class Changed(val how: How, val path: String) {
    enum class How(val sign: Char) { ADDED('+'), CHANGED('~'), REMOVED('-') }
    /** The part of the system a file belongs to. The first that fits. */
    enum class Area(private val form: String) {
        RECOVERY("^recovery/"), GPU("vulkan|libEGL|libGLES|libgallium"), SCREEN("libdisplay"), SOUND("audio"), VIDEO("OMX"), CAMERA("camera"), WIFI("wifi|libwpa"), SIM("_ril"), SECURITY("pin_auth|user_auth|huks|teec"), MOUSE("multimodalinput|pointer"), LIBRARY("ld-musl"), START("");
        private val r by lazy { Regex(form, RegexOption.IGNORE_CASE) }
        companion object { fun of(path: String) = entries.first { it.r.containsMatchIn(path) } }
    }
    val area get() = Area.of(path)
    companion object {
        /** Between two lists path -> sum. */
        fun between(was: Map<String, String>, now: Map<String, String>) = (was.keys + now.keys).sorted().mapNotNull { p -> val a = was[p]; val b = now[p]; if (a == b) null else Changed(if (a == null) How.ADDED else if (b == null) How.REMOVED else How.CHANGED, p) }
        fun read(text: String) = text.lines().mapNotNull { l -> if (l.length < 3) null else How.entries.firstOrNull { it.sign == l[0] }?.let { Changed(it, l.substring(2)) } }
        fun write(l: List<Changed>) = l.joinToString("") { "${it.how.sign} ${it.path}\n" }
    }
}
