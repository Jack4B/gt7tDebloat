package io.github.jack4b.lekkos.shizuku

import android.os.ParcelFileDescriptor
import android.os.Process
import io.github.jack4b.lekkos.core.shell.CommandPolicy
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/**
 * Działa w osobnym procesie z UID powłoki (2000), uruchamianym przez Shizuku. Nie ufa aplikacji:
 * każdą komendę jeszcze raz sprawdza [CommandPolicy] i uruchamia bez pośrednictwa `sh`.
 */
class RemoteShellService : IRemoteShell.Stub() {

    override fun destroy() {
        exitProcess(0)
    }

    override fun uid(): Int = Process.myUid()

    override fun run(
        argv: Array<out String>,
        stdout: ParcelFileDescriptor,
        stderr: ParcelFileDescriptor,
        timeoutMs: Long,
    ): Int = stdout.use { out ->
        stderr.use { err ->
            val verdict = CommandPolicy.check(argv.toList())
            if (verdict is CommandPolicy.Verdict.Rejected) {
                err.write(verdict.reason)
                return EXIT_REJECTED
            }
            val process = try {
                ProcessBuilder(*argv).start()
            } catch (e: IOException) {
                err.write(e.message.orEmpty())
                return EXIT_NOT_STARTED
            }
            process.outputStream.close()
            // Oba strumienie muszą być opróżniane jednocześnie. Czytanie ich po kolei blokuje proces,
            // gdy zapełni bufor tego, którego nikt jeszcze nie czyta.
            val pumps = listOf(
                thread(name = "stdout") { pump(process.inputStream, out, process) },
                thread(name = "stderr") { pump(process.errorStream, err, process) },
            )
            val finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
            if (!finished) process.destroyForcibly()
            pumps.forEach { it.join(PUMP_GRACE_MS) }
            if (finished) process.exitValue() else EXIT_TIMEOUT
        }
    }

    private fun pump(source: InputStream, target: ParcelFileDescriptor, process: java.lang.Process) {
        try {
            source.use { input ->
                ParcelFileDescriptor.AutoCloseOutputStream(target.dup()).use { input.copyTo(it, BUFFER) }
            }
        } catch (_: IOException) {
            // Aplikacja przestała czytać (np. została zamknięta), więc wynik nikomu się już nie przyda.
            process.destroy()
        }
    }

    private fun ParcelFileDescriptor.write(text: String) {
        try {
            ParcelFileDescriptor.AutoCloseOutputStream(dup()).use { it.write(text.toByteArray()) }
        } catch (_: IOException) {
            // Druga strona już zamknęła potok; kod wyjścia i tak niesie informację o błędzie.
        }
    }

    companion object {
        const val EXIT_TIMEOUT = -1001
        const val EXIT_REJECTED = -1002
        const val EXIT_NOT_STARTED = -1003
        private const val BUFFER = 64 * 1024
        private const val PUMP_GRACE_MS = 3_000L
    }
}
