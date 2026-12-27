package io.github.jack4b.lekkos.core.shell

data class ShellResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val timedOut: Boolean = false,
    val truncated: Boolean = false,
) {
    val ok: Boolean get() = exitCode == 0 && !timedOut

    /** `pm` potrafi zgłosić błąd na dowolnym z dwóch strumieni. */
    val combined: String get() = listOf(stdout, stderr).filter { it.isNotBlank() }.joinToString("\n").trim()
}

/** Shizuku zniknęło (zatrzymane, zabite, cofnięta zgoda) albo jeszcze nie jest gotowe. */
class ShellUnavailableException(message: String, cause: Throwable? = null) : Exception(message, cause)

fun interface ShellRunner {
    /** @throws ShellUnavailableException gdy nie ma połączenia z usługą. */
    suspend fun run(command: ShellCommand): ShellResult
}
