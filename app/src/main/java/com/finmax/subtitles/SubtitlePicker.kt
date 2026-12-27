package com.finmax.subtitles

import com.finmax.FinmaxApp
import com.finmax.holyarrs.HolyArrsSubtitleChoices
import com.finmax.holyarrs.SubtitleChoice
import com.finmax.holyarrs.WatchedVideo
import com.finmax.playback.PlayerController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamType

/** Gets another subtitle through HolyArrs and switches to it once Jellyfin has it, while the film plays on. */
class SubtitlePicker(private val app: FinmaxApp, private val pc: PlayerController, private val scope: CoroutineScope) {
    /** Whether a saved subtitle shows already, follows by itself, or is still being made by a plugin. */
    enum class Taken { SHOWING, COMING, BEING_MADE }

    class Found(internal val video: WatchedVideo, val options: List<SubtitleChoice>)

    /** The chosen subtitle probably only has the foreign-language lines. */
    val coversOnlySomeLines get() = pc.currentSubtitle?.isForced == false &&
        HolyArrsSubtitleChoices.coversOnlySomeLines(pc.cues?.cues?.size ?: 0, pc.durationMs)

    /** Null when HolyArrs doesn't have this file. Saves nothing. */
    suspend fun search(): Found? {
        val item = pc.item ?: return null
        val video = app.holyArrs.videoOf(item, pc.source?.path ?: return null) ?: return null
        val language = SyncAssistant.toTwoLetter(pc.currentSubtitle?.language) ?: "en"
        return Found(video, app.holyArrs.subtitleChoices.list(video, language))
    }

    suspend fun take(found: Found, choice: SubtitleChoice): Taken {
        val item = pc.item?.id
        val shown = pc.currentSubtitle
        val name = app.holyArrs.subtitleChoices.take(found.video, choice) ?: return Taken.BEING_MADE
        if (item == null) return Taken.COMING
        app.subtitles.rememberTiming(item, "ext:$name", Timing()) // a fix for the old text would put the new one out of time
        app.subtitles.invalidate(item)
        if (shown?.fileName() == name) {
            pc.reloadCues()
            return Taken.SHOWING
        }
        scope.launch { switchTo(name, item) }
        return Taken.COMING
    }

    /** Jellyfin needs up to a minute or two to see a new file. Someone who has moved on is left alone. */
    private suspend fun switchTo(name: String, item: java.util.UUID) {
        val before = pc.subtitleIndex
        repeat(POLLS) {
            delay(POLL_MS)
            if (pc.item?.id != item || pc.subtitleIndex != before) return
            val streams = runCatching { app.repo.item(item).mediaSources?.firstOrNull { it.id == pc.source?.id }?.mediaStreams }.getOrNull().orEmpty()
            val added = streams.firstOrNull { it.type == MediaStreamType.SUBTITLE && it.fileName() == name } ?: return@repeat
            pc.reloadForNewSubtitle(added.index)
            pc.notice = "Showing the new subtitles"
            return
        }
        pc.notice = "The new subtitles are saved. Jellyfin will list them after its next scan."
    }

    private fun MediaStream.fileName() = path?.takeIf { isExternal }?.substringAfterLast('/')?.substringAfterLast('\\')

    private companion object {
        const val POLL_MS = 4_000L
        const val POLLS = 40
    }
}
