package moe.n4tsu.ash

import android.app.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.*
import droidmony.Notice
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * HarmonyOS' notifications as Android's own. msh_notes in the container writes each into a file and deletes it when the notification goes; a tap and a swipe go back the same way.
 * Every app of HarmonyOS has a channel of its own, in a group for the container, so that Android can silence it. The channels have no sound: HarmonyOS makes it.
 */
object Notices {
    private const val TAG = "harmony:"; private const val NOTE = 30; private const val GAP = 400L; private val DEEDS = listOf("open", "drop", "but0", "but1", "but2"); private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    private class App(val name: String, val icon: Bitmap?)
    private val thread by lazy { HandlerThread("msh-notices").apply { start() } }; private val h by lazy { Handler(thread.looper) }
    private var watch: FileObserver? = null; private var dir: File? = null; private var root = File("/"); private var id = ""; private lateinit var app: Context
    private val apps = HashMap<String, App>(); private val last = HashMap<String, Long>()
    private val notes get() = app.getSystemService(NotificationManager::class.java)

    /** From the start of a container to its end, and again when the setting changes. `fresh`: what lies there is from the last time. */
    @JvmStatic fun follow(c: Context, device: String, at: File, on: Boolean, fresh: Boolean) { app = c.applicationContext; h.post { if (on == (watch != null)) return@post; if (!on) { stop(); return@post }
        id = device; root = at; val d = File(at, "dev/msh/notes"); d.mkdirs(); clear(); dir = d; if (fresh) d.listFiles()?.forEach { if (it.isFile) it.delete() }
        watch = object : FileObserver(d, MOVED_TO or DELETE) { override fun onEvent(e: Int, f: String?) { if (f == null || !Notice.named(f)) return; h.post { if (e and DELETE != 0) gone(f) else show(f) } } }.also { it.startWatching() }
        d.list()?.filter(Notice::named)?.forEach(::show) } }
    /** Before the process ends: nothing of HarmonyOS stays behind. */
    @JvmStatic fun end(c: Context) { app = c.applicationContext; watch?.stopWatching(); cancel() }
    private fun stop() { watch?.stopWatching(); watch = null; dir = null; clear() }
    private fun clear() { last.clear(); cancel() }
    private fun cancel() { try { notes.activeNotifications.filter { it.tag?.startsWith(TAG) == true }.forEach { notes.cancel(it.tag, it.id) } } catch (e: RuntimeException) { android.util.Log.w("msh", "notices", e) } }
    /** A container that is deleted takes its channels with it. */
    fun forget(c: Context, device: String) = c.getSystemService(NotificationManager::class.java).deleteNotificationChannelGroup("harmony/$device")

