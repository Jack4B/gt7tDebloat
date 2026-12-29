package io.github.jack4b.lekkos.core.engine

import io.github.jack4b.lekkos.core.model.InstalledPackage
import io.github.jack4b.lekkos.core.parse.AlarmParser
import io.github.jack4b.lekkos.core.parse.BatteryStatsParser
import io.github.jack4b.lekkos.core.parse.CpuInfoParser
import io.github.jack4b.lekkos.core.parse.DeviceIdleParser
import io.github.jack4b.lekkos.core.parse.JobParser
import io.github.jack4b.lekkos.core.parse.MemInfoParser
import io.github.jack4b.lekkos.core.parse.PmParser
import io.github.jack4b.lekkos.core.parse.PolicyParser
import io.github.jack4b.lekkos.core.parse.PowerParser
import io.github.jack4b.lekkos.core.parse.ProcessAttribution
import io.github.jack4b.lekkos.core.parse.UsageParser
import io.github.jack4b.lekkos.core.report.Redactor
import io.github.jack4b.lekkos.core.shell.ShellCommand
import io.github.jack4b.lekkos.core.shell.ShellRunner

/**
 * Próbka z telefonu, na którym LekkOS dopiero uczy się systemu: właściwości, spis pakietów
 * systemowych i po kilkanaście wierszy z każdego `dumpsys` razem z wynikiem parsera. Na jej
 * podstawie powstają dane testowe nowej platformy. Tylko odczyt.
 *
 * Aplikacje właściciela nie trafiają do próbki nawet pod aliasem: wiersz, który je wymienia, odpada.
 */
class SampleCollector(private val shell: ShellRunner, private val inspector: DeviceInspector) {

    private class Source(
        val command: ShellCommand,
        /** Od tego miejsca zaczyna czytać parser. Brak znacznika to pierwszy znak, że format jest inny. */
        val marker: String? = null,
        val relevant: (String) -> Boolean = { true },
        val parsed: (String) -> Int,
    )

    private val sources = listOf(
        Source(ShellCommand.memInfo(), "Total PSS by process") { MemInfoParser.parse(it).byProcess.size },
        Source(ShellCommand.cpuInfo()) { CpuInfoParser.parse(it).size },
        Source(ShellCommand.alarms(), "Alarm Stats") { AlarmParser.parseWakeups(it).size },
        Source(ShellCommand.jobs(), "JOB #") { JobParser.parse(it).size },
        Source(ShellCommand.power(), "Wake Locks") { PowerParser.parsePartialWakelocks(it).size },
        Source(ShellCommand.batteryStatsCheckin(), relevant = { line -> CHECKIN.any { it in line } }) {
            BatteryStatsParser.parseCheckin(it).byUid.size
        },
        Source(ShellCommand.batteryStatsText(), "Estimated power use") { BatteryStatsParser.parseText(it).size },
        Source(ShellCommand.dozeWhitelist()) { DeviceIdleParser.parseWhitelist(it).size },
        Source(ShellCommand.allStandbyBuckets()) { PolicyParser.parseBuckets(it).size },
        Source(ShellCommand.backgroundRestrictedPackages()) { PolicyParser.parseRestrictedPackages(it).size },
        Source(ShellCommand.usageStats(), relevant = { "package=" in it }) { UsageParser.parseForegroundSeconds(it).size },
    )

    suspend fun collect(): String {
        val packages = inspector.inventory()
        val system = packages.filter { it.system }
        val filter = LineFilter(packages)
        val text = buildString {
            appendLine("=== getprop ===")
            PmParser.parseProps(shell.run(ShellCommand.getProps()).stdout)
                .filterKeys { key -> PROPS.any(key::startsWith) }
                .toSortedMap()
                .forEach { (key, value) -> appendLine("[$key]: [$value]") }

            appendLine("\n=== pakiety systemowe: ${system.size} (własnych aplikacji: ${packages.size - system.size}) ===")
            system.forEach { appendLine("${it.name} ${it.state} uid=${it.uid} ${it.partition()}") }

            sources.forEach { source -> append(source, filter) }
        }
        return Redactor(system.mapTo(HashSet()) { it.name }).redact(text, packages.mapTo(HashSet()) { it.name })
    }

    private suspend fun StringBuilder.append(source: Source, filter: LineFilter) {
        val result = shell.run(source.command)
        val lines = result.stdout.lines()
        val start = source.marker?.let { marker -> lines.indexOfFirst { marker in it } } ?: 0
        appendLine("\n=== ${source.command} ===")
        appendLine("kod ${result.exitCode}, wierszy ${lines.size}, parser rozpoznał ${source.parsed(result.stdout)}")
        if (start < 0) appendLine("brak znacznika: ${source.marker}")
        lines.drop(start.coerceAtLeast(0)).asSequence()
            .filter { it.isNotBlank() && source.relevant(it) && filter.isShareable(it) }
            .take(MAX_LINES)
            .forEach { appendLine(it.take(MAX_WIDTH)) }
        if (!result.ok) appendLine(result.stderr.lineSequence().first().take(MAX_WIDTH))
    }

    private class LineFilter(packages: List<InstalledPackage>) {
        private val system = ProcessAttribution(packages.filter { it.system }.map { it.name })
        private val own = ProcessAttribution(packages.filterNot { it.system }.map { it.name })

        fun isShareable(line: String): Boolean {
            if (PRIVATE.containsMatchIn(line)) return false
            return NAME.findAll(line).map { it.value }.all { name ->
                when {
                    own.owner(name) != null -> false
                    // Proces może nosić dowolną nazwę, więc nieznana też nie przechodzi.
                    name.count { it == '.' } >= 2 -> ANDROID.any(name::startsWith) || system.owner(name) != null
                    else -> true
                }
            }
        }
    }

    /** Sama partycja: katalogi w `/data/app` mają losowe nazwy i niczego nie wnoszą. */
    private fun InstalledPackage.partition(): String = path.split('/').filter(String::isNotEmpty).take(2).joinToString("/", prefix = "/")

    private companion object {
        const val MAX_LINES = 25
        const val MAX_WIDTH = 220

        /** Numerów seryjnych, operatora ani adresów tu nie ma: lista wymienia to, co wolno, a nie to, czego nie wolno. */
        val PROPS = listOf(
            "ro.build.version.", "ro.build.display.id", "ro.product.brand", "ro.product.manufacturer", "ro.product.model",
            "ro.product.marketname", "ro.product.mod_device", "ro.mi.os.", "ro.miui.ui.", "ro.miui.build.region",
            "ro.miui.support.system.app.uninstall", "ro.oplus.image.", "ro.vivo.os.",
        )
        val CHECKIN = listOf(",l,pwi,", ",l,dc,", ",l,bt,")
        val PRIVATE = Regex("""(?i)ssid|account|location|imei|imsi|iccid|msisdn|https?:|token|serial|@\w+\.""")

        val NAME = Regex("""\b[a-zA-Z][a-zA-Z0-9_]*(?:\.[a-zA-Z0-9_]+)+""")
        val ANDROID = listOf("android.", "androidx.", "com.android.", "java.")
    }
}
