package com.mindunlock.app.data.repository

import java.io.IOException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Response

/** Cancel the socket even while the IO worker is blocked reading a response body. */
internal suspend fun <T> Call.readCancellable(read: suspend (Response) -> T): T = withContext(Dispatchers.IO) {
    val worker = currentCoroutineContext()
    val watcher = launch(Dispatchers.Unconfined, start = CoroutineStart.UNDISPATCHED) {
        try {
            awaitCancellation()
        } finally {
            if (!worker.isActive) this@readCancellable.cancel()
        }
    }
    try {
        worker.ensureActive()
        execute().use { response ->
            worker.ensureActive()
            read(response)
        }
    } catch (e: IOException) {
        worker.ensureActive()
        throw e
    } finally {
        watcher.cancel()
    }
}
