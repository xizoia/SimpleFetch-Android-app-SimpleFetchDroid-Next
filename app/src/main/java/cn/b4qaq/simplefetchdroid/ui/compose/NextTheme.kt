package cn.b4qaq.simplefetchdroid.ui.compose

import android.content.Context
import ui.feice.mochi.theme.ColorSchemeMode

/** SF Next 主题偏好（独立 SharedPreferences，与主线 View 主题互不影响）。 */
object NextTheme {
    private const val SP = "sfnext_prefs"
    private const val KEY_SCHEME = "scheme"

    fun schemeMode(ctx: Context): ColorSchemeMode = when (ctx.getSharedPreferences(SP, 0).getString(KEY_SCHEME, "system")) {
        "light" -> ColorSchemeMode.Light
        "dark" -> ColorSchemeMode.Dark
        else -> ColorSchemeMode.System
    }

    fun setSchemeMode(ctx: Context, v: ColorSchemeMode) {
        val s = when (v) {
            ColorSchemeMode.Light -> "light"
            ColorSchemeMode.Dark -> "dark"
            else -> "system"
        }
        ctx.getSharedPreferences(SP, 0).edit().putString(KEY_SCHEME, s).apply()
    }
}
