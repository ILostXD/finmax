package com.finmax.subtitles

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.finmax.FinmaxApp
import com.finmax.holyarrs.SubtitleFile
import com.finmax.playback.PlayerController
import com.finmax.ui.components.friendlyError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/** Saves the player's timing fix into the subtitle file through HolyArrs, and undoes it. */
class SubtitleSaver(private val app: FinmaxApp, private val pc: PlayerController, private val screen: CoroutineScope) {
    private data class Shown(val item: UUID, val sub: String)
    private class Saved(val file: SubtitleFile, val on: Shown, val timing: Timing)

    private val shown get() = pc.item?.id?.let { id -> pc.currentSubtitle?.takeIf { it.isExternal }?.let { Shown(id, it.syncKey()) } }

    private var found by mutableStateOf<Pair<Shown, SubtitleFile?>?>(null)
    private var saved by mutableStateOf<Saved?>(null)

    var busy by mutableStateOf<String?>(null); private set
    var message by mutableStateOf<String?>(null); private set

    private val file get() = found?.takeIf { it.first == shown }?.second
    val canSave get() = busy == null && file?.ours == true && !pc.timing.isIdentity
    val canUndo get() = busy == null && saved != null && saved?.on == shown
    /** Another app's file: HolyArrs won't change it, so the fix can only stay here. */
    val notOurs get() = file?.ours == false

    /** Finds the chosen subtitle's file in HolyArrs, for people who may change it. */
    suspend fun look() {
        message = null
        val now = shown ?: return
        if (found?.first == now) return
        val path = pc.currentSubtitle?.path ?: return
        runCatching { app.holyArrs.subtitleFile(pc.item ?: return, path) }
            .onSuccess { found = now to it }
            .onFailure { android.util.Log.w("FINMAX", "subtitle file", it) }
    }

    fun save() {
        val on = shown ?: return
        val f = file ?: return
        val t = pc.timing
        if (!canSave) return
        change("Saving…", "Not saved") {
            val now = app.holyArrs.subtitles.save(f, t.offsetMs, t.scale)
            // The file carries the fix now: applied here as well, it would count twice.
            app.subtitles.rememberTiming(on.item, on.sub, Timing())
            settle(on, now, Saved(now, on, t), "Saved. Every device gets this timing now.")
        }
    }

    fun undo() {
        val s = saved ?: return
        if (!canUndo) return
        change("Undoing…", "Not undone") {
            val now = app.holyArrs.subtitles.undo(s.file)
            app.subtitles.rememberTiming(s.on.item, s.on.sub, s.timing)
            settle(s.on, now, null, "The file is back as it was. The fix stays on this device.")
        }
    }

    private suspend fun settle(on: Shown, now: SubtitleFile, undo: Saved?, text: String) = withContext(Dispatchers.Main) {
        app.subtitles.invalidate(on.item)
        if (!screen.isActive) return@withContext
        found = on to now
        saved = undo
        message = text
        if (shown == on) pc.reloadCues()
    }

    // On the app's scope: leaving the player halfway must not lose track of what was saved.
    private fun change(doing: String, failed: String, block: suspend () -> Unit) {
        busy = doing
        message = null
        app.appScope.launch {
            val error = runCatching { block() }.exceptionOrNull()
            withContext(Dispatchers.Main) {
                if (error != null) message = "$failed: ${friendlyError(error)}"
                busy = null
            }
        }
    }
}
