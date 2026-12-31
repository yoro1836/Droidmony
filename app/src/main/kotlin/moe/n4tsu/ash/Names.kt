package moe.n4tsu.ash

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Base64
import android.util.Log
import java.io.File

/** Names and icons of a container's apps as HarmonyOS keeps them for its home screen, in the language it is in. Read from a copy: HarmonyOS has the original open. */
object Names {
    class Look(val name: String, /** The picture's file as it is, mostly PNG. */ val icon: ByteArray?)
    /** `only`: this one; null: all. Not on the main thread. */
    @Synchronized fun of(c: Context, root: File, only: String? = null): Map<String, Look> {
        val r = HashMap<String, Look>(); val from = File(root, "data/service/el1/public/bms/bundle_resources/bundleResource.db"); val t = File(c.cacheDir, "names.db")
        try { from.copyTo(t, true); File(from.path + "-wal").takeIf { it.isFile }?.copyTo(File(t.path + "-wal"), true)
            SQLiteDatabase.openDatabase(t.path, null, SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.NO_LOCALIZED_COLLATORS) { }.use { s ->
                val names = if (only != null) listOf(only) else s.rawQuery("select NAME from bundleResource where NAME not like '%/%'", null).use { q -> generateSequence { if (q.moveToNext()) q.getString(0) else null }.toList() }
                for (n in names) try { s.rawQuery("select LABEL, ICON from bundleResource where NAME = ?", arrayOf(n)).use { q -> if (q.moveToFirst()) r[n] = Look(q.getString(0)?.trim().orEmpty().ifEmpty { n }, q.getString(1)?.substringAfter("base64,", "")?.takeIf { it.isNotEmpty() }?.let { Base64.decode(it, Base64.DEFAULT) }) } } catch (e: RuntimeException) { Log.w("msh", "$n: $e") } } // one icon may be larger than Android hands out
        } catch (e: Exception) { Log.w("msh", "names of the apps: $e") } finally { for (x in listOf("", "-wal", "-shm", "-journal")) File(t.path + x).delete() }
        return r }
}
