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
import com.finmax.holyarrs.CleanupOffer
import com.finmax.ui.theme.Fm
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

val CleanupWidth = 390.dp

/** "Watched and gone": what deleting would take, with Keep focused. Only Delete deletes. */
@Composable
fun CleanupPanel(offer: CleanupOffer, onClosed: () -> Unit) {
    val app = FinmaxApp.instance
    val scope = rememberCoroutineScope()
    val keep = remember { FocusRequester() }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var undo by remember { mutableStateOf(emptyList<Int>()) }
    fun close() {
        if (busy) return
        app.holyArrs.offers.remove(offer)
        onClosed()
    }
    BackHandler { close() }
    LaunchedEffect(Unit) { delay(30); runCatching { keep.requestFocus() } }
    Popover("Free up space?", CleanupWidth) {
        // The padding keeps a focused row's grown pill inside the scroller's clip.
        Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
            Column(Modifier.padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("You finished ${offer.what}.", style = MaterialTheme.typography.titleMedium)
                Text(
                    listOfNotNull(offer.size, if (offer.fileCount == 1) "1 file" else "${offer.fileCount} files").joinToString("  ·  "),
                    style = MaterialTheme.typography.headlineSmall, color = Fm.Accent,
                )
                offer.warning?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Fm.Error) }
                Text(offer.afterwards, style = MaterialTheme.typography.bodyMedium, color = Fm.TextDim)
                if (offer.staying > 0) Text(
                    "${if (offer.staying == 1) "1 other file stays" else "${offer.staying} other files stay"}: HolyArrs didn't add ${if (offer.staying == 1) "it" else "them"}.",
                    style = MaterialTheme.typography.bodyMedium, color = Fm.TextDim,
                )
                result?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Fm.Text) }
            }
            Column(Modifier.padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // The same button throughout, so the focus never moves by itself onto Delete.
                PopoverItem(if (result == null) "Keep" else "Close", ::close, Modifier.fillMaxWidth().focusRequester(keep), icon = Ic.Check)
                if (result == null) {
                    PopoverItem(if (busy) "Deleting…" else "Delete" + offer.size?.let { " $it" }.orEmpty(), {
                        if (!busy) {
                            busy = true
                            scope.launch {
                                result = runCatching { undo = app.holyArrs.delete(offer); "Deleted. It leaves Jellyfin shortly." }
                                    .getOrElse { "Not deleted: ${friendlyError(it)}" }
                                busy = false
                                runCatching { keep.requestFocus() }
                            }
                        }
                    }, Modifier.fillMaxWidth(), icon = Ic.Delete)
                    PopoverItem("Don't ask again", {
                        if (!busy) { app.settings.update { it.copy(offerCleanup = false) }; app.holyArrs.offers.clear(); close() }
                    }, Modifier.fillMaxWidth())
                } else if (undo.isNotEmpty()) PopoverItem(if (busy) "Restoring…" else "Undo", {
                    if (!busy) {
                        busy = true
                        scope.launch {
                            runCatching { app.holyArrs.restore(undo) }
                                .onSuccess { result = "Restored. If it is missing from Jellyfin, it returns with the next library scan."; runCatching { keep.requestFocus() }; undo = emptyList() }
                                .onFailure { result = friendlyError(it) }
                            busy = false
                        }
                    }
                }, Modifier.fillMaxWidth(), icon = Ic.Undo)
            }
        }
    }
}
