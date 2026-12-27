package io.github.jack4b.lekkos.diagnostics

import java.time.Instant

/** Bufor cykliczny ostatnich błędów. Zostaje w pamięci; na dysk trafia tylko razem z awarią. */
class DiagnosticsLog(private val capacity: Int = 200) {
    private val lines = ArrayDeque<String>(capacity)

    @Synchronized
    fun add(tag: String, message: String) {
        if (lines.size == capacity) lines.removeFirst()
        lines.addLast("${Instant.now()} [$tag] $message")
    }

    @Synchronized
    fun dump(): String = lines.joinToString("\n")
}
