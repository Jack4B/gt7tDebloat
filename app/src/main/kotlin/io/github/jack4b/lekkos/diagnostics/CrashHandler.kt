package io.github.jack4b.lekkos.diagnostics

import java.io.File
import java.io.IOException

/** Zapisuje ślad awarii w pamięci prywatnej aplikacji i oddaje sterowanie systemowi. */
class CrashHandler(
    private val directory: File,
    private val log: DiagnosticsLog,
    private val next: Thread.UncaughtExceptionHandler?,
) : Thread.UncaughtExceptionHandler {

    override fun uncaughtException(thread: Thread, error: Throwable) {
        try {
            directory.mkdirs()
            File(directory, SEEN).delete()
            // Surowy zapis nie opuszcza telefonu; anonimizacja następuje przy eksporcie.
            File(directory, FILE).writeText(
                "Wątek: ${thread.name}\n${error.stackTraceToString().take(MAX_TRACE)}\n\n${log.dump()}",
            )
        } catch (_: IOException) {
            // Brak miejsca na dysku nie może zasłonić właściwej awarii.
        } finally {
            next?.uncaughtException(thread, error)
        }
    }

    companion object {
        private const val FILE = "last-crash.txt"
        private const val SEEN = "last-crash.seen"
        private const val MAX_TRACE = 64 * 1024

        fun lastCrash(directory: File): String? = File(directory, FILE).takeIf { it.isFile }?.readText()

        fun hasUnseenCrash(directory: File): Boolean = File(directory, FILE).isFile && !File(directory, SEEN).exists()

        /** Przestaje przypominać o awarii, ale zostawia ją dla kolejnych raportów. */
        fun markSeen(directory: File) {
            if (File(directory, FILE).isFile) File(directory, SEEN).createNewFile()
        }
    }
}
