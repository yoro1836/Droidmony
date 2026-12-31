package moe.n4tsu.ash

import android.app.*
import android.content.Context
import android.content.Intent
import droidmony.*
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Whether there is a newer Droidmony on GitHub, and what is new in it. Asked once at each start of the app, unless the user has switched that off. Nothing about the phone or the user goes with the question. */
object Updates {
    private const val CHANNEL = "updates"; private const val NOTE = 4
    private fun kept(c: Context) = File(c.cacheDir, "releases"); private fun mark(c: Context) = File(c.cacheDir, "releases.etag")
    fun here(c: Context) = Version.of(Installer.version(c)) ?: Version.of("0.0.0")!!

    /** The releases newer than this app, the newest first. Not on the main thread; throws if GitHub cannot be asked. */
    fun ask(c: Context): List<Release> { val u = URL(Release.ASK).openConnection() as HttpURLConnection
        try { u.connectTimeout = 10000; u.readTimeout = 15000; u.setRequestProperty("Accept", "application/vnd.github+json"); u.setRequestProperty("User-Agent", "Droidmony"); if (kept(c).isFile) Store.read(mark(c)).takeIf { it.isNotEmpty() }?.let { u.setRequestProperty("If-None-Match", it) }
            val t = when (val k = u.responseCode) { 304 -> Store.read(kept(c)); 200 -> { val b = u.inputStream.use { i -> val o = java.io.ByteArrayOutputStream(); val x = ByteArray(1 shl 14); while (true) { val n = i.read(x); if (n < 0) break; o.write(x, 0, n); if (o.size() > 4 shl 20) throw IOException("GitHub: too long an answer") }; o.toString("UTF-8") }; Release.list(b); Store.write(kept(c), b); Store.write(mark(c), u.getHeaderField("ETag") ?: ""); b }; else -> throw IOException("GitHub: $k") }
            return Release.newer(t, here(c)) } finally { u.disconnect() } }
    /** What the last answer said, without asking again. */
    fun known(c: Context): List<Release> = try { Release.list(Store.read(kept(c))) } catch (e: Exception) { emptyList() }

    /** Which apps can be fetched one by one (tools/preload.py): the newer of the list that came with Droidmony and the last one from GitHub. */
    fun preload(c: Context): Preload = Preload.newest(listOf(c.assets.open("preload.json").use { it.readBytes().decodeToString() }, Store.read(File(c.filesDir, "preload.json"))))!!
    /** Asks GitHub for the list; throws if there is none that can be used. */
    fun askPreload(c: Context): Preload { val u = URL(Preload.ASK).openConnection() as HttpURLConnection
        try { u.connectTimeout = 10000; u.readTimeout = 15000; u.setRequestProperty("User-Agent", "Droidmony"); if (u.responseCode != 200) throw IOException("GitHub: ${u.responseCode}")
            val b = u.inputStream.use { it.readNBytes(4 shl 20) }.decodeToString(); try { Preload(b) } catch (e: RuntimeException) { throw IOException("the list on GitHub: ${e.message}") }; Store.write(File(c.filesDir, "preload.json"), b); return preload(c) } finally { u.disconnect() } }

    fun language(c: Context): String = c.resources.configuration.locales[0].language
    /** Tells of a version once. A tap opens the same text in the app. */
    fun tell(c: Context, r: Release) { if (Store.app(c)[Settings.TOLD] == "${r.version}") return; val n = c.getSystemService(NotificationManager::class.java); if (!n.areNotificationsEnabled()) return; val say = Store.say(c)
        n.createNotificationChannel(NotificationChannel(CHANNEL, say(R.string.updates_of_droidmony), NotificationManager.IMPORTANCE_DEFAULT).apply { setSound(null, null) }); val x = Notes.read(r.text, language(c)); val short = x.intro.ifEmpty { x.parts.firstOrNull { it.first != Notes.Kind.BEFORE }?.second?.firstOrNull() ?: "" }
        val all = (listOf(x.intro) + x.parts.filter { it.first == Notes.Kind.NEW || it.first == Notes.Kind.FIXED }.flatMap { p -> p.second.map { "• $it" } }).filter { it.isNotEmpty() }.joinToString("\n")
        val open = PendingIntent.getActivity(c, 21, Intent(c, Home::class.java).putExtra("page", "update").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        n.notify(NOTE, Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_download).setContentTitle(say(R.string.droidmony_is_available, r.version)).setContentText(short).setStyle(Notification.BigTextStyle().bigText(all)).setContentIntent(open).setAutoCancel(true).build()); Store.app(c, Settings.TOLD, "${r.version}") }
    fun quiet(c: Context) = c.getSystemService(NotificationManager::class.java).cancel(NOTE)
}
