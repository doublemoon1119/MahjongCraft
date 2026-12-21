package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** 每次自解壓串流讀取的位元組數。 */
private const val READ_BUFFER_BYTES = 16 * 1024

internal actual suspend fun gzip(bytes: ByteArray): ByteArray {
    val output = ByteArrayOutputStream()
    GZIPOutputStream(output).use { it.write(bytes) }
    return output.toByteArray()
}

internal actual suspend fun inflateGzip(stored: ByteArray, maximumBytes: Int): GunzipResult {
    val output = ByteArrayOutputStream(minOf(maximumBytes, READ_BUFFER_BYTES))
    try {
        GZIPInputStream(ByteArrayInputStream(stored)).use { input ->
            val buffer = ByteArray(READ_BUFFER_BYTES)
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = input.read(buffer)
                if (read < 0) break
                if (output.size().toLong() + read > maximumBytes) return GunzipResult.TooLarge
                output.write(buffer, 0, read)
            }
        }
    } catch (error: IOException) {
        return GunzipResult.Unreadable(error)
    }
    return GunzipResult.Restored(output.toByteArray())
}
