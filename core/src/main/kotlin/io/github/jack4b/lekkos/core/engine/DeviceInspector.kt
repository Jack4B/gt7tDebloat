package io.github.jack4b.lekkos.core.engine

import io.github.jack4b.lekkos.core.analysis.AuditReport
import io.github.jack4b.lekkos.core.analysis.ImpactScore
import io.github.jack4b.lekkos.core.analysis.MetricSource
import io.github.jack4b.lekkos.core.analysis.PackageAudit
import io.github.jack4b.lekkos.core.analysis.Summarizer
import io.github.jack4b.lekkos.core.catalog.Catalog
import io.github.jack4b.lekkos.core.model.BackgroundPolicy
import io.github.jack4b.lekkos.core.model.Category
import io.github.jack4b.lekkos.core.model.DeviceInfo
import io.github.jack4b.lekkos.core.model.InstalledPackage
import io.github.jack4b.lekkos.core.model.PackageMetrics
import io.github.jack4b.lekkos.core.model.PackageName
import io.github.jack4b.lekkos.core.model.PackageState
import io.github.jack4b.lekkos.core.model.StandbyBucket
import io.github.jack4b.lekkos.core.parse.AlarmParser
import io.github.jack4b.lekkos.core.parse.BatteryStatsParser
import io.github.jack4b.lekkos.core.parse.CpuInfoParser
import io.github.jack4b.lekkos.core.parse.DeviceIdleParser
import io.github.jack4b.lekkos.core.parse.DozeEntry
import io.github.jack4b.lekkos.core.parse.JobParser
import io.github.jack4b.lekkos.core.parse.MemInfoParser
import io.github.jack4b.lekkos.core.parse.PackageDetails
import io.github.jack4b.lekkos.core.parse.PmParser
import io.github.jack4b.lekkos.core.parse.PolicyParser
import io.github.jack4b.lekkos.core.parse.UsageParser
import io.github.jack4b.lekkos.core.parse.PowerParser
import io.github.jack4b.lekkos.core.parse.ProcessAttribution
import io.github.jack4b.lekkos.core.platform.PlatformRegistry
import io.github.jack4b.lekkos.core.platform.canModify
import io.github.jack4b.lekkos.core.model.RomRegion
import io.github.jack4b.lekkos.core.safety.BootloopGuard
import io.github.jack4b.lekkos.core.safety.GuardContext
import io.github.jack4b.lekkos.core.shell.ShellCommand
import io.github.jack4b.lekkos.core.shell.ShellRunner
import io.github.jack4b.lekkos.core.snapshot.PackageSnapshot
import io.github.jack4b.lekkos.core.snapshot.Snapshot
import io.github.jack4b.lekkos.core.snapshot.SnapshotKind

enum class ScanStep { DEVICE, PACKAGES, POLICIES, ALARMS, JOBS, POWER, BATTERY, MEMORY, CPU, SCORING }

class ScanException(message: String) : Exception(message)

