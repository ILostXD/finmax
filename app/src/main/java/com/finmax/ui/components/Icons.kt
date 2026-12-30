package com.finmax.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import com.composables.icons.lucide.R

/**
 * The app's icons: Lucide's thin rounded line set (the rating stars stay solid Material ones,
 * Lucide has no filled star). Drawables come from com.composables:icons-lucide-android.
 */
object Ic {
    val Add: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_plus)
    val Up: ImageVector get() = androidx.compose.material.icons.Icons.Rounded.KeyboardArrowUp
    val Down: ImageVector get() = androidx.compose.material.icons.Icons.Rounded.KeyboardArrowDown
    val Back: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_arrow_left)
    val Backspace: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_delete)
    val Category: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_shapes)
    val Check: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_check)
    val CheckCircle: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_circle_check)
    val Edit: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_pencil)
    val Delete: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_trash_2)
    val Flag: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_flag)
    val Undo: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_undo_2)
    val DoneAll: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_check_check)
    val Filter: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_list_filter)
    val Logout: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_log_out)
    val Pause: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_pause)
    val Person: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_user_round)
    val Play: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_play)
    val Replay: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_rotate_ccw)
    val Search: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_search)
    val Server: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_server)
    val Settings: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_settings)
    val SkipNext: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_skip_forward)
    val Sort: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_arrow_up_down)
    val Space: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_space)
    val Subtitles: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_captions)
    val ListPlus: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_list_plus)
    val Playlist: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_list_video)
    val Lock: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_lock)
    val Monitor: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_monitor_play)
    val Refresh: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_refresh_cw)
    val Home: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_house)
    val Sliders: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_sliders_horizontal)
    val Info: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_info)
    val Sparkles: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_sparkles)
    val Move: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_move_vertical)
    val Download: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_download)
    val Tv: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_tv)
    val User: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_user_lock)
    val Chevron: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_chevron_right)
    val Users: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_users)
    val Gauge: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_gauge)
    val Clapperboard: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_clapperboard)
    val Timer: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_timer)
    val FastForward: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_fast_forward)
    val ListEnd: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_list_end)
    val Languages: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_languages)
    val TextSize: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_a_large_small)
    val Square: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_square)
    val Layers: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_layers)
    val TimerReset: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_timer_reset)
    val PanelRight: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_panel_right)
    val PanelBottom: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_panel_bottom)
    val Merge: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_merge)
    val Video: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_video)
    val Signal: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_signal)
    val Star: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_star)
    val Volume: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_volume_2)
    val VolumeOff: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_volume_off)
    val Clock: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_clock)
    val Hourglass: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_hourglass)
    val ThumbsUp: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_thumbs_up)
    val ThumbsDown: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_thumbs_down)
    val History: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_history)
    val Grid: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_layout_grid)
    val ListRemove: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_list_x)
    val Remote: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_tv_minimal_play)
    val Power: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_power)
    val Phone: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_smartphone)
    val VolumeDown: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_volume_1)
    val Float: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_picture_in_picture_2)
    val Chart: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_chart_column)
    val More: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_ellipsis)
    val PanelTop: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_panel_top)
    val Left: ImageVector get() = androidx.compose.material.icons.Icons.AutoMirrored.Rounded.KeyboardArrowLeft
    val Right: ImageVector get() = androidx.compose.material.icons.Icons.AutoMirrored.Rounded.KeyboardArrowRight
    val BadgeCheck: ImageVector @Composable get() = ImageVector.vectorResource(R.drawable.lucide_ic_badge_check)
}
