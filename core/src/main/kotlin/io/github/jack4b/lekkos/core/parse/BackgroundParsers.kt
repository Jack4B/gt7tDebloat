package io.github.jack4b.lekkos.core.parse

import io.github.jack4b.lekkos.core.model.PackageName
import io.github.jack4b.lekkos.core.model.StandbyBucket

/** `dumpsys alarm` → sekcja „Alarm Stats”: ile razy pakiet wybudził telefon od startu systemu. */
object AlarmParser {
    private val header = Regex("""^\s*\S+?:([a-zA-Z0-9._]+)\s+\+\S+ running, (\d+) wakeups:?.*$""")

    fun parseWakeups(output: String): Map<PackageName, Int> {
        val result = HashMap<PackageName, Int>()
        output.lineSequence().forEach { line ->
            val match = header.matchEntire(line) ?: return@forEach
            val pkg = PackageName.parse(match.groupValues[1]) ?: return@forEach
            result.merge(pkg, match.groupValues[2].toInt(), Int::plus)
        }
        return result
    }
}

/** `dumpsys power` → aktywne w tej chwili częściowe blokady uśpienia, zliczone per UID. */
object PowerParser {
    private val lock = Regex("""^\s*PARTIAL_WAKE_LOCK\s.*\(uid=(\d+).*$""")
    private val workSource = Regex("""WorkSource\{(\d+)""")

    fun parsePartialWakelocks(output: String): Map<Int, Int> = output.lineSequence()
        .mapNotNull { line ->
            val owner = lock.matchEntire(line)?.groupValues?.get(1) ?: return@mapNotNull null
            // Blokadę często trzyma system w imieniu aplikacji — liczy się ona, nie system.
            (workSource.find(line)?.groupValues?.get(1) ?: owner).toInt()
        }
        .groupingBy { it }
        .eachCount()
}

data class DozeEntry(val pkg: PackageName, val kind: Kind) {
    enum class Kind { SYSTEM, USER }
}

data class DozeState(val deepState: String?, val enabled: Boolean?)

/** `dumpsys deviceidle [whitelist]` → stan Doze i biała lista. */
object DeviceIdleParser {
    fun parseWhitelist(output: String): List<DozeEntry> = output.lineSequence()
        .mapNotNull { line ->
            val parts = line.trim().split(',')
            if (parts.size < 2) return@mapNotNull null
            val kind = when (parts[0]) {
                // `system-excidle` obejmuje tylko tryb app idle i nie jest pełnym wyjątkiem z Doze.
                "system" -> DozeEntry.Kind.SYSTEM
                "user" -> DozeEntry.Kind.USER
                else -> return@mapNotNull null
            }
            PackageName.parse(parts[1])?.let { DozeEntry(it, kind) }
        }
        .distinctBy { it.pkg }
        .toList()

    fun parseState(output: String): DozeState = DozeState(
        deepState = Regex("""\bmState=(\w+)""").find(output)?.groupValues?.get(1),
        enabled = Regex("""\bmDeepEnabled=(true|false)""").find(output)?.groupValues?.get(1)?.toBoolean(),
    )
}

data class JobStats(val count: Int, val shortestPeriodMs: Long?)

/** `dumpsys jobscheduler` → zaplanowane zadania i najkrótszy cykl zadań okresowych. */
object JobParser {
    private val job = Regex("""^\s*JOB\s+(?:@\S+?@)?#\S+?/-?\d+:\s+\S+\s+(?:@\S+?@)?([a-zA-Z0-9._]+)/.*$""")
    private val periodic = Regex("""^\s*PERIODIC: interval=(\S+).*$""")

