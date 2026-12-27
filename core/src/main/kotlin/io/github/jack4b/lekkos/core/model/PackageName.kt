package io.github.jack4b.lekkos.core.model

import kotlinx.serialization.Serializable

/**
 * Nazwa pakietu, która przeszła walidację. Nie da się utworzyć instancji z tekstem zawierającym
 * spacje, średniki, myślniki itp., więc każda komenda zbudowana z tego typu jest z definicji
 * wolna od wstrzyknięć i od udawanych opcji (`--user`, `-k`).
 */
@Serializable
@JvmInline
value class PackageName(val value: String) : Comparable<PackageName> {
    init {
        require(isValid(value)) { "Niedozwolona nazwa pakietu: ${value.take(80)}" }
    }

    override fun compareTo(other: PackageName): Int = value.compareTo(other.value)

    override fun toString(): String = value

    companion object {
        private const val MAX_LENGTH = 223
        private val PATTERN = Regex("^[a-zA-Z0-9._]+$")

        // matches(), nie find(): `$` w Javie dopuszcza końcowy znak nowej linii.
        fun isValid(raw: String): Boolean = raw.length in 1..MAX_LENGTH && PATTERN.matches(raw)

        fun parse(raw: String): PackageName? = if (isValid(raw)) PackageName(raw) else null
    }
}
