package io.github.jack4b.lekkos.core.parse

import io.github.jack4b.lekkos.core.model.PackageName

data class MemInfo(
    /** PSS w KB na nazwę procesu (`com.foo:remote`). */
    val byProcess: Map<String, Long>,
    val totalKb: Long?,
    val freeKb: Long?,
)

/** Przypisuje procesy do pakietów: `com.foo:push` i `com.foo.sub` należą do `com.foo`. */
class ProcessAttribution(packages: Collection<PackageName>) {
    private val names = packages.mapTo(HashSet()) { it.value }

    fun owner(process: String): PackageName? {
        var candidate = process.substringBefore(':')
        while ('.' in candidate) {
            if (candidate in names) return PackageName(candidate)
            candidate = candidate.substringBeforeLast('.')
        }
        // Pakiety bez kropki („android”, „oplus”) uznajemy tylko przy pełnej zgodności nazwy.
        return process.substringBefore(':').takeIf { it in names }?.let(::PackageName)
    }

    fun <T> sum(byProcess: Map<String, T>, zero: T, plus: (T, T) -> T): Map<PackageName, T> {
        val result = HashMap<PackageName, T>()
        byProcess.forEach { (process, value) ->
            owner(process)?.let { result[it] = plus(result[it] ?: zero, value) }
        }
        return result
    }
}

/** `dumpsys meminfo` → sekcja „Total PSS by process” oraz sumy dla całego telefonu. */
object MemInfoParser {
    private val process = Regex("""^\s*([\d,.\s]+)K: (\S+) \(pid \d+.*\)\s*$""")
    private val summary = Regex("""^\s*(Total|Free) RAM:\s*([\d,.\s]+)K.*$""")

    fun parse(output: String): MemInfo {
        val byProcess = HashMap<String, Long>()
        var total: Long? = null
        var free: Long? = null
        var inPss = false
        output.lineSequence().forEach { line ->
            when {
                line.trim().startsWith("Total PSS by process") -> inPss = true
                // Kolejna sekcja „Total … by …”; bez tego RSS doliczyłby się drugi raz.
                line.trim().startsWith("Total ") && " by " in line -> inPss = false
                inPss -> process.matchEntire(line)?.let { match ->
                    byProcess.merge(match.groupValues[2], match.groupValues[1].digits(), Long::plus)
                }
            }
            summary.matchEntire(line)?.let { match ->
                val value = match.groupValues[2].digits()
                if (match.groupValues[1] == "Total") total = value else free = value
            }
        }
        return MemInfo(byProcess, total, free)
    }

    // Separator tysięcy zależy od języka systemu: przecinek, kropka lub spacja.
    private fun String.digits(): Long = filter(Char::isDigit).toLongOrNull() ?: 0L
}

/** `dumpsys cpuinfo`: `  12% 1234/com.foo:remote: 8% user + 4% kernel`. */
object CpuInfoParser {
    private val line = Regex("""^\s*[+-]?([\d.]+)% \d+/(\S+): .*$""")

    fun parse(output: String): Map<String, Double> {
        val result = HashMap<String, Double>()
        output.lineSequence().forEach { raw ->
            val match = line.matchEntire(raw) ?: return@forEach
            result.merge(match.groupValues[2], match.groupValues[1].toDouble(), Double::plus)
        }
        return result
    }
}

data class UidPower(val totalMah: Double, val backgroundMah: Double?)

data class BatteryStats(
    val byUid: Map<Int, UidPower>,
    val screenOffDischargeMah: Double?,
    val screenOnDischargeMah: Double?,
    val batteryRealtimeMs: Long?,
)

object BatteryStatsParser {
    private const val USER_RANGE = 100_000
    private const val MIN_CHECKIN_FIELDS = 6

    /**
     * Format maszynowy (`-c`): `9,10123,l,pwi,uid,45.3,…`.
     * `l` = od ostatniego naładowania; wiersze innych okresów pomijamy.
     */
    fun parseCheckin(output: String): BatteryStats {
        val power = HashMap<Int, UidPower>()
        var screenOff: Double? = null
        var screenOn: Double? = null
        var realtime: Long? = null
        output.lineSequence().forEach { line ->
            val f = line.split(',')
            if (f.size < MIN_CHECKIN_FIELDS || f[2] != "l") return@forEach
            val uid = f[1].toIntOrNull() ?: return@forEach
            when (f[3]) {
                "pwi" -> if (f[4] == "uid" && uid in 0 until USER_RANGE) {
                    f[5].toDoubleOrNull()?.takeIf { it > 0 }?.let { power[uid] = UidPower(it, null) }
                }
                // dc: low, high, screenOn%, screenOff%, mAh łącznie, mAh przy wyłączonym ekranie
                "dc" -> if (f.size >= 10) {
                    val total = f[8].toDoubleOrNull()
                    screenOff = f[9].toDoubleOrNull()
                    val off = screenOff
                    if (total != null && off != null) screenOn = (total - off).coerceAtLeast(0.0)
                }
                "bt" -> realtime = f.getOrNull(5)?.toLongOrNull()
            }
        }
        return BatteryStats(power, screenOff, screenOn, realtime)
    }

    private val uidLine = Regex("""^\s*UID (u(\d+)a(\d+)|\d+): ([\d.]+)(.*)$""", RegexOption.IGNORE_CASE)
    private val background = Regex("""\b(bg|fgs|cached): ([\d.]+)""")

    /**
     * Format tekstowy: `UID u0a123: 45.3 fg: 10.1 bg: 2.0 fgs: 3.0 cached: 1.0 ( cpu=… )`.
     * Jako jedyny rozdziela pracę na wierzchu i w tle, więc uzupełnia format maszynowy.
     */
    fun parseText(output: String): Map<Int, UidPower> {
        val result = HashMap<Int, UidPower>()
        var inSection = false
        output.lineSequence().forEach { line ->
            if ("Estimated power use" in line) inSection = true
            if (!inSection) return@forEach
            val match = uidLine.matchEntire(line) ?: return@forEach
            val uid = when {
                match.groupValues[3].isEmpty() -> match.groupValues[1].toIntOrNull()
                match.groupValues[2] == "0" -> 10_000 + match.groupValues[3].toInt()
                else -> null // inny użytkownik, np. profil służbowy
            } ?: return@forEach
            val total = match.groupValues[4].toDoubleOrNull() ?: return@forEach
            // Szczegóły komponentów w nawiasach też zawierają „bg”, więc czytamy tylko do nawiasu.
            val parts = background.findAll(match.groupValues[5].substringBefore(" ( ")).toList()
            result[uid] = UidPower(
                totalMah = total,
                backgroundMah = parts.takeIf { it.isNotEmpty() }?.sumOf { it.groupValues[2].toDoubleOrNull() ?: 0.0 },
            )
        }
        return result
    }

    fun merge(checkin: BatteryStats, text: Map<Int, UidPower>): Map<Int, UidPower> =
        (checkin.byUid.keys + text.keys).associateWith { uid ->
            UidPower(
                totalMah = checkin.byUid[uid]?.totalMah ?: text.getValue(uid).totalMah,
                backgroundMah = text[uid]?.backgroundMah,
            )
        }
}
