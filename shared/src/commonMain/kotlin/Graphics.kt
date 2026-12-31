package droidmony

/** What Mesa needs in the environment before HarmonyOS starts. */
object Graphics {
    fun environment(soc: String, mali: Boolean, adrenoHint: () -> Int): Map<String, String> = when {
        // On Tensor G3 and G4 (Mali-G715, kbase 1.38) only the first stream in a group runs.
        // Give each subqueue its own group or vkCreateDevice times out on the second one.
        mali && (soc == "Tensor G3" || soc == "Tensor G4") -> mapOf("PANVK_KBASE_TILER_IR" to "0")
        adrenoHint() == 1 -> mapOf("FD_DEV_FEATURES" to "enable_tp_ubwc_flag_hint=1")
        else -> emptyMap()
    }
}
