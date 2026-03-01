package one.wabbit.networkcontext.providers.windows

import one.wabbit.networkcontext.util.CommandResult
import one.wabbit.networkcontext.util.CommandRunner
import java.time.Duration

internal object WindowsPowerShell {
    /**
     * Runs a PowerShell command using either `powershell` (Windows PowerShell)
     * or `pwsh` (PowerShell 7+) if available.
     */
    fun run(
        runner: CommandRunner,
        script: String,
        timeout: Duration = Duration.ofSeconds(3)
    ): CommandResult {
        // Try Windows PowerShell first.
        val ps = runner.run(
            "powershell",
            "-NoProfile",
            "-NonInteractive",
            "-Command",
            script,
            timeout = timeout
        )
        if (ps.exitCode != null) return ps

        // Fallback to PowerShell 7+.
        return runner.run(
            "pwsh",
            "-NoProfile",
            "-NonInteractive",
            "-Command",
            script,
            timeout = timeout
        )
    }
}
