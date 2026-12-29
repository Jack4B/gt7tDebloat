package io.github.jack4b.lekkos.core

import io.github.jack4b.lekkos.core.catalog.Catalog
import io.github.jack4b.lekkos.core.catalog.CatalogParser
import io.github.jack4b.lekkos.core.engine.CatalogSource
import io.github.jack4b.lekkos.core.engine.HistoryStore
import io.github.jack4b.lekkos.core.engine.HostFacts
import io.github.jack4b.lekkos.core.model.PackageName
import io.github.jack4b.lekkos.core.model.PackageState
import io.github.jack4b.lekkos.core.session.SessionRecord
import io.github.jack4b.lekkos.core.shell.CommandPolicy
import io.github.jack4b.lekkos.core.shell.ShellCommand
import io.github.jack4b.lekkos.core.shell.ShellResult
import io.github.jack4b.lekkos.core.shell.ShellRunner
import io.github.jack4b.lekkos.core.shell.ShellUnavailableException
import io.github.jack4b.lekkos.core.snapshot.Snapshot
import io.github.jack4b.lekkos.core.snapshot.SnapshotKind
import java.io.File

fun pkg(name: String) = PackageName(name)

fun asset(name: String): String = File(System.getProperty("lekkos.assets"), name).readText()

/** Telefon w pamięci: odpowiada na komendy tak jak `pm`, `am` i `cmd` na ColorOS. */
class FakePhone : ShellRunner {
    class App(var state: PackageState, val system: Boolean, val uid: Int, val path: String)

    val apps = sortedMapOf<String, App>()
    val restricted = sortedSetOf<String>()
    val buckets = HashMap<String, String>()
    val doze = sortedSetOf<String>()
    val history = ArrayList<String>()
    val writes get() = history.filterNot { READ.containsMatchIn(it) }

    /** Pakiety, których ColorOS 17 nie pozwala wyłączyć: komenda „przechodzi”, stan bez zmian. */
    val firmwareLocked = HashSet<String>()
    var permissionMonitoring = false

    /** Android 17 według zgłoszeń z HyperOS 4: powłoka nie odinstaluje pakietu systemowego. */
    var uninstallBlocked = false
    var dieAfterWrites = Int.MAX_VALUE
    var alarmDump = ""

    /** Czas na ekranie w formacie `dumpsys usagestats`, np. `1:02:03`. */
    val usage = HashMap<String, String>()

    /** Odpowiedzi na pozostałe komendy, po pełnym tekście komendy. */
    val dumps = HashMap<String, String>()
    var props = mapOf(
        "ro.product.brand" to "realme",
        "ro.product.model" to "RMX0000",
        "ro.vendor.oplus.market.name" to "realme GT 7T",
        "ro.build.version.release" to "17",
        "ro.build.version.sdk" to "37",
        "ro.build.version.oplusrom" to "V17.0.0",
        "ro.build.display.id" to "RMX0000_17.0.0.102(EX01)",
    )

    init {
        repeat(30) { app("com.android.filler$it", uid = 10_200 + it) }
        app("com.android.systemui", uid = 10_050)
        app("com.opos.ads", uid = 10_101)
        app("com.heytap.market", uid = 10_102)
        app("com.oplus.logkit", uid = 1000)
        app("com.oplus.appplatform", uid = 1000)
        app("com.oplus.mystery", uid = 10_103)
        app("com.oplus.corething", uid = 1000)
        app("com.example.bank", system = false, uid = 10_300, path = "/data/app/~~aB==/com.example.bank-x==/base.apk")
    }

    fun app(name: String, system: Boolean = true, uid: Int, path: String = "/system_ext/app/$name/$name.apk") {
        apps[name] = App(PackageState.ENABLED, system, uid, path)
    }

    fun state(name: String) = apps.getValue(name).state

    override suspend fun run(command: ShellCommand): ShellResult {
        check(CommandPolicy.check(command.argv) == CommandPolicy.Verdict.Allowed) { "Polityka odrzuciła: $command" }
        if (writes.size >= dieAfterWrites) throw ShellUnavailableException("binder died")
        history += command.display
        return answer(command.argv)
    }

    private fun ok(text: String) = ShellResult(0, text, "")

