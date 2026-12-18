package com.mindunlock.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*

/** A new key drops the previous page synchronously, including any previous failure. */
@Composable
internal fun <T : Any> studyState(vararg inputs: Any?, debounce: Boolean = false, source: () -> Flow<T>): T? =
    key(inputs.toList()) {
        var attempt by remember { mutableIntStateOf(0) }
        key(attempt) {
            val stream = remember {
                source().onStart { if (debounce) delay(250) }
                    .map { Result.success(it) }.catch { emit(Result.failure(it)) }
            }
            val result by stream.collectAsStateWithLifecycle(initialValue = null)
            if (result == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (result?.isFailure == true) {
                TextButton(onClick = { attempt++ }) { Text("بارگذاری انجام نشد. تلاش دوباره") }
            }
            result?.getOrNull()
        }
    }

@Composable
internal fun PageButtons(page: Int, more: Boolean, change: (Int) -> Unit) {
    if (page == 0 && !more) return
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onClick = { change((page - 1).coerceAtLeast(0)) }, enabled = page > 0) { Text("قبلی") }
        Text(PersianDate.toPersianDigits("صفحهٔ ${page + 1}"), Modifier.padding(top = 12.dp))
        TextButton(onClick = { change(page + 1) }, enabled = more) { Text("بعدی") }
    }
}
