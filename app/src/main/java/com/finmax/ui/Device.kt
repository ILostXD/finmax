package com.finmax.ui

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * What finmax runs on. A TV keeps these defaults for good; on phones and tablets the main screen
 * updates them as the window changes, and everything that reads them follows.
 */
object Device {
    /** Used by finger: taps work, focus only shows with a keyboard or remote. */
    var touch by mutableStateOf(false)
    var width by mutableStateOf(960.dp)
    var height by mutableStateOf(540.dp)
    /** Space the status bar takes at the top; pages keep their controls below it. */
    var top by mutableStateOf(0.dp)
    /** Height of the tabs lying over the page's lower edge; pages end their scrolling this much later. */
    var bottom by mutableStateOf(0.dp)
    /** Open menus. The tabs at the bottom make way for them. */
    var menus by mutableIntStateOf(0)
    /** The open menu is on its way out; the page behind it sharpens meanwhile. */
    var menuLeaving by mutableStateOf(false)

    /** What the app shows at its root right now. While two of them cross-fade, only this one sets the sizes here. */
    var stage: Any? = null

    /** Too narrow for the tabs along the top: they move to the bottom edge. */
    val bottomTabs: Boolean get() = touch && width < 840.dp
    /** Phone-sized window: single column, sheets instead of side panels. */
    val narrow: Boolean get() = touch && width < 600.dp

    val margin: Dp get() = when {
        !touch -> 48.dp
        width < 600.dp -> 16.dp
        width < 840.dp -> 24.dp
        else -> 32.dp
    }

    /** Reads the window's size; call it again whenever the configuration changes. */
    fun update(context: Context, isTouch: Boolean = isTouch(context)) {
        touch = isTouch
        if (!isTouch) return
        val c = context.resources.configuration
        width = c.screenWidthDp.dp
        height = c.screenHeightDp.dp
    }

    fun isTouch(context: Context): Boolean {
        val pm = context.packageManager
        val tv = pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
            context.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK == Configuration.UI_MODE_TYPE_TELEVISION
        return !tv && pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)
    }
}
