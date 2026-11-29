package com.heybuddy.server.process

import org.slf4j.LoggerFactory
import java.io.File
import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.concurrent.thread

/** [exitCode] is null when the process could not start or ran past its timeout. */
data class ProcessResult(
    val exitCode: Int?,
    val output: String
) {
    val ok get() = exitCode == 0

    companion object {
        val NOT_RUN = ProcessResult(exitCode = null, output = "")
    }
}

/** Every process Hey Buddy starts goes through here, so each one has a timeout and none can hang the app. */
open class ProcessRunner {

    private val logger = LoggerFactory.getLogger(ProcessRunner::class.java)

    open fun run(
        command: List<String>,
        timeoutMillis: Long,
        environment: Map<String, String> = emptyMap(),
        workingDir: File? = null
    ): ProcessResult {
        val process = try {
            ProcessBuilder(command)
                .redirectErrorStream(true)
                .apply { workingDir?.let { directory(it) } }
                .apply { environment().putAll(environment) }
                .start()
        } catch (e: IOException) {
            logger.debug("{} could not start: {}", command.first(), e.message)
            return ProcessResult.NOT_RUN
        }
        process.outputStream.close()

        // Read on a helper thread: a child that keeps the pipe open (adb's server) would block a plain readText.
        val output = CompletableFuture<String>()
        thread(isDaemon = true, name = "process-output") {
            output.complete(runCatching { process.inputStream.bufferedReader().readText() }.getOrDefault(""))
        }
        val finished = try {
            process.waitFor(timeoutMillis, TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
        if (!finished) {
            process.destroyForcibly()
            logger.warn("{} timed out after {} ms", File(command.first()).name, timeoutMillis)
            return ProcessResult(exitCode = null, output = output.getNow("").orEmpty())
        }
        val text = try {
            output.get(OUTPUT_GRACE_MILLIS, TimeUnit.MILLISECONDS)
        } catch (_: TimeoutException) {
            ""
        }
        return ProcessResult(exitCode = process.exitValue(), output = text)
    }

    /** Fire and forget, for `open <url>` and the like. */
    open fun launch(command: List<String>): Boolean {
        return run(command = command, timeoutMillis = LAUNCH_TIMEOUT_MILLIS).ok
    }

    /** A long-running process whose output arrives line by line. The caller must destroy it. */
    open fun stream(command: List<String>, onLine: (String) -> Unit): Process? {
        val process = try {
            ProcessBuilder(command).redirectErrorStream(true).start()
        } catch (e: IOException) {
            logger.debug("{} could not start: {}", command.first(), e.message)
            return null
        }
        process.outputStream.close()
        thread(isDaemon = true, name = "process-lines") {
            runCatching { process.inputStream.bufferedReader().forEachLine(onLine) }
        }
        return process
    }

    companion object {
        private const val OUTPUT_GRACE_MILLIS = 1_000L
        private const val LAUNCH_TIMEOUT_MILLIS = 10_000L
    }
}

object Executables {

    /** First executable among [candidates], then on PATH. Apps opened from Finder get a short PATH, hence the candidates. */
    fun find(name: String, candidates: List<String>): String? {
        val onPath = System.getenv("PATH").orEmpty()
            .split(File.pathSeparator)
            .filter { it.isNotBlank() }
            .map { "$it/$name" }
        return (candidates + onPath).firstOrNull { path ->
            val file = File(path)
            file.isFile && file.canExecute()
        }
    }
}

object ShellQuote {

    /** Single-quoted for sh, bash and zsh: nothing inside is expanded. */
    fun quote(text: String): String = "'" + text.replace("'", "'\\''") + "'"
}
