package com.finmax.data

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.finmax.ui.components.ScreenState
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.UserItemDataDto
import java.util.UUID

/**
 * The newest watched state, position and My List mark of every title that changed since finmax opened.
 * Pages keep the items they loaded; what they show about them comes from here ([live]), so a change made
 * anywhere is on every page at once. Lists whose contents depend on it load again quietly ([SyncOnChange]).
 */
object LiveItems {
    private class Known(val data: UserItemDataDto, val at: Long)

    private val known = mutableStateMapOf<UUID, Known>()

    /** Grows whenever something changed that can move titles in or out of a list. */
    var changes by mutableIntStateOf(0)
        private set

    fun of(item: BaseItemDto): UserItemDataDto? = known[item.id]?.data ?: item.userData

    fun known(id: UUID): UserItemDataDto? = known[id]?.data

    fun put(id: UUID, data: UserItemDataDto) { known[id] = Known(data, now()) }

    /** Just loaded from the server: newer than what is known, unless it was asked for before that change. */
    fun loaded(items: List<BaseItemDto>, askedAt: Long) {
        for (item in items) {
            val k = known[item.id] ?: continue
            val data = item.userData ?: continue
            if (k.at < askedAt && k.data != data) known[item.id] = Known(data, askedAt)
        }
    }

    fun changed() { changes++ }

    /** Another profile: nothing known belongs to it. */
    fun clear() { known.clear(); changes++ }

    fun now() = android.os.SystemClock.uptimeMillis()
}

fun FilterChoice.keeps(d: UserItemDataDto?): Boolean = when (this) {
    FilterChoice.ALL -> true
    FilterChoice.UNWATCHED -> d?.played != true
    FilterChoice.WATCHED -> d?.played == true
    FilterChoice.FAVORITES -> d?.isFavorite == true
    FilterChoice.IN_PROGRESS -> (d?.playbackPositionTicks ?: 0) > 0
}

/** This item with its newest watched state, position and My List mark. */
@Composable
fun BaseItemDto.live(): BaseItemDto {
    val data = LiveItems.of(this)
    return remember(this, data) { if (data === userData) this else copy(userData = data) }
}

/** Runs [sync] when something changed since this page loaded or last synced, also while it was covered. */
@Composable
fun SyncOnChange(state: ScreenState, sync: () -> Unit) {
    val n = LiveItems.changes
    LaunchedEffect(n) {
        if (state.synced != n) { state.synced = n; sync() }
    }
}
