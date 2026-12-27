package io.github.jack4b.lekkos

import android.content.Context
import io.github.jack4b.lekkos.core.FakePhone
import io.github.jack4b.lekkos.core.shell.ShellCommand
import io.github.jack4b.lekkos.diagnostics.DiagnosticsLog
import io.github.jack4b.lekkos.shizuku.ShizukuGateway
import io.github.jack4b.lekkos.shizuku.ShizukuState
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow

/** Typowy realme zaraz po wyjęciu z pudełka. Liczby są zmyślone, format zrzutów prawdziwy. */
fun demoPhone() = FakePhone().apply {
    class App(val name: String, val wakeups: Int, val ramMb: Int, val jobs: Int)
    val apps = listOf(
        App("com.heytap.market", 412, 214, 9),
        App("com.heytap.browser", 96, 188, 6),
        App("com.opos.ads", 304, 62, 4),
        App("com.heytap.gamecenter", 58, 74, 3),
        App("com.oplus.crashbox", 22, 31, 2),
        App("com.nearme.statistics.rom", 187, 28, 5),
        App("com.heytap.habit.analysis", 143, 25, 7),
        App("com.coloros.feedback", 4, 0, 1),
        App("com.facebook.appmanager", 61, 40, 4),
        App("com.facebook.services", 88, 35, 3),
        App("com.facebook.system", 12, 18, 1),
        App("com.heytap.mcs", 260, 92, 3),
        App("com.oplus.aicall", 9, 52, 1),
        App("com.google.android.aicore", 31, 310, 2),
        App("com.google.android.apps.tachyon", 14, 66, 2),
        App("com.glance.internet", 120, 45, 3),
    )
    app("io.github.jack4b.lekkos", system = false, uid = 10_500, path = "/data/app/lekkos/base.apk")
    apps.forEachIndexed { index, app -> app(app.name, uid = 10_400 + index) }
    alarmDump = "Alarm Stats:\n" + apps.withIndex().joinToString("\n") { (index, app) ->
        "  u0a${400 + index}:${app.name} +12s345ms running, ${app.wakeups} wakeups:"
    }
    dumps["dumpsys jobscheduler"] = "Registered jobs:\n" + apps.withIndex().joinToString("\n") { (index, app) ->
        List(app.jobs) { "  JOB #u0a${400 + index}/$it: 1a2b3c ${app.name}/.Sync\n    PERIODIC: interval=+15m0s0ms flex=+5m0s0ms" }
            .joinToString("\n")
    }
    dumps[ShellCommand.memInfo().display] = "Total PSS by process:\n" +
        apps.filter { it.ramMb > 0 }.joinToString("\n") { "  ${it.ramMb * 1024}K: ${it.name} (pid 11)" } +
        "\nTotal PSS by OOM adjustment:\nTotal RAM: 11,700,000K (status normal)\n Free RAM: 5,000,000K (  100K cached pss)"
    dumps["dumpsys power"] = "Wake Locks: size=0"
    dumps["dumpsys cpuinfo"] = "Load: 1.0 / 1.0 / 1.0"
    dumps["dumpsys deviceidle"] = "  mState=ACTIVE"
}

fun demoGraph(
    context: Context,
    phone: FakePhone,
    state: MutableStateFlow<ShizukuState> = MutableStateFlow(ShizukuState.Ready(2000)),
): AppGraph {
    val gateway = mockk<ShizukuGateway>(relaxed = true)
    every { gateway.state } returns state
    coEvery { gateway.run(any()) } coAnswers { phone.run(firstArg()) }
    return AppGraph(context, DiagnosticsLog(), gateway).apply { preflight.start() }
}
