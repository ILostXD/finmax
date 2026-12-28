package com.finmax.ui.components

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
import com.finmax.holyarrs.Coming
import com.finmax.holyarrs.Copy
import com.finmax.holyarrs.HolyArrsBadCopy
import com.finmax.holyarrs.ProblemKind
import com.finmax.holyarrs.Replacement
import com.finmax.holyarrs.Replacements
import com.finmax.holyarrs.readableSize
import com.finmax.ui.login.FmTextField
import com.finmax.ui.theme.Fm
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind

val ReportWidth = 430.dp

private sealed interface Step {
    data object Kinds : Step
    class Note(val kind: ProblemKind) : Step
    class Busy(val text: String) : Step
    class Already(val coming: Coming) : Step
    class Choose(val copy: Copy, val found: Replacements) : Step
    class Confirm(val from: Choose, val with: Replacement) : Step
    class Done(val text: String) : Step
}

/**
 * "Report a problem" for everyone signed in to HolyArrs and, for people who manage the library,
 * "Replace this copy". [path] is the file it is about, [positionMs] where it was playing, [kind] the
 * problem when it is already known.
 */
@Composable
fun ReportPanel(item: BaseItemDto, path: String?, positionMs: Long?, kind: ProblemKind? = null, onClose: () -> Unit) {
    val holyArrs = FinmaxApp.instance.holyArrs
    val scope = rememberCoroutineScope()
    val first = remember { FocusRequester() }
    var step by remember { mutableStateOf(if (kind != null) Step.Note(kind) else Step.Kinds) }
    var work by remember { mutableStateOf<Job?>(null) }
    val episode = item.type == BaseItemKind.EPISODE
    var note by remember {
        mutableStateOf(HolyArrsBadCopy.note(positionMs, item.parentIndexNumber.takeIf { episode }, item.indexNumber.takeIf { episode }, path))
    }
    fun run(text: String, block: suspend () -> Step) {
        step = Step.Busy(text)
        work = scope.launch { step = runCatching { block() }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it; Step.Done(friendlyError(it)) } }
    }
    fun back() {
        when (val s = step) {
            is Step.Note, is Step.Choose, is Step.Already -> step = Step.Kinds
            is Step.Confirm -> step = s.from
            // Only a search can be left halfway: it changes nothing. Anything sent is waited for.
            is Step.Busy -> if (s.text == SEARCHING) { work?.cancel(); step = Step.Kinds }
            else -> onClose()
        }
    }
    suspend fun otherCopies(): Step {
        val copy = holyArrs.copyOf(item, path) ?: return Step.Done("HolyArrs doesn't have this title.")
        copy.coming?.let { return Step.Already(it) }
        val found = holyArrs.badCopy.search(copy)
        return if (found.options.isEmpty()) Step.Done("No other copy of this quality was found. This one stays.") else Step.Choose(copy, found)
    }
    BackHandler { back() }
    LaunchedEffect(step) { delay(30); runCatching { first.requestFocus() } }

    val wide = Modifier.fillMaxWidth()
    val title = when (step) {
        is Step.Choose -> "Other copies"
        is Step.Already -> "A new copy is on its way"
        is Step.Confirm -> "Replace this copy?"
        else -> "Report a problem"
    }
    Popover(title, ReportWidth) {
        // The padding keeps a focused row's grown pill inside the scroller's clip.
        Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (val s = step) {
                Step.Kinds -> {
                    ProblemKind.entries.forEachIndexed { i, kind ->
                        PopoverItem(kind.label, { step = Step.Note(kind) }, if (i == 0) wide.focusRequester(first) else wide)
                    }
                    if (path != null && holyArrs.canManage) {
                        Overline("Library", Modifier.padding(start = 14.dp, top = 12.dp, bottom = 2.dp))
                        PopoverItem("Replace this copy…", { run(SEARCHING) { otherCopies() } }, wide, icon = Ic.Refresh)
                    }
                }
                is Step.Note -> {
                    PanelText("${s.kind.label}. The people who manage the library will see this note.")
                    FmTextField(note, { note = it.take(HolyArrsBadCopy.NOTE_MAX) }, "Note", wide.padding(horizontal = 14.dp))
                    PopoverItem("Send report", {
                        run("Sending…") {
                            val copy = holyArrs.copyOf(item, path) ?: return@run Step.Done("HolyArrs doesn't have this title.")
                            holyArrs.badCopy.report(copy, s.kind, note)
                            Step.Done("Report sent.")
                        }
                    }, wide.focusRequester(first), icon = Ic.Check)
                    PopoverItem("Back", ::back, wide, icon = Ic.Back)
                }
                is Step.Busy -> {
                    PanelText(s.text)
                    if (s.text == SEARCHING) PopoverItem("Cancel", ::back, wide.focusRequester(first))
                }
                is Step.Already -> {
                    val seeders = s.coming.seeders
                    PanelText("${(s.coming.progress * 100).toInt()}% downloaded, connected to $seeders ${if (seeders == 1) "seeder" else "seeders"}.")
                    PanelText("If it's stuck, you can stop it and pick another. The copy you have stays.", dim = true)
                    PopoverItem("Keep waiting", onClose, wide.focusRequester(first), icon = Ic.Check)
                    PopoverItem("Stop it and pick another", {
                        run("Stopping the download…") {
                            holyArrs.badCopy.stop(s.coming)
                            step = Step.Busy(SEARCHING)
                            otherCopies()
                        }
                    }, wide, icon = Ic.Refresh)
                }
                is Step.Choose -> {
                    PanelText("Pick one to see the details. Nothing downloads yet.")
                    s.found.options.forEachIndexed { i, r ->
                        PopoverItem(r.name, { step = Step.Confirm(s, r) }, if (i == 0) wide.focusRequester(first) else wide)
                        Text(r.facts(), style = MaterialTheme.typography.labelMedium, color = Fm.TextDim, modifier = Modifier.padding(start = 14.dp, bottom = 4.dp))
                    }
                }
                is Step.Confirm -> {
                    PanelText(s.with.name)
                    Text(s.with.facts(), style = MaterialTheme.typography.titleMedium, color = Fm.Accent, modifier = Modifier.padding(horizontal = 14.dp))
                    PanelText("HolyArrs downloads it and swaps it in when it's ready. Until then the old copy stays, and its release won't be picked again. Subtitle files saved next to it may not carry over.", dim = true)
                    PopoverItem("Replace", {
                        run("Asking HolyArrs…") {
                            holyArrs.replace(item, s.from.copy, s.from.found, s.with)
                            FinmaxApp.instance.arrivals.asked()
                            Step.Done("HolyArrs is getting the new copy. The old one stays until then. You can follow it under Requests, at the top of finmax.")
                        }
                    }, wide.focusRequester(first), icon = Ic.Download)
                    PopoverItem("Keep the old copy", ::back, wide)
                }
                is Step.Done -> {
                    PanelText(s.text)
                    PopoverItem("Close", onClose, wide.focusRequester(first), icon = Ic.Check)
                }
            }
        }
    }
}

private const val SEARCHING = "Looking for other copies. This can take a minute or two. Nothing is requested until you pick one."

@Composable
internal fun PanelText(text: String, dim: Boolean = false) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = if (dim) Fm.TextDim else Fm.Text, modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp))

private fun Replacement.facts() = listOfNotNull(readableSize(size).takeIf { size > 0 }, seeders?.let { "$it seeders listed" }, source).joinToString("  ·  ")
