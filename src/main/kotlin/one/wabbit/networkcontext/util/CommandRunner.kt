package one.wabbit.networkcontext.util

import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.time.Duration
import java.util.concurrent.TimeUnit

data class CommandResult(
    val command: List<String>,
    val exitCode: Int?,
    val stdout: String,
    val stderr: String,
    val timedOut: Boolean
)

class CommandRunner(
    private val defaultTimeout: Duration = Duration.ofSeconds(4),
    // On Windows especially, stdout/stderr may not be UTF-8. Default charset is a safer baseline.
    private val charset: Charset = Charset.defaultCharset()
) {
    fun run(vararg command: String, timeout: Duration? = null): CommandResult =
        run(command.toList(), timeout)

    fun run(command: List<String>, timeout: Duration? = null): CommandResult {
        val pb = ProcessBuilder(command)
        pb.redirectErrorStream(false)

        val process = try {
            pb.start()
        } catch (e: Exception) {
            return CommandResult(command, exitCode = null, stdout = "", stderr = e.toString(), timedOut = false)
        }

        val out = ByteArrayOutputStream()
        val err = ByteArrayOutputStream()

        val outThread = Thread {
            process.inputStream.use { it.copyTo(out) }
        }.apply { isDaemon = true; start() }

        val errThread = Thread {
            process.errorStream.use { it.copyTo(err) }
        }.apply { isDaemon = true; start() }

        val to = timeout ?: defaultTimeout
        val finished = process.waitFor(to.toMillis(), TimeUnit.MILLISECONDS)
        val timedOut = !finished

        val exitCode = if (finished) process.exitValue() else null
        if (timedOut) {
            // Best-effort: kill it.
            process.destroy()
            process.destroyForcibly()
        }

        // Give IO threads a moment to flush.
        outThread.join(200)
        errThread.join(200)

        return CommandResult(
            command = command,
            exitCode = exitCode,
            stdout = out.toString(charset),
            stderr = err.toString(charset),
            timedOut = timedOut
        )
    }
}
