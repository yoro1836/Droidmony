package moe.n4tsu.ash

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.*
import droidmony.Stage

/** Says in a notification that a container runs, in the process it runs in: the way back to its screen, the menu, the switch. It also keeps Android from ending HarmonyOS while another app is in front. */
class Running : Service() {
    /** For the pages (process :home): 1 how large HarmonyOS' screen is, 2 their surface, on which it is then shown, 3 no longer. */
    override fun onBind(i: Intent?): IBinder = object : Binder() { override fun onTransact(code: Int, d: Parcel, r: Parcel?, flags: Int): Boolean { if (getCallingUid() != android.os.Process.myUid()) return false
        when (code) { 1 -> r?.run { writeInt(Main.upW()); writeInt(Main.upH()) }; 2 -> { val s = android.view.Surface.CREATOR.createFromParcel(d); val ok = Main.mini(s); s.release(); r?.writeInt(if (ok) 1 else 0) }; 3 -> { Main.mini(null); r?.writeInt(0) }; else -> return super.onTransact(code, d, r, flags) }; return true } }
    override fun onStartCommand(i: Intent?, f: Int, number: Int): Int {
        val id = i?.getStringExtra("device") ?: run { stopSelf(); return START_NOT_STICKY }; val say = Store.say(this); val d = Store.all(this).firstOrNull { it.id == id }
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("running", say(R.string.running_container), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT; fun main(k: Int, x: Intent.() -> Unit) = PendingIntent.getActivity(this, k, Intent(this, Main::class.java).putExtra("device", id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).apply(x), flags)
        fun button(t: String, p: PendingIntent) = Notification.Action.Builder(null, t, p).build()
        val menu = PendingIntent.getActivity(this, 13, Intent(this, Menu::class.java).putExtra("device", id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags)
        base = { s, load -> val at = if (load != null && s in Stage.INIT..Stage.PICTURE) load.part else s.part; val b = Notification.Builder(this, "running").setSmallIcon(moe.n4tsu.ash.ui.outline(d?.kind ?: "phone")).setContentTitle(d?.name ?: "HarmonyOS").setContentText(if (s.busy) "${(at * 100).toInt()}%  ${say(s.text)}" else say(s.text)).setOngoing(true).setOnlyAlertOnce(true).setCategory(Notification.CATEGORY_SERVICE).setContentIntent(main(11) { })
            if (s == Stage.READY) b.setWhen(since).setShowWhen(true).setUsesChronometer(true) else b.setShowWhen(false); if (s.busy) b.setProgress(1000, (at * 1000).toInt(), false); if (s == Stage.READY || s == Stage.PICTURE) b.addAction(button(say(R.string.menu), menu)); if (s != Stage.STOPPING) b.addAction(button(say(R.string.switch_off), main(12) { putExtra("stop", true) }))
            if (Build.VERSION.SDK_INT >= 31) b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE); b.build() }
        val n = base!!(stage, load); if (Build.VERSION.SDK_INT >= 34) startForeground(3, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(3, n); return START_NOT_STICKY
    }
    override fun onDestroy() { base = null; super.onDestroy() }
    companion object {
        private var base: ((Stage, droidmony.Load?) -> Notification)? = null; private var stage = Stage.PREPARE; private var load: droidmony.Load? = null; private val since = System.currentTimeMillis()
        @JvmStatic fun begin(c: Context, id: String) { try { c.startForegroundService(Intent(c, Running::class.java).putExtra("device", id)) } catch (e: Exception) { android.util.Log.w("msh", "running", e) } }
        @JvmStatic fun end(c: Context) { c.stopService(Intent(c, Running::class.java)) }
        /** Android takes only a few changes a second of all notifications: a new one for each 3% is enough. */
        fun tell(c: Context, s: Stage, l: droidmony.Load?) { Handler(Looper.getMainLooper()).post { if (s != stage || (l?.part ?: 0f) - (load?.part ?: 0f) >= .03f) { stage = s; load = l; base?.let { c.getSystemService(NotificationManager::class.java).notify(3, it(s, l)) } } } }
    }
}
