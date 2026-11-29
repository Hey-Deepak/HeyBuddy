package com.heybuddy.mac.platform

import java.awt.Desktop
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.awt.desktop.AppReopenedListener
import java.io.File
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.file.StandardOpenOption

object Clipboard {

    fun copy(text: String) {
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
    }
}

/** Holds a lock on a file in the data dir for the app's lifetime; the OS drops it if the app dies. */
class SingleInstance private constructor(
    private val channel: FileChannel,
    private val lock: FileLock
) {

    fun release() {
        runCatching { lock.release() }
        runCatching { channel.close() }
    }

    companion object {
        /** Null when another Hey Buddy already holds it. */
        fun acquire(lockFile: File): SingleInstance? {
            val channel = FileChannel.open(lockFile.toPath(), StandardOpenOption.CREATE, StandardOpenOption.WRITE)
            val lock = try {
                channel.tryLock()
            } catch (_: OverlappingFileLockException) {
                null
            }
            if (lock == null) {
                channel.close()
                return null
            }
            return SingleInstance(channel, lock)
        }
    }
}

/** Clicking the Dock icon while the window is hidden brings it back, as Mac apps do. */
fun onDockIconClicked(show: () -> Unit) {
    if (!Desktop.isDesktopSupported()) return
    val desktop = Desktop.getDesktop()
    if (desktop.isSupported(Desktop.Action.APP_EVENT_REOPENED)) {
        desktop.addAppEventListener(AppReopenedListener { show() })
    }
}
