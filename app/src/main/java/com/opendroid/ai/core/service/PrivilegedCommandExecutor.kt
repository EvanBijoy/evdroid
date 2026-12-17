package com.opendroid.ai.core.service

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

enum class CommandBackend {
    ROOT,
    APP_SHELL,
    UNAVAILABLE
}

data class CommandExecutionResult(
    val backend: CommandBackend,
    val exitCode: Int,
    val stdout: String,
    val stderr: String
)

@Singleton
class PrivilegedCommandExecutor @Inject constructor() {

    suspend fun execute(command: String): CommandExecutionResult = withContext(Dispatchers.IO) {
        require(command.isNotBlank()) { "Command must not be empty" }
        require(command.length <= MAX_COMMAND_LENGTH) { "Command is too long" }

        when (val backend = selectBackend()) {
            CommandBackend.ROOT -> runProcess(arrayOf("su", "-c", command), backend)
            CommandBackend.APP_SHELL -> runProcess(arrayOf("sh", "-c", command), backend)
            CommandBackend.UNAVAILABLE -> CommandExecutionResult(
                backend = backend,
                exitCode = -1,
                stdout = "",
                stderr = "No command execution backend is available"
            )
        }
    }

    fun status(): Map<String, String> = mapOf(
        "backend" to selectBackend().name,
        "root" to if (rootAvailable) "available" else "unavailable"
    )

    fun startShell(): Pair<CommandBackend, Process> = when (val backend = selectBackend()) {
        CommandBackend.ROOT -> backend to ProcessBuilder("su").redirectErrorStream(true).start()
        CommandBackend.APP_SHELL -> backend to ProcessBuilder("sh").redirectErrorStream(true).start()
        CommandBackend.UNAVAILABLE -> error("No command execution backend is available")
    }

    private fun selectBackend(): CommandBackend = when {
        rootAvailable -> CommandBackend.ROOT
        appShellAvailable() -> CommandBackend.APP_SHELL
        else -> CommandBackend.UNAVAILABLE
    }

    private val rootAvailable: Boolean by lazy {
        try {
            val process = ProcessBuilder("su", "-c", "id").start()
            try {
                process.inputStream.close()
                process.errorStream.close()
                val completed = process.waitFor(ROOT_PROBE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                completed && process.exitValue() == 0
            } finally {
                process.destroyForcibly()
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun appShellAvailable(): Boolean = try {
        val process = ProcessBuilder("sh", "-c", "true").start()
        try {
            process.waitFor(ROOT_PROBE_TIMEOUT_SECONDS, TimeUnit.SECONDS) &&
                process.exitValue() == 0
        } finally {
            process.destroyForcibly()
        }
    } catch (_: Throwable) {
        false
    }

    private fun runProcess(command: Array<String>, backend: CommandBackend): CommandExecutionResult =
        readProcess(ProcessBuilder(*command).start(), backend)

    private fun readProcess(process: Process, backend: CommandBackend): CommandExecutionResult {
        val stdout = StringBuilder()
        val stderr = StringBuilder()
        val stdoutThread = Thread { readLimited(process.inputStream, stdout) }
        val stderrThread = Thread { readLimited(process.errorStream, stderr) }
        stdoutThread.start()
        stderrThread.start()
        val completed = process.waitFor(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        if (!completed) process.destroyForcibly()
        stdoutThread.join(OUTPUT_JOIN_TIMEOUT_MS)
        stderrThread.join(OUTPUT_JOIN_TIMEOUT_MS)
        return CommandExecutionResult(
            backend,
            if (completed) process.exitValue() else TIMEOUT_EXIT_CODE,
            stdout.toString(),
            if (completed) stderr.toString() else "${stderr}Command timed out"
        )
    }

    private fun readLimited(stream: java.io.InputStream, output: StringBuilder) {
        val buffer = ByteArray(8192)
        var remaining = MAX_OUTPUT_BYTES
        stream.use {
            while (remaining > 0) {
                val count = it.read(buffer, 0, minOf(buffer.size, remaining))
                if (count < 0) break
                output.append(String(buffer, 0, count, Charsets.UTF_8))
                remaining -= count
            }
        }
    }

    private companion object {
        const val TAG = "PrivilegedCommandExecutor"
        const val MAX_COMMAND_LENGTH = 4096
        const val MAX_OUTPUT_BYTES = 64 * 1024
        const val COMMAND_TIMEOUT_SECONDS = 30L
        const val ROOT_PROBE_TIMEOUT_SECONDS = 3L
        const val OUTPUT_JOIN_TIMEOUT_MS = 1000L
        const val TIMEOUT_EXIT_CODE = 124
    }
}
