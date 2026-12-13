package com.carmore.app

import java.io.File
import java.io.IOException

/** Same-directory replacement lets the UI and :diplay read a complete settings snapshot. */
internal fun writePrivateSnapshot(target: File, value: String) {
    val pending = File.createTempFile("carmore-settings-", ".tmp", target.parentFile)
    try {
        pending.outputStream().use {
            it.write(value.toByteArray(Charsets.UTF_8))
            it.fd.sync()
        }
        if (!pending.renameTo(target)) throw IOException("Cannot save ${target.name}")
    } finally {
        pending.delete()
    }
}
