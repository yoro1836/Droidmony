package moe.n4tsu.ash

/** Settings for the driver HarmonyOS draws with, determined on Android's side. */
object Gpu {
    @JvmStatic private external fun xclipse(): Boolean
    val hasXclipse by lazy {
        try { System.loadLibrary("gpu"); xclipse() }
        catch (e: LinkageError) { android.util.Log.w("msh", "Xclipse probe", e); false }
    }
    @JvmStatic private external fun hint(): Int
    @JvmStatic fun environment(): Map<String, String> = try {
        droidmony.Graphics.environment(android.os.Build.SOC_MODEL, java.io.File("/dev/mali0").exists()) {
            System.loadLibrary("gpu"); val h = hint()
            if (h >= 0) android.util.Log.i("msh", "Adreno 740: Android's driver ${if (h == 1) "sets" else "does not set"} the hint for compressed pictures")
            h
        }
    } catch (e: Throwable) { android.util.Log.w("msh", "gpu", e); emptyMap() }
}