    private fun answer(argv: List<String>): ShellResult {
        val line = argv.joinToString(" ")
        val last = argv.last()
        return when {
            line == "getprop" -> ok(props.entries.joinToString("\n") { "[${it.key}]: [${it.value}]" })
            line.startsWith("pm list packages --user 0") -> list(argv.drop(5))
            line.startsWith("pm disable-user") -> change(last) {
                if (last in firmwareLocked) return ok("Package $last new state: default")
                apps.getValue(last).state = PackageState.DISABLED
                "Package $last new state: disabled-user"
            }
            line.startsWith("pm enable") -> change(last) {
                if (state(last) != PackageState.NOT_INSTALLED) apps.getValue(last).state = PackageState.ENABLED
                "Package $last new state: enabled"
            }
            line.startsWith("pm uninstall") && uninstallBlocked ->
                ShellResult(1, "Failure [only root can delete system app for a particular user]", "")
            line.startsWith("pm uninstall") -> change(last) {
                apps.getValue(last).state = PackageState.NOT_INSTALLED
                "Success"
            }
            line.startsWith("cmd package install-existing") -> change(last) {
                apps.getValue(last).state = PackageState.ENABLED
                "Package $last installed for user: 0"
            }
            line.startsWith("cmd appops query-op") -> ok(restricted.joinToString("\n").ifEmpty { "No operations." })
            line.startsWith("cmd appops get") ->
                ok("RUN_ANY_IN_BACKGROUND: " + if (argv[5] in restricted) "ignore" else "allow")
            line.startsWith("cmd appops set") -> change(argv[5]) {
                if (last == "ignore") restricted += argv[5] else restricted -= argv[5]
                ""
            }
            line == "am get-standby-bucket --user 0" -> ok(apps.keys.joinToString("\n") { "$it: 10" })
            line.startsWith("am set-standby-bucket") -> ok("").also { buckets[argv[4]] = last }
            line == "dumpsys deviceidle whitelist" -> ok("system,com.android.shell,2000\n" + doze.joinToString("\n") { "user,$it,10001" })
            line.startsWith("dumpsys deviceidle whitelist") -> ok("").also {
                if (last.startsWith("+")) doze += last.drop(1) else doze -= last.drop(1)
            }
            line == "dumpsys usagestats" -> ok(
                "user=0\n  In-memory yearly stats\n    packages\n" + usage.entries.joinToString("\n") { (name, time) ->
                    "      package=$name totalTimeUsed=\"$time\" lastTimeUsed=\"2026-12-27 10:00:00\" appLaunchCount=3"
                },
            )
            line == "dumpsys alarm" -> ok(alarmDump)
            line.startsWith("cmd package compile") -> ok("Success")
            line in dumps -> ok(dumps.getValue(line))
            else -> ShellResult(1, "", "not simulated")
        }
    }

    private inline fun change(name: String, block: () -> String): ShellResult = when {
        permissionMonitoring -> ShellResult(255, "", "java.lang.SecurityException: Neither user 2000 nor current process has permission")
        name !in apps -> ShellResult(1, "", "Failure [not installed for 0]")
        else -> ok(block())
    }

    private fun list(args: List<String>): ShellResult {
        val filter = args.lastOrNull()?.takeUnless { it.startsWith("-") }
        val selected = apps.filter { (name, app) ->
            (filter == null || filter in name) &&
                ("-u" in args || app.state != PackageState.NOT_INSTALLED) &&
                ("-d" !in args || app.state == PackageState.DISABLED) &&
                ("-s" !in args || app.system)
        }
        return ok(
            selected.entries.joinToString("\n") { (name, app) ->
                if ("-f" in args) "package:${app.path}=$name uid:${app.uid}" else "package:$name"
            },
        )
    }

    private companion object {
        val READ = Regex("""^(getprop|pm list|cmd appops (get|query-op)|am get-|dumpsys (?!deviceidle \S*whitelist [+-]))""")
    }
}

/**
 * Klucze i format wartości jak w publicznych plikach `build.prop` kompilacji HyperOS 2 Global.
 * Reszta telefonu jest zmyślona: próbki z prawdziwego urządzenia jeszcze nie ma.
 */
