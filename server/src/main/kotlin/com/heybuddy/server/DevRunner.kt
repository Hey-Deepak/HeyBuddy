package com.heybuddy.server

import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files

private const val NO_USB_ENV = "HEYBUDDY_NO_USB"

/**
 * Dev only (`./gradlew :server:runDev`): the server without the Mac app, so the phone side can be tested.
 * Uses a throwaway data dir and prints the pairing link, which the real app never does.
 */
fun main() {
    System.setProperty("logback.configurationFile", "heybuddy/logback-dev.xml")
    val dataDir = System.getenv(MacPaths.DATA_DIR_ENV)?.takeIf { it.isNotBlank() }?.let(::File)
        ?: Files.createTempDirectory("heybuddy-dev").toFile()
    val paths = MacPaths(home = File(System.getProperty("user.home")), dataDir = dataDir)
    // HEYBUDDY_NO_USB=1 leaves every adb device alone (no `adb reverse`).
    val server = HeyBuddyServer(paths = paths, usbEnabled = System.getenv(NO_USB_ENV).isNullOrBlank())
    Runtime.getRuntime().addShutdownHook(Thread { server.stop() })

    server.start()
    println("Hey Buddy dev server: ${server.status.value}, data dir $dataDir")

    runBlocking {
        launch {
            server.pairing.filterNotNull().map { it.link.toUri() to it.text }.distinctUntilChanged().collect { (link, code) ->
                println("Pairing code: $code")
                println("Pairing link: $link")
            }
        }
        launch {
            server.paired.collect { println("Paired: ${it.name} (${it.platform}), id ${it.id}") }
        }
    }
}