    fun parse(output: String): Map<PackageName, JobStats> {
        val counts = HashMap<PackageName, Int>()
        val periods = HashMap<PackageName, Long>()
        val seen = HashSet<String>()
        var current: PackageName? = null
        output.lineSequence().forEach { line ->
            job.matchEntire(line)?.let { match ->
                val pkg = PackageName.parse(match.groupValues[1])
                // To samo zadanie wraca w sekcjach „pending” i „active”; liczymy je raz.
                if (pkg != null && seen.add(line.trim())) {
                    counts.merge(pkg, 1, Int::plus)
                    current = pkg
                } else {
                    current = null
                }
                return@forEach
            }
            val pkg = current ?: return@forEach
            periodic.matchEntire(line)?.let { match ->
                DurationParser.parseMs(match.groupValues[1])?.let { periods.merge(pkg, it, ::minOf) }
            }
        }
        return counts.mapValues { (pkg, count) -> JobStats(count, periods[pkg]) }
    }
}

/** `dumpsys usagestats` → ile sekund aplikacja była na ekranie w najdłuższym z zapisanych okresów. */
object UsageParser {
    private val usage = Regex("""\bpackage=([a-zA-Z0-9._]+) totalTimeUsed="?([\d:]+)"?""")

    fun parseForegroundSeconds(output: String): Map<PackageName, Long> {
        val result = HashMap<PackageName, Long>()
        output.lineSequence().forEach { line ->
            val match = usage.find(line) ?: return@forEach
            val pkg = PackageName.parse(match.groupValues[1]) ?: return@forEach
            // Okresy (dzień, tydzień, miesiąc, rok) zachodzą na siebie, więc maksimum, a nie suma.
            result.merge(pkg, seconds(match.groupValues[2]), ::maxOf)
        }
        return result
    }

    /** `DateUtils.formatElapsedTime`: `MM:SS` albo `H:MM:SS`. */
    private fun seconds(text: String): Long = text.split(':').fold(0L) { sum, part -> sum * 60 + (part.toLongOrNull() ?: 0L) }
}

/** Format `TimeUtils.formatDuration`: `+1d2h3m4s5ms`. */
object DurationParser {
    private val format = Regex("""^[+-]?(?:(\d+)d)?(?:(\d+)h)?(?:(\d+)m(?!s))?(?:(\d+)s)?(?:(\d+)ms)?$""")

    fun parseMs(text: String): Long? {
        if (text.none(Char::isDigit)) return null
        val (d, h, m, s, ms) = (format.matchEntire(text) ?: return null).destructured
        fun part(value: String, unit: Long) = (value.toLongOrNull() ?: 0L) * unit
        return part(d, 86_400_000) + part(h, 3_600_000) + part(m, 60_000) + part(s, 1_000) + part(ms, 1)
    }
}

object PolicyParser {
    private val bucketLine = Regex("""^\s*([a-zA-Z0-9._]+):\s*(\d+)\s*$""")

    /** `am get-standby-bucket` bez pakietu: `com.foo: 10` w każdym wierszu. */
    fun parseBuckets(output: String): Map<PackageName, StandbyBucket> = output.lineSequence()
        .mapNotNull { line ->
            val match = bucketLine.matchEntire(line) ?: return@mapNotNull null
            val pkg = PackageName.parse(match.groupValues[1]) ?: return@mapNotNull null
            StandbyBucket.fromLevel(match.groupValues[2].toInt())?.let { pkg to it }
        }
        .toMap()

    fun parseSingleBucket(output: String): StandbyBucket? =
        output.trim().toIntOrNull()?.let(StandbyBucket::fromLevel)

    /** `cmd appops query-op … ignore` zwraca same nazwy albo „No operations.”. */
    fun parseRestrictedPackages(output: String): Set<PackageName> = output.lineSequence()
        .map(String::trim)
        .filter { it.isNotEmpty() && ' ' !in it }
        .mapNotNull(PackageName::parse)
        .toSet()

    /** Szukamy trybu pakietu; tryb UID ma pierwszeństwo, ale OEM-y wypisują oba. */
    fun isBackgroundIgnored(output: String): Boolean =
        Regex("""RUN_ANY_IN_BACKGROUND: (?:mode=)?(ignore|deny)""").containsMatchIn(output)
}
