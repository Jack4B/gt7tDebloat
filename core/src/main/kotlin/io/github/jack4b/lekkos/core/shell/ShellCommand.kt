package io.github.jack4b.lekkos.core.shell

import io.github.jack4b.lekkos.core.model.PackageName
import io.github.jack4b.lekkos.core.model.StandbyBucket

/**
 * Komenda jako lista argumentów. Nigdy nie trafia do `sh -c`, więc znaki specjalne powłoki
 * nie mają żadnego znaczenia. Instancje powstają wyłącznie przez fabryki poniżej.
 */
class ShellCommand private constructor(
    val argv: List<String>,
    val timeoutMs: Long,
) {
    /** Postać do podglądu, dziennika i raportu. */
    val display: String get() = argv.joinToString(" ")

    override fun toString(): String = display
    override fun equals(other: Any?): Boolean = other is ShellCommand && other.argv == argv
    override fun hashCode(): Int = argv.hashCode()

    companion object {
        private const val QUICK = 15_000L
        private const val WRITE = 30_000L
        private const val DUMP = 45_000L
        private const val COMPILE = 180_000L

        private fun of(timeoutMs: Long, vararg argv: String) = ShellCommand(argv.toList(), timeoutMs)

        // --- Odczyt: inwentaryzacja ---
        fun getProps() = of(QUICK, "getprop")
        fun listAllPackages() = of(WRITE, "pm", "list", "packages", "--user", "0", "-u", "-f", "-U")
        fun listInstalledPackages() = of(QUICK, "pm", "list", "packages", "--user", "0")
        fun listDisabledPackages() = of(QUICK, "pm", "list", "packages", "--user", "0", "-d")
        fun listSystemPackages() = of(QUICK, "pm", "list", "packages", "--user", "0", "-u", "-s")
        fun findInstalled(pkg: PackageName) = of(QUICK, "pm", "list", "packages", "--user", "0", pkg.value)
        fun findDisabled(pkg: PackageName) = of(QUICK, "pm", "list", "packages", "--user", "0", "-d", pkg.value)
        fun dumpPackage(pkg: PackageName) = of(DUMP, "dumpsys", "package", pkg.value)

        // --- Odczyt: działanie w tle ---
        // `-c`, a nie `--checkin`: ten drugi kasuje zapisane statystyki poprzedniego okresu.
        fun batteryStatsCheckin() = of(DUMP, "dumpsys", "-t", "40", "batterystats", "-c")
        fun batteryStatsText() = of(DUMP, "dumpsys", "-t", "40", "batterystats", "--charged")
        fun power() = of(DUMP, "dumpsys", "power")
        fun deviceIdle() = of(DUMP, "dumpsys", "deviceidle")
        fun dozeWhitelist() = of(QUICK, "dumpsys", "deviceidle", "whitelist")
        fun alarms() = of(DUMP, "dumpsys", "alarm")
        fun jobs() = of(DUMP, "dumpsys", "jobscheduler")
        fun memInfo() = of(75_000L, "dumpsys", "-t", "70", "meminfo")
        fun cpuInfo() = of(DUMP, "dumpsys", "cpuinfo")
        fun usageStats() = of(DUMP, "dumpsys", "usagestats")
        fun allStandbyBuckets() = of(QUICK, "am", "get-standby-bucket", "--user", "0")
        fun standbyBucket(pkg: PackageName) = of(QUICK, "am", "get-standby-bucket", "--user", "0", pkg.value)
        fun backgroundRestrictedPackages() =
            of(QUICK, "cmd", "appops", "query-op", "--user", "0", BACKGROUND_OP, "ignore")
        fun backgroundOp(pkg: PackageName) =
            of(QUICK, "cmd", "appops", "get", "--user", "0", pkg.value, BACKGROUND_OP)

        // --- Zapis: wyłącznie operacje odwracalne ---
        fun freeze(pkg: PackageName) = of(WRITE, "pm", "disable-user", "--user", "0", pkg.value)
        fun enable(pkg: PackageName) = of(WRITE, "pm", "enable", "--user", "0", pkg.value)
        fun uninstallKeepingData(pkg: PackageName) = of(WRITE, "pm", "uninstall", "-k", "--user", "0", pkg.value)
        fun installExisting(pkg: PackageName) =
            of(WRITE, "cmd", "package", "install-existing", "--user", "0", pkg.value)

        // Powrót to `allow`, nie `default`: dla tej operacji system traktuje każdy tryb inny niż
        // MODE_ALLOWED jako ograniczenie, więc `default` zostawiłby aplikację przyciętą.
        fun setBackgroundAllowed(pkg: PackageName, allowed: Boolean) = of(
            WRITE, "cmd", "appops", "set", "--user", "0", pkg.value, BACKGROUND_OP,
            if (allowed) "allow" else "ignore",
        )

        fun setStandbyBucket(pkg: PackageName, bucket: StandbyBucket): ShellCommand {
            val name = requireNotNull(bucket.shellName) { "Kubełka $bucket nie da się ustawić z powłoki" }
            return of(WRITE, "am", "set-standby-bucket", "--user", "0", pkg.value, name)
        }

        fun dozeWhitelistAdd(pkg: PackageName) = of(QUICK, "dumpsys", "deviceidle", "whitelist", "+${pkg.value}")
        fun dozeWhitelistRemove(pkg: PackageName) = of(QUICK, "dumpsys", "deviceidle", "whitelist", "-${pkg.value}")
        fun dozeSystemWhitelistAdd(pkg: PackageName) =
            of(QUICK, "dumpsys", "deviceidle", "sys-whitelist", "+${pkg.value}")
        fun dozeSystemWhitelistRemove(pkg: PackageName) =
            of(QUICK, "dumpsys", "deviceidle", "sys-whitelist", "-${pkg.value}")

        fun compileProfile(pkg: PackageName) =
            of(COMPILE, "cmd", "package", "compile", "-m", "speed-profile", "-f", pkg.value)

        const val BACKGROUND_OP = "RUN_ANY_IN_BACKGROUND"
    }
}
