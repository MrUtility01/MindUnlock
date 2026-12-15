package com.mindunlock.app

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import kotlin.math.roundToInt

internal fun readingOffset(pixels: Int, extent: Int, newExtent: Int): Int {
    if (newExtent <= 0 || extent <= 0 || extent == Int.MAX_VALUE) return 0
    return (pixels.coerceIn(0, extent).toDouble() / extent * newExtent).roundToInt()
}

// Only two integers are retained. The item body and any private annotations stay out of the bundle.
private class ReadingPosition(val pixels: Int = 0, val extent: Int = 0) {
    val scroll = ScrollState(0)
    var pending = pixels > 0 && extent > 0

    companion object {
        val saver = listSaver<ReadingPosition, Int>(
            save = {
                if (it.pending || it.scroll.maxValue == Int.MAX_VALUE) listOf(it.pixels, it.extent)
                else listOf(it.scroll.value, it.scroll.maxValue)
            },
            restore = { ReadingPosition(it[0], it[1]) }
        )
    }
}

@Composable
internal fun rememberReadingScroll(uid: String): ScrollState {
    val state = rememberSaveable(uid, saver = ReadingPosition.saver) { ReadingPosition() }
    LaunchedEffect(state) {
        if (state.pending) {
            val bound = snapshotFlow { state.scroll.maxValue }.first { it in 1 until Int.MAX_VALUE }
            state.scroll.scrollTo(readingOffset(state.pixels, state.extent, bound))
            state.pending = false
        }
    }
    return state.scroll
}
