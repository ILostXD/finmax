package com.finmax.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.finmax.FinmaxApp
import com.finmax.holyarrs.SubtitleChoice
import com.finmax.playback.PlayerController
import com.finmax.subtitles.SubtitlePicker
import com.finmax.ui.components.Ic
import com.finmax.ui.components.Overline
import com.finmax.ui.components.PanelText
import com.finmax.ui.components.Popover
import com.finmax.ui.components.PopoverItem
import com.finmax.ui.components.ReportWidth
import com.finmax.ui.components.friendlyError
import com.finmax.ui.theme.Fm
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private sealed interface BadStep {
    data object Start : BadStep
    data object Searching : BadStep
    data object Saving : BadStep
    class Choose(val found: SubtitlePicker.Found) : BadStep
    class Confirm(val from: Choose, val choice: SubtitleChoice) : BadStep
    class Done(val text: String) : BadStep
}

/** "Subtitles are bad…": fix the timing, switch to another track, or get another file. */
@Composable
internal fun BadSubtitlesPanel(pc: PlayerController, picker: SubtitlePicker, onTiming: () -> Unit, onReport: () -> Unit, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val first = remember { FocusRequester() }
    var step by remember { mutableStateOf<BadStep>(BadStep.Start) }
    var work by remember { mutableStateOf<Job?>(null) }
    fun run(busy: BadStep, block: suspend () -> BadStep) {
        step = busy
        work = scope.launch { step = runCatching { block() }.getOrElse { if (it is CancellationException) throw it; BadStep.Done(friendlyError(it)) } }
    }
    fun back() {
        when (val s = step) {
            is BadStep.Choose -> step = BadStep.Start
            is BadStep.Confirm -> step = s.from
            // Searching changes nothing, so it can be left. Saving is waited for.
            BadStep.Searching -> { work?.cancel(); step = BadStep.Start }
            BadStep.Saving -> Unit
            else -> onClose()
        }
    }
    BackHandler { back() }
    LaunchedEffect(step) { delay(30); runCatching { first.requestFocus() } }

    val wide = Modifier.fillMaxWidth()
    val title = when (step) {
        is BadStep.Choose -> "Other subtitles"
        is BadStep.Confirm -> "Use these subtitles?"
        else -> "Subtitles are bad"
    }
    Popover(title, ReportWidth) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (val s = step) {
                BadStep.Start -> {
                    if (picker.coversOnlySomeLines) PanelText("These have only ${pc.cues?.cues?.size} lines, so they probably cover just the foreign-language parts.")
                    val manage = FinmaxApp.instance.holyArrs.canManage
                    if (manage) PopoverItem("Get other subtitles…", {
                        run(BadStep.Searching) {
                            val found = picker.search()
                            when {
                                found == null -> BadStep.Done("HolyArrs doesn't have this file.")
                                found.options.isEmpty() -> BadStep.Done("No other subtitles in this language were found.")
                                else -> BadStep.Choose(found)
                            }
                        }
                    }, wide.focusRequester(first), icon = Ic.Search)
                    PopoverItem("Fix the timing…", onTiming, if (manage) wide else wide.focusRequester(first), icon = Ic.Subtitles)
                    PopoverItem("Report them…", onReport, wide, icon = Ic.Flag)
                    val others = pc.subtitleStreams.filter { it.index != pc.subtitleIndex }
                    if (others.isNotEmpty()) {
                        Overline("Already here", Modifier.padding(start = 14.dp, top = 12.dp, bottom = 2.dp))
                        others.forEach { t -> PopoverItem(t.displayTitle ?: t.language ?: "Subtitles", { pc.selectSubtitle(t.index); onClose() }, wide) }
                    }
                }
                BadStep.Searching -> {
                    PanelText("Asking the subtitle sites. This can take a minute.")
                    PopoverItem("Cancel", ::back, wide.focusRequester(first))
                }
                BadStep.Saving -> PanelText("Saving the new subtitles…")
                is BadStep.Choose -> {
                    PanelText(
                        if (s.found.options.all { it.blocked }) "HolyArrs can't save these: the file here now came from another app, and it leaves those alone. Remove that file in your library first."
                        else "Pick one to see the details. Nothing is saved yet.",
                    )
                    s.found.options.forEachIndexed { i, c ->
                        PopoverItem(c.name, { if (!c.blocked) step = BadStep.Confirm(s, c) }, if (i == 0) wide.focusRequester(first) else wide)
                        Text(c.facts(), style = MaterialTheme.typography.labelMedium, color = Fm.TextDim, modifier = Modifier.padding(start = 14.dp, bottom = 4.dp))
                    }
                }
                is BadStep.Confirm -> {
                    PanelText(s.choice.name)
                    PanelText(s.choice.facts(), dim = true)
                    PanelText("They're saved for every device. A file HolyArrs saved before is kept aside on the server.", dim = true)
                    PopoverItem("Keep the ones I have", ::back, wide.focusRequester(first), icon = Ic.Check)
                    PopoverItem("Use these", {
                        run(BadStep.Saving) {
                            BadStep.Done(when (picker.take(s.from.found, s.choice)) {
                                SubtitlePicker.Taken.SHOWING -> "Saved. You're seeing the new subtitles now."
                                SubtitlePicker.Taken.COMING -> "Saved. Keep watching: they show as soon as Jellyfin has them, usually within two minutes."
                                SubtitlePicker.Taken.BEING_MADE -> "HolyArrs is making this one, which can take a while. It shows up with the other subtitles when it's ready."
                            })
                        }
                    }, wide, icon = Ic.Download)
                }
                is BadStep.Done -> {
                    PanelText(s.text)
                    PopoverItem("Close", onClose, wide.focusRequester(first), icon = Ic.Check)
                }
            }
        }
    }
}

private fun SubtitleChoice.facts() = listOfNotNull(
    "Can't replace the file here".takeIf { blocked }, "$score% match", source,
    "for the hard of hearing".takeIf { hearingImpaired }, "machine translated".takeIf { machineMade },
).joinToString("  ·  ")