val hyperOsProps = mapOf(
    "ro.product.brand" to "Redmi",
    "ro.product.model" to "24000RN00G",
    "ro.product.marketname" to "Redmi Test",
    "ro.serialno" to "a1b2c3d4",
    "ro.build.version.release" to "15",
    "ro.build.version.sdk" to "35",
    "ro.build.version.incremental" to "OS2.0.204.0.VGPMIXM",
    "ro.build.display.id" to "AP3A.240905.015.A2",
    "ro.mi.os.version.code" to "2",
    "ro.mi.os.version.name" to "OS2.0",
    "ro.mi.os.version.incremental" to "OS2.0.204.0.VGPMIXM",
    "ro.miui.ui.version.name" to "V816",
    "ro.miui.build.region" to "global",
)

fun hyperOsPhone() = FakePhone().apply {
    props = hyperOsProps
    app("com.miui.home", uid = 10_110, path = "/product/priv-app/MiuiHome/MiuiHome.apk")
    app("com.miui.securitycenter", uid = 1000, path = "/product/priv-app/SecurityCenter/SecurityCenter.apk")
    app("com.miui.analytics", uid = 10_111, path = "/product/app/AnalyticsCore/AnalyticsCore.apk")
    app("com.miui.msa.global", uid = 10_112, path = "/product/app/MSA-Global/MSA-Global.apk")
    app("com.example.chat", system = false, uid = 10_301, path = "/data/app/~~zZ==/com.example.chat-y==/base.apk")
    app("com.shortname", system = false, uid = 10_302, path = "/data/app/~~zZ==/com.shortname-y==/base.apk")
    alarmDump = """
        Alarm Stats:
          u0a111:com.miui.analytics +12s345ms running, 140 wakeups:
          u0a301:com.example.chat +1s0ms running, 77 wakeups:
          u0a302:com.shortname +1s0ms running, 5 wakeups:
          u0a112:com.miui.msa.global +2s0ms running, 90 wakeups:
    """.trimIndent()
    dumps[ShellCommand.memInfo().display] = """
        Total PSS by process:
            412,000K: com.miui.home (pid 2101 / activities)
             61,440K: com.miui.analytics (pid 3111)
             90,000K: com.example.chat:push (pid 3222)
             20,000K: org.hidden.process.name (pid 3223)
        Total PSS by OOM adjustment:
        Total RAM: 11,700,000K (status normal)
         Free RAM: 5,000,000K (  100K cached pss)
    """.trimIndent()
    dumps["dumpsys jobscheduler"] = "  JOB #u0a111/7: 1a2b3c com.miui.analytics/.Upload\n    PERIODIC: interval=+1h0m0s0ms flex=+5m0s0ms"
    dumps["dumpsys power"] = "Wake Locks: size=0"
    dumps["dumpsys cpuinfo"] = "Load: 1.0 / 1.0 / 1.0"
    dumps["dumpsys deviceidle"] = "  mState=ACTIVE"
}

class FakeStore : HistoryStore {
    val snapshots = LinkedHashMap<String, Snapshot>()
    val sessions = ArrayList<SessionRecord>()
    var failOnSave = false

    override suspend fun baseline() = snapshots.values.firstOrNull { it.kind == SnapshotKind.BASELINE }
    override suspend fun saveSnapshot(snapshot: Snapshot) {
        check(!failOnSave) { "disk full" }
        snapshots[snapshot.id] = snapshot
    }
    override suspend fun snapshot(id: String) = snapshots[id]
    override suspend fun saveSession(session: SessionRecord) { sessions += session }
}

class FakeHost : HostFacts {
    val roles = HashSet<PackageName>()
    val mine = HashSet<PackageName>()
    var uptime = 2 * 3_600_000L
    private var clock = 1_000L
    override suspend fun label(pkg: PackageName): String? = null
    override suspend fun activeRoles() = roles
    override suspend fun userProtected() = mine
    override val selfPackages = setOf(PackageName("io.github.jack4b.lekkos"))
    override fun uptimeMs() = uptime
    override fun bootCount() = 7
    override fun now() = clock++
}

val oplusCatalog: Catalog by lazy { CatalogParser.parse(asset("oplus_packages.json")) }
val hyperOsCatalog: Catalog by lazy { CatalogParser.parse(asset("hyperos_packages.json")) }
val fakeCatalogs = CatalogSource { id -> listOf(oplusCatalog, hyperOsCatalog).firstOrNull { it.platform == id } }
