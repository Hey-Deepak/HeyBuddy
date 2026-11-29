package com.heybuddy.server.setup

import com.heybuddy.server.process.ShellQuote
import java.io.File

/**
 * `heybuddy` in the app's bin dir: runs the CLI jars bundled in the app with the app's own Java,
 * falling back to `$JAVA_HOME` or `java` when the app's runtime isn't there (a dev run).
 */
class CliLauncher(
    val file: File,
    private val java: File,
    private val jarsDir: File
) {

    fun render(): String {
        val appJava = ShellQuote.quote(java.absolutePath)
        val jars = ShellQuote.quote(jarsDir.absolutePath)
        return """
            |#!/bin/sh
            |# Hey Buddy's heybuddy command. Written by the Hey Buddy app; setup rewrites it when the app moves.
            |java=$appJava
            |if [ ! -x "${'$'}java" ]; then
            |  if [ -n "${'$'}JAVA_HOME" ] && [ -x "${'$'}JAVA_HOME/bin/java" ]; then java="${'$'}JAVA_HOME/bin/java"; else java=java; fi
            |fi
            |jars=$jars
            |if [ ! -d "${'$'}jars" ]; then
            |  echo "heybuddy: the Hey Buddy app moved. Open it once to fix this command." >&2
            |  exit 1
            |fi
            |exec "${'$'}java" -cp "${'$'}jars/*" $MAIN_CLASS "${'$'}@"
            |""".trimMargin()
    }

    companion object {
        const val NAME = "heybuddy"
        private const val MAIN_CLASS = "com.heybuddy.cli.MainKt"

        /** Null when this build carries no CLI jars (the dev server). */
        fun bundled(binDir: File, jarsDir: File?): CliLauncher? {
            if (jarsDir == null || !jarsDir.isDirectory) return null
            val java = File(System.getProperty("java.home"), "bin/java")
            return CliLauncher(file = File(binDir, NAME), java = java, jarsDir = jarsDir)
        }
    }
}