/** Cała diagnostyka tylko do odczytu: urządzenie, spis pakietów, pomiary i snapshoty. */
class DeviceInspector(
    private val shell: ShellRunner,
    private val host: HostFacts,
    private val catalogs: CatalogSource,
) {
    suspend fun device(): DeviceInfo {
        val props = PmParser.parseProps(shell.run(ShellCommand.getProps()).stdout)
        fun prop(vararg keys: String) = keys.firstNotNullOfOrNull { props[it]?.takeIf(String::isNotBlank) }.orEmpty()
        val platform = PlatformRegistry.detect(props)
        val rom = platform?.describe(props)
        return DeviceInfo(
            brand = prop("ro.product.brand"),
            model = prop("ro.product.model", "ro.product.system.model"),
            marketName = prop(
                "ro.vendor.oplus.market.name",
                "ro.vendor.oplus.market.enname",
                "ro.product.marketname",
            ),
            androidRelease = prop("ro.build.version.release"),
            sdk = prop("ro.build.version.sdk").toIntOrNull() ?: 0,
            buildId = rom?.buildId ?: prop("ro.build.display.id"),
            platformId = platform?.id,
            romName = rom?.name ?: "Android",
            romVersion = rom?.version.orEmpty(),
            region = rom?.region ?: RomRegion.UNKNOWN,
        )
    }

    suspend fun inventory(): List<InstalledPackage> {
        val all = shell.run(ShellCommand.listAllPackages())
        val packages = PmParser.parseInventory(
            all = all.stdout,
            installed = shell.run(ShellCommand.listInstalledPackages()).requireOk("pm list packages"),
            disabled = shell.run(ShellCommand.listDisabledPackages()).requireOk("pm list packages -d"),
            system = shell.run(ShellCommand.listSystemPackages()).requireOk("pm list packages -s"),
        )
        // Pusty lub ucięty spis zapisany jako snapshot dałby fałszywe poczucie bezpieczeństwa.
        if (packages.size < MIN_PACKAGES || packages.none { it.state == PackageState.ENABLED }) {
            throw ScanException("Telefon nie zwrócił listy pakietów: ${all.combined.take(200)}")
        }
        return packages
    }

    suspend fun packageState(pkg: PackageName): PackageState {
        val installed = PmParser.parseNames(shell.run(ShellCommand.findInstalled(pkg)).stdout)
        if (pkg !in installed) return PackageState.NOT_INSTALLED
        val disabled = PmParser.parseNames(shell.run(ShellCommand.findDisabled(pkg)).stdout)
        return if (pkg in disabled) PackageState.DISABLED else PackageState.ENABLED
    }

    suspend fun isBackgroundRestricted(pkg: PackageName): Boolean =
        PolicyParser.isBackgroundIgnored(shell.run(ShellCommand.backgroundOp(pkg)).stdout)

    suspend fun dozeWhitelist(): List<DozeEntry> =
        DeviceIdleParser.parseWhitelist(shell.run(ShellCommand.dozeWhitelist()).stdout)

    suspend fun details(pkg: PackageName): PackageDetails =
        PmParser.parseDetails(shell.run(ShellCommand.dumpPackage(pkg)).stdout)

    suspend fun guardContext(platformId: String?) = GuardContext(
        platformSupported = PlatformRegistry.byId(platformId).canModify,
        selfPackages = host.selfPackages,
        activeRoles = host.activeRoles(),
        userProtected = host.userProtected(),
    )

    suspend fun snapshot(kind: SnapshotKind, description: String, id: String): Snapshot {
        val device = device()
        val packages = inventory()
        val policies = policies()
        return Snapshot(
            id = id,
            createdAt = host.now(),
            kind = kind,
            description = description,
            device = device,
            packages = packages.map { pkg ->
                PackageSnapshot(
                    name = pkg.name,
                    state = pkg.state,
                    system = pkg.system,
                    bucket = policies.buckets[pkg.name],
                    backgroundRestricted = pkg.name in policies.restricted,
                    dozeWhitelisted = policies.doze.any { it.pkg == pkg.name },
                    dozeSystem = policies.doze.any { it.pkg == pkg.name && it.kind == DozeEntry.Kind.SYSTEM },
                )
            },
        )
    }

    private class Policies(
        val buckets: Map<PackageName, StandbyBucket>,
        val restricted: Set<PackageName>,
        val doze: List<DozeEntry>,
        val missing: Set<MetricSource>,
    )

    private suspend fun policies(): Policies {
        val missing = HashSet<MetricSource>()
        val buckets = read(ShellCommand.allStandbyBuckets(), MetricSource.STANDBY, missing, PolicyParser::parseBuckets)
        val restricted = read(
            ShellCommand.backgroundRestrictedPackages(), MetricSource.APPOPS, missing,
            PolicyParser::parseRestrictedPackages,
        )
        val doze = read(ShellCommand.dozeWhitelist(), MetricSource.DOZE, missing, DeviceIdleParser::parseWhitelist)
        return Policies(buckets.orEmpty(), restricted.orEmpty(), doze.orEmpty(), missing)
    }

    /** Pełny audyt. Brak jednego źródła nie przerywa skanu, tylko trafia do `missingSources`. */
    suspend fun audit(id: String, onStep: (ScanStep) -> Unit = {}): AuditReport {
        onStep(ScanStep.DEVICE)
        val device = device()
        val catalog = device.platformId?.let { catalogs.catalogFor(it) }
        val guard = guardContext(device.platformId)

        onStep(ScanStep.PACKAGES)
        val packages = inventory()

        onStep(ScanStep.POLICIES)
        val policies = policies()
        val missing = policies.missing.toMutableSet()
        val dozeState = read(ShellCommand.deviceIdle(), MetricSource.DOZE, missing, DeviceIdleParser::parseState)

        val usage = read(ShellCommand.usageStats(), MetricSource.USAGE, missing, UsageParser::parseForegroundSeconds)

        onStep(ScanStep.ALARMS)
        val wakeups = read(ShellCommand.alarms(), MetricSource.ALARMS, missing, AlarmParser::parseWakeups)
        val uptimeMs = host.uptimeMs()

        onStep(ScanStep.JOBS)
        val jobs = read(ShellCommand.jobs(), MetricSource.JOBS, missing, JobParser::parse)

        onStep(ScanStep.POWER)
        val wakelocks = read(ShellCommand.power(), MetricSource.WAKELOCKS, missing, PowerParser::parsePartialWakelocks)

        onStep(ScanStep.BATTERY)
        val stats = read(ShellCommand.batteryStatsCheckin(), MetricSource.BATTERY, missing, BatteryStatsParser::parseCheckin)
        val textPower = read(ShellCommand.batteryStatsText(), MetricSource.BATTERY, HashSet(), BatteryStatsParser::parseText)
        val power = when {
            stats != null -> BatteryStatsParser.merge(stats, textPower.orEmpty())
            else -> textPower.orEmpty()
        }
        if (power.isEmpty()) missing += MetricSource.BATTERY else missing -= MetricSource.BATTERY

        onStep(ScanStep.MEMORY)
        val attribution = ProcessAttribution(packages.map { it.name })
        val memory = read(ShellCommand.memInfo(), MetricSource.MEMORY, missing, MemInfoParser::parse)
        if (memory != null && memory.byProcess.isEmpty()) missing += MetricSource.MEMORY
        val ram = attribution.sum(memory?.byProcess.orEmpty(), 0L, Long::plus)

        onStep(ScanStep.CPU)
        val cpuRaw = read(ShellCommand.cpuInfo(), MetricSource.CPU, missing, CpuInfoParser::parse)
        val cpu = attribution.sum(cpuRaw.orEmpty(), 0.0, Double::plus)

        onStep(ScanStep.SCORING)
        val hours = (uptimeMs / 3_600_000.0).coerceAtLeast(MIN_UPTIME_HOURS)
        // Bateria i wakelocki są liczone per UID. Przy wspólnym UID nie wiadomo, kto zużył,
        // więc nie przypisujemy ich żadnemu z pakietów.
        val soleOwner = packages.groupBy { it.uid }.filterValues { it.size == 1 }.keys

        val audited = packages.map { pkg ->
            val sole = pkg.uid in soleOwner
            val count = wakeups?.let { it[pkg.name] ?: 0 }
            val metrics = PackageMetrics(
                ramKb = if (MetricSource.MEMORY in missing) null else ram[pkg.name] ?: 0L,
                cpuPercent = cpuRaw?.let { cpu[pkg.name] ?: 0.0 },
                wakeups = count,
                wakeupsPerHour = count?.let { it / hours },
                jobs = jobs?.let { it[pkg.name]?.count ?: 0 },
                shortestJobPeriodMs = jobs?.get(pkg.name)?.shortestPeriodMs,
                powerMah = if (sole) power[pkg.uid]?.totalMah else null,
                backgroundPowerMah = if (sole) power[pkg.uid]?.backgroundMah else null,
                wakelocks = if (sole) wakelocks?.let { it[pkg.uid] ?: 0 } else null,
            )
            audit(pkg, catalog, guard, metrics, policies).copy(inUse = isInUse(pkg.name, usage, policies))
        }
        return AuditReport(
            id = id,
            createdAt = host.now(),
            uptimeMs = uptimeMs,
            bootCount = host.bootCount(),
            device = device,
            missingSources = missing,
            dozeState = dozeState?.deepState,
            summary = Summarizer.summarize(
                audited, missing, memory?.totalKb, memory?.freeKb, stats?.screenOffDischargeMah,
            ),
            packages = audited,
        )
    }

    /** Bez czasu używania zostaje kubełek App Standby: myli się częściej, ale najwyżej odznaczy za dużo. */
    private fun isInUse(pkg: PackageName, usage: Map<PackageName, Long>?, policies: Policies): Boolean =
        if (usage != null) {
            (usage[pkg] ?: 0L) >= MIN_USE_SECONDS
        } else {
            policies.buckets[pkg] in setOf(StandbyBucket.ACTIVE, StandbyBucket.WORKING_SET, StandbyBucket.FREQUENT)
        }

    private suspend fun audit(
        pkg: InstalledPackage,
        catalog: Catalog?,
        guard: GuardContext,
        metrics: PackageMetrics,
        policies: Policies,
    ): PackageAudit {
        val entry = catalog?.get(pkg.name)
        return PackageAudit(
            pkg = pkg,
            label = host.label(pkg.name)?.takeUnless(::isClassName) ?: entry?.name ?: pkg.name.value,
            category = entry?.category ?: Category.UNKNOWN,
            risk = entry?.risk,
            metrics = metrics,
            policy = BackgroundPolicy(
                bucket = policies.buckets[pkg.name],
                backgroundRestricted = pkg.name in policies.restricted,
                dozeWhitelisted = policies.doze.any { it.pkg == pkg.name },
            ),
            impact = ImpactScore.of(metrics),
            protection = BootloopGuard.protection(pkg, entry, guard),
        )
    }

    private suspend fun <T> read(
        command: ShellCommand,
        source: MetricSource,
        missing: MutableSet<MetricSource>,
        parse: (String) -> T,
    ): T? {
        val result = shell.run(command)
        if (!result.ok || result.stdout.isBlank()) {
            missing += source
            return null
        }
        return parse(result.stdout)
    }

    private fun io.github.jack4b.lekkos.core.shell.ShellResult.requireOk(what: String): String {
        if (!ok) throw ScanException("$what: ${combined.take(200)}")
        return stdout
    }

    /** Pakiety bez nazwy zgłaszają Androidowi nazwę klasy, np. `com.android.x.XApplication`. */
    private fun isClassName(label: String) = ' ' !in label && label.count { it == '.' } >= 2

    private companion object {
        /** Krótsze otwarcie to raczej przypadek niż używanie. */
        const val MIN_USE_SECONDS = 60L

        const val MIN_PACKAGES = 20

        /** Tuż po starcie dzielenie przez minuty dawałoby absurdalne tempo wybudzeń. */
        const val MIN_UPTIME_HOURS = 0.5
    }
}
