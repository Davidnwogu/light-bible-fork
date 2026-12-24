package com.lightbible.reader.data

import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** Writes beside [destination] and renames, so a reader never sees a partial file. */
internal fun atomicWrite(destination: File, text: String) {
    val directory = checkNotNull(destination.parentFile)
    if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Cannot create directory")
    val temporary = File.createTempFile(".pending-", ".tmp", directory)
    try {
        FileOutputStream(temporary).use { stream ->
            stream.write(text.toByteArray(Charsets.UTF_8))
            stream.fd.sync()
        }
        // Same-filesystem rename is atomic on Android/Linux; never delete the old file first.
        if (!temporary.renameTo(destination)) throw IOException("Cannot commit file")
    } finally {
        temporary.delete()
    }
}
