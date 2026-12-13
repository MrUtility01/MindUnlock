package com.mindunlock.app

import java.io.FilterInputStream
import java.io.InputStream
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.ensureActive

/** Includes the one-byte probe for oversized responses of unknown length. */
internal class BoundedInput(
    source: InputStream,
    private val context: CoroutineContext,
    private val limit: Long,
    private val error: String
) : FilterInputStream(source) {
    var consumed = 0L
        private set
    var ceiling = limit
        set(value) {
            require(value in consumed..limit) { error }
            field = value
        }

    override fun read(buffer: ByteArray, off: Int, len: Int): Int {
        context.ensureActive()
        val n = super.read(buffer, off, minOf(len.toLong(), ceiling + 1 - consumed).toInt())
        if (n > 0) consumed += n
        require(consumed <= ceiling) { error }
        return n
    }

    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 255
    }
}