    /** "open", "drop" or "but0": it was tapped, swiped away, or its first button was. */
    @JvmStatic fun act(what: String?, f: String) { if (!Notice.named(f) || what !in DEEDS) return; h.post { val d = dir ?: return@post; try { File(d, "do").mkdirs(); File(d, "do/$what-$f").writeText("") } catch (e: java.io.IOException) { android.util.Log.w("msh", "notices: $e") } } }
    class Dropped : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { act(i.getStringExtra("do") ?: return, i.getStringExtra("note") ?: return) } }
    private fun window(f: String, what: String) = PendingIntent.getActivity(app, 31, Intent(app, Main::class.java).setData(android.net.Uri.parse("harmony:$f/$what")).putExtra("device", id).putExtra("do", what).putExtra("note", f).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), FLAGS)
    private fun quietly(f: String, what: String) = PendingIntent.getBroadcast(app, 32, Intent(app, Dropped::class.java).setData(android.net.Uri.parse("harmony:$f/$what")).putExtra("do", what).putExtra("note", f), FLAGS)

    private fun gone(f: String) { last.remove(f); notes.cancel(TAG + f, NOTE) }
    private fun show(f: String) = try { post(f) } catch (e: RuntimeException) { android.util.Log.w("msh", "notice", e); Unit } // whatever Android says to it, HarmonyOS goes on
    private fun post(f: String) {
        val d = dir ?: return; if (!notes.areNotificationsEnabled()) return
        // Android takes only a few changes a second: of a progress bar that runs only every so many are shown, and always the last
        val now = SystemClock.uptimeMillis(); val before = last[f]; if (before != null && now < before + GAP) { if (before <= now) { last[f] = before + GAP; h.postAtTime({ last[f] = 0; show(f) }, before + GAP) }; return }
        val n = Notice.read(Store.read(File(d, f))) ?: return; last[f] = now; val a = if (n.app.isEmpty()) App(n.name.ifEmpty { "HarmonyOS" }, null) else app(n.app); val say = Store.say(app)
        val loud = n.loud && !Main.inFront() // in front HarmonyOS shows its own banner
        val all = "harmony/$id"; val channel = "$all/${n.app.ifEmpty { "system" }}/${if (loud) 1 else 0}"; notes.createNotificationChannelGroup(NotificationChannelGroup(all, Store.all(app).firstOrNull { it.id == id }?.name ?: "HarmonyOS"))
        notes.createNotificationChannel(NotificationChannel(channel, if (loud) a.name else say(R.string.silent_notifications, a.name), if (loud) NotificationManager.IMPORTANCE_HIGH else NotificationManager.IMPORTANCE_LOW).apply { group = all; setSound(null, null); enableVibration(false) })
        val b = Notification.Builder(app, channel).setSmallIcon(R.drawable.ic_notifications).setContentTitle(n.title.ifEmpty { a.name }).setContentText(n.text).setSubText(listOf(a.name, n.more).filter { it.isNotEmpty() }.distinct().joinToString(" · ")).setLargeIcon((if (n.icon) picture(File(d, "$f.icon")) else null) ?: a.icon)
            .setOngoing(n.fixed).setOnlyAlertOnce(n.once || n.most > 0).setContentIntent(window(f, "open")).setDeleteIntent(quietly(f, "drop"))
        if (n.at > 0) b.setWhen(n.at).setShowWhen(true); if (n.most > 0) b.setProgress(n.most, n.value.coerceAtMost(n.most), false) else if (n.lines.isNotEmpty()) b.setStyle(Notification.InboxStyle().also { s -> n.lines.take(7).forEach { s.addLine(it) } })
        else (if (n.picture) picture(File(d, "$f.picture")) else null)?.let { b.setStyle(Notification.BigPictureStyle().bigPicture(it).setSummaryText(n.text)) } ?: b.setStyle(Notification.BigTextStyle().bigText(n.text))
        n.buttons.forEachIndexed { k, x -> b.addAction(Notification.Action.Builder(null, x.title, if (x.opens) window(f, "but$k") else quietly(f, "but$k")).build()) }
        notes.notify(TAG + f, NOTE, b.build())
    }
    private fun picture(f: File): Bitmap? = try { val x = f.readBytes(); val b = ByteBuffer.wrap(x).order(ByteOrder.LITTLE_ENDIAN); val w = b.getInt(); val y = b.getInt(); val k = b.getInt(); if (w !in 1..2048 || y !in 1..2048 || x.size != 12 + w * y * 4) null else {
        if (k == 4) for (i in 12 until x.size step 4) { val r = x[i]; x[i] = x[i + 2]; x[i + 2] = r }; Bitmap.createBitmap(w, y, Bitmap.Config.ARGB_8888).apply { copyPixelsFromBuffer(ByteBuffer.wrap(x, 12, w * y * 4)) } } } catch (e: java.io.IOException) { null }

    private fun app(bundle: String): App = apps[bundle] ?: Names.of(app, root, bundle)[bundle]?.let { x -> App(x.name, x.icon?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }).also { apps[bundle] = it } } ?: App(bundle, null)
}
