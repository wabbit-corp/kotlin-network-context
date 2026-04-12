package one.wabbit.networkcontext.util

import java.nio.charset.Charset
import java.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import one.wabbit.exec.Exec
import one.wabbit.exec.ExecError
import one.wabbit.exec.ExecOutcome
import one.wabbit.exec.ExecSpec
import one.wabbit.exec.TextEncoding
import one.wabbit.exec.execBlockingOutcome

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
    private val textEncoding: TextEncoding = TextEncoding.Named(charset.name())

    private val captureSpec =
        ExecSpec.SinkSpec.Capture(
            maxBytes = 4 * 1024 * 1024,
            keep = ExecSpec.Keep.Head,
            overflow = ExecSpec.OverflowPolicy.DrainAndTruncate,
        )

    fun run(vararg command: String, timeout: Duration? = null): CommandResult =
        run(command.toList(), timeout)

    fun run(command: List<String>, timeout: Duration? = null): CommandResult {
        val spec =
            ExecSpec(
                argv = command,
                stdout = ExecSpec.StdoutSpec.Pipe(captureSpec),
                stderr = ExecSpec.StderrSpec.Pipe(captureSpec),
                timeout = (timeout ?: defaultTimeout).toMillis().milliseconds,
            )

        return when (val outcome = Exec.execBlockingOutcome(spec)) {
            is ExecOutcome.Success ->
                CommandResult(
                    command = command,
                    exitCode = outcome.result.exitCode.value,
                    stdout = outcome.result.stdout?.text(textEncoding) ?: "",
                    stderr = outcome.result.stderr?.text(textEncoding) ?: "",
                    timedOut = false,
                )

            is ExecOutcome.Failure -> failureResult(command, outcome.error)
        }
    }

    private fun failureResult(command: List<String>, error: ExecError): CommandResult =
        when (error) {
            is ExecError.TimedOut ->
                CommandResult(
                    command = command,
                    exitCode = null,
                    stdout = error.captures?.stdout?.text(textEncoding) ?: "",
                    stderr = error.captures?.stderr?.text(textEncoding) ?: "",
                    timedOut = true,
                )

            else ->
                CommandResult(
                    command = command,
                    exitCode = null,
                    stdout = error.captures?.stdout?.text(textEncoding) ?: "",
                    stderr = error.captures?.stderr?.text(textEncoding)
                        ?: error.cause?.toString()
                        ?: error.message,
                    timedOut = false,
                )
        }
}
