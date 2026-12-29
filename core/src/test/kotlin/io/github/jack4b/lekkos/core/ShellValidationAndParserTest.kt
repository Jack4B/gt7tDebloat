package io.github.jack4b.lekkos.core

import io.github.jack4b.lekkos.core.model.PackageName
import io.github.jack4b.lekkos.core.model.PackageState
import io.github.jack4b.lekkos.core.model.StandbyBucket
import io.github.jack4b.lekkos.core.parse.AlarmParser
import io.github.jack4b.lekkos.core.parse.BatteryStatsParser
import io.github.jack4b.lekkos.core.parse.CpuInfoParser
import io.github.jack4b.lekkos.core.parse.DeviceIdleParser
import io.github.jack4b.lekkos.core.parse.DozeEntry
import io.github.jack4b.lekkos.core.parse.DurationParser
import io.github.jack4b.lekkos.core.parse.JobParser
import io.github.jack4b.lekkos.core.parse.MemInfoParser
import io.github.jack4b.lekkos.core.parse.PmParser
import io.github.jack4b.lekkos.core.parse.PolicyParser
import io.github.jack4b.lekkos.core.parse.PowerParser
import io.github.jack4b.lekkos.core.parse.ProcessAttribution
import io.github.jack4b.lekkos.core.shell.CommandPolicy
import io.github.jack4b.lekkos.core.shell.OutcomeInterpreter
import io.github.jack4b.lekkos.core.shell.OutcomeStatus
import io.github.jack4b.lekkos.core.shell.ShellCommand
import io.github.jack4b.lekkos.core.shell.ShellResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ShellValidationAndParserTest {

    // --- Walidacja ---

    @Test
    fun `nazwy pakietow z ladunkiem sa odrzucane`() {
        listOf(
            "", " ", "com.foo;reboot", "com.foo && rm", "com.foo|sh", "\$(id)", "`id`", "com.foo\n", "com.foo\nreboot",
            "-k", "--user", "com.foo bar", "com/foo", "../x", "com.foo'", "com.foo\"", "com.fóo", "a".repeat(300),
        ).forEach { bad ->
            assertFalse(bad, PackageName.isValid(bad))
            assertThrows(IllegalArgumentException::class.java) { PackageName(bad) }
        }
        listOf("android", "com.foo", "com.UCMobile", "ctrip.android.view", "a_b.c1").forEach { assertTrue(it, PackageName.isValid(it)) }
    }

    @Test
    fun `polityka przepuszcza kazda komende z fabryki`() {
        val p = pkg("com.opos.ads")
        with(ShellCommand) {
            listOf(
                getProps(), listAllPackages(), listInstalledPackages(), listDisabledPackages(), listSystemPackages(),
                findInstalled(p), findDisabled(p), dumpPackage(p), batteryStatsCheckin(), batteryStatsText(), power(),
                deviceIdle(), dozeWhitelist(), alarms(), jobs(), memInfo(), cpuInfo(), allStandbyBuckets(), standbyBucket(p),
                backgroundRestrictedPackages(), backgroundOp(p), freeze(p), enable(p), uninstallKeepingData(p),
                installExisting(p), setBackgroundAllowed(p, true), setBackgroundAllowed(p, false),
                setStandbyBucket(p, StandbyBucket.RESTRICTED), setStandbyBucket(p, StandbyBucket.RARE),
                dozeWhitelistAdd(p), dozeWhitelistRemove(p), dozeSystemWhitelistAdd(p), dozeSystemWhitelistRemove(p), compileProfile(p),
            )
        }.forEach { assertEquals(it.display, CommandPolicy.Verdict.Allowed, CommandPolicy.check(it.argv)) }
    }

    @Test
    fun `polityka odrzuca wszystko spoza listy`() {
        listOf(
            listOf("sh", "-c", "id"),
            listOf("reboot"),
            listOf("rm", "-rf", "/sdcard"),
            listOf("pm", "clear", "com.opos.ads"),
            listOf("pm", "uninstall", "--user", "0", "com.opos.ads"), // bez -k: skasowałoby dane
            listOf("pm", "uninstall", "-k", "com.opos.ads"), // bez --user 0: wszyscy użytkownicy
            listOf("pm", "disable-user", "--user", "0", "com.opos.ads", "extra"),
            listOf("pm", "disable-user", "--user", "0", "a;b"),
            listOf("cmd", "appops", "set", "--user", "0", "com.opos.ads", "CAMERA", "allow"),
            listOf("dumpsys", "deviceidle", "whitelist", "com.opos.ads"),
            listOf("dumpsys", "batterystats", "--reset"),
            emptyList(),
        ).forEach { assertTrue("$it", CommandPolicy.check(it) is CommandPolicy.Verdict.Rejected) }
    }

    @Test
    fun `sukces zalezy od stanu telefonu a nie od tresci komunikatu`() {
        val silent = ShellResult(0, "Package com.opos.ads new state: default", "")
        assertEquals(OutcomeStatus.BLOCKED_BY_FIRMWARE, OutcomeInterpreter.interpret(listOf(silent), verified = false))
        assertEquals(OutcomeStatus.SUCCESS, OutcomeInterpreter.interpret(listOf(silent), verified = true))
        assertEquals(
            OutcomeStatus.PERMISSION_DENIED,
            OutcomeInterpreter.interpret(listOf(ShellResult(255, "", "java.lang.SecurityException: Neither user 2000 nor…")), false),
        )
        assertEquals(
            OutcomeStatus.BLOCKED_BY_FIRMWARE,
            OutcomeInterpreter.interpret(listOf(ShellResult(255, "", "java.lang.SecurityException: Cannot disable a protected package: x")), false),
        )
        // Android 17 i HyperOS 4: żaden przełącznik tego nie odblokuje, więc nie wolno odsyłać do ustawień.
        listOf(
            ShellResult(255, "", "java.lang.SecurityException: Cannot disable system packages."),
            ShellResult(1, "Failure [only root can delete system app for a particular user]", ""),
        ).forEach { assertEquals(OutcomeStatus.BLOCKED_BY_FIRMWARE, OutcomeInterpreter.interpret(listOf(it), false)) }
        assertEquals(OutcomeStatus.FAILED, OutcomeInterpreter.interpret(listOf(ShellResult(1, "", "boom")), false))
    }

    // --- pm ---

    @Test
    fun `spis pakietow laczy listy i radzi sobie ze znakami rownosci w sciezce`() {
        val all = """
            package:/system_ext/app/Ads/Ads.apk=com.opos.ads uid:10101
            package:/data/app/~~kQ==/com.example.bank-Zz==/base.apk=com.example.bank uid:10300
            package:/system/app/Old/Old.apk=com.oppo.market uid:10102,1010102
            package:/system/framework/framework-res.apk=android uid:1000
            WARNING: linker: something
            package:/bad/x.apk=com.bad name uid:1
        """.trimIndent()
        val result = PmParser.parseInventory(
            all = all,
            installed = "package:com.opos.ads\npackage:com.example.bank\npackage:android",
            disabled = "package:com.opos.ads",
            system = "package:com.opos.ads\npackage:com.oppo.market\npackage:android",
        ).associateBy { it.name.value }

        assertEquals(setOf("com.opos.ads", "com.example.bank", "com.oppo.market", "android"), result.keys)
        assertEquals(PackageState.DISABLED, result.getValue("com.opos.ads").state)
        assertEquals(PackageState.NOT_INSTALLED, result.getValue("com.oppo.market").state)
        assertEquals(10102, result.getValue("com.oppo.market").uid)
        assertEquals("/data/app/~~kQ==/com.example.bank-Zz==/base.apk", result.getValue("com.example.bank").path)
        assertFalse(result.getValue("com.example.bank").system)
        assertTrue(result.getValue("android").sharesCoreUid)
    }

    @Test
    fun `wlasciwosci i szczegoly pakietu`() {
        val props = PmParser.parseProps("[ro.product.model]: [RMX0000]\n[empty]: []\ngarbage")
        assertEquals(mapOf("ro.product.model" to "RMX0000", "empty" to ""), props)
        val details = PmParser.parseDetails(
            """
            Packages:
              Package [com.opos.ads] (abc):
                versionName=3.1.4
                firstInstallTime=2026-01-01 10:00:00
                installerPackageName=null
                install permissions:
                  android.permission.RECEIVE_BOOT_COMPLETED: granted=true
            """.trimIndent(),
        )
        assertEquals("3.1.4", details.versionName)
        assertNull(details.installer)
        assertTrue(details.startsOnBoot)
    }

    // --- dumpsys ---

    @Test
    fun `alarmy sumuja wybudzenia per pakiet`() {
        val dump = """
            Current Alarm Manager state:
              Alarm Stats:
              1000:android +1h2m3s4ms running, 1234 wakeups:
                +1m2s3ms 123 wakes 123 alarms, last -1m:
                  *walarm*:foo
              u0a101:com.opos.ads +12s345ms running, 42 wakeups:
                +1s 42 wakes 42 alarms, last -3m2s:
              u10a101:com.opos.ads +1s0ms running, 3 wakeups:
              u0a7:com.quiet +0 running, 0 wakeups:
        """.trimIndent()
        val result = AlarmParser.parseWakeups(dump)
        assertEquals(45, result[pkg("com.opos.ads")])
        assertEquals(1234, result[pkg("android")])
        assertEquals(0, result[pkg("com.quiet")])
    }

    @Test
    fun `wakelock liczy sie aplikacji ktora go zlecila`() {
        val dump = """
            Wake Locks: size=3
              PARTIAL_WAKE_LOCK              'AudioMix' ACQ=-5s (uid=1041 pid=900 ws=WorkSource{10101 com.opos.ads})
              PARTIAL_WAKE_LOCK              '*job*/x' ACQ=-1s (uid=10102 pid=22)
              SCREEN_BRIGHT_WAKE_LOCK        'Window' ACQ=-1s (uid=1000 pid=1)
        """.trimIndent()
        assertEquals(mapOf(10101 to 1, 10102 to 1), PowerParser.parsePartialWakelocks(dump))
    }

    @Test
    fun `doze rozroznia wpisy systemowe i uzytkownika`() {
        val entries = DeviceIdleParser.parseWhitelist(
            "system-excidle,com.a.idle,10001\nsystem,com.google.android.gms,10010\nuser,com.whatsapp,10200\nnonsense",
        )
        assertEquals(
            listOf(DozeEntry(pkg("com.google.android.gms"), DozeEntry.Kind.SYSTEM), DozeEntry(pkg("com.whatsapp"), DozeEntry.Kind.USER)),
            entries,
        )
        val state = DeviceIdleParser.parseState("  mLightEnabled=true  mDeepEnabled=true\n  mState=INACTIVE mLightState=INACTIVE")
        assertEquals("INACTIVE", state.deepState)
        assertEquals(true, state.enabled)
    }

    @Test
    fun `zadania sa liczone raz i maja najkrotszy okres`() {
        val dump = """
            Registered 3 jobs:
              JOB #u0a101/7: 1a2b3c com.opos.ads/.SyncJob
                PERIODIC: interval=+15m0s0ms flex=+5m0s0ms
              JOB @ns@#u0a101/8: 1a2b3d @ns@com.opos.ads/com.opos.ads.Other
                PERIODIC: interval=+1h0m0s0ms flex=+5m0s0ms
              JOB #1000/-5: ffaa com.android.systemui/.X
            Pending queue:
              JOB #u0a101/7: 1a2b3c com.opos.ads/.SyncJob
        """.trimIndent()
        val jobs = JobParser.parse(dump)
        assertEquals(2, jobs.getValue(pkg("com.opos.ads")).count)
        assertEquals(15 * 60_000L, jobs.getValue(pkg("com.opos.ads")).shortestPeriodMs)
        assertEquals(1, jobs.getValue(pkg("com.android.systemui")).count)
    }

    @Test
    fun `czas trwania w formacie androida`() {
        assertEquals(15 * 60_000L, DurationParser.parseMs("+15m0s0ms"))
        assertEquals(500L, DurationParser.parseMs("+500ms"))
        assertEquals(90_061_001L, DurationParser.parseMs("+1d1h1m1s1ms"))
        assertNull(DurationParser.parseMs("soon"))
    }

    @Test
    fun `meminfo czyta tylko PSS i przypisuje procesy do pakietow`() {
        val dump = """
            Total RSS by process:
                999,999K: com.opos.ads (pid 11)
            Total PSS by process:
                345,678K: com.android.systemui (pid 1234 / activities)
                 60,000K: com.opos.ads (pid 11)
                 35,000K: com.opos.ads:push (pid 12)
                 10,000K: com.google.android.gms.persistent (pid 13)
                  5,000K: surfaceflinger (pid 5)
            Total PSS by OOM adjustment:
                999,999K: Native
            Total RAM: 11,700,000K (status normal)
             Free RAM: 5,000,000K (  100K cached pss)
        """.trimIndent()
        val mem = MemInfoParser.parse(dump)
        assertEquals(11_700_000L, mem.totalKb)
        assertEquals(5_000_000L, mem.freeKb)
        val owners = ProcessAttribution(listOf("com.opos.ads", "com.google.android.gms", "com.android.systemui").map(::pkg))
        val ram = owners.sum(mem.byProcess, 0L, Long::plus)
        assertEquals(95_000L, ram[pkg("com.opos.ads")])
        assertEquals(10_000L, ram[pkg("com.google.android.gms")])
        assertNull(owners.owner("surfaceflinger"))
    }

    @Test
    fun `cpuinfo sumuje procesy`() {
        val cpu = CpuInfoParser.parse(
            """
            Load: 1.2 / 1.3 / 1.4
            CPU usage from 100ms to 200ms ago:
              12% 1234/com.opos.ads: 8% user + 4% kernel / faults: 12 minor
              +0.5% 99/com.opos.ads:push: 0.5% user + 0% kernel
            14% TOTAL: 9% user + 5% kernel
            """.trimIndent(),
        )
        assertEquals(12.0, cpu.getValue("com.opos.ads"), 0.001)
        assertEquals(0.5, cpu.getValue("com.opos.ads:push"), 0.001)
        assertEquals(2, cpu.size)
    }

    @Test
    fun `bateria czyta format maszynowy i uzupelnia go o prace w tle`() {
        val checkin = BatteryStatsParser.parseCheckin(
            """
            9,0,i,uid,10101,com.opos.ads
            9,0,l,bt,0,7200000,3600000,9000000,8000000,1700000000000,5000000,4000000
            9,0,l,dc,10,12,8,4,540,180,0,0,0,0
            9,10101,l,pwi,uid,45.3,0,0,0
            9,10101,c,pwi,uid,99,0,0,0
            9,1010101,l,pwi,uid,7,0,0,0
            9,0,l,pwi,scrn,120,0,0,0
            """.trimIndent(),
        )
        assertEquals(setOf(10101), checkin.byUid.keys)
        assertEquals(180.0, checkin.screenOffDischargeMah!!, 0.001)
        assertEquals(360.0, checkin.screenOnDischargeMah!!, 0.001)
        assertEquals(7_200_000L, checkin.batteryRealtimeMs)

        val text = BatteryStatsParser.parseText(
            """
              Estimated power use (mAh):
                Capacity: 7000, Computed drain: 500, actual drain: 540
                UID u0a101: 45.0 fg: 10.0 (5m) bg: 2.5 (1h) fgs: 1.5 cached: 1.0 ( cpu=44 (bg: 30) wakelock=1 )
                UID 1000: 12.5 ( cpu=12.5 )
                UID u10a5: 3 ( cpu=3 )
            """.trimIndent(),
        )
        assertEquals(setOf(10101, 1000), text.keys)
        assertEquals(5.0, text.getValue(10101).backgroundMah!!, 0.001)

        val merged = BatteryStatsParser.merge(checkin, text)
        assertEquals(45.3, merged.getValue(10101).totalMah, 0.001)
        assertEquals(5.0, merged.getValue(10101).backgroundMah!!, 0.001)
        assertNull(merged.getValue(1000).backgroundMah)
    }

    @Test
    fun `kubelki i appops`() {
        val buckets = PolicyParser.parseBuckets("com.opos.ads: 45\ncom.x: 10\ncom.weird: 77\nError: x")
        assertEquals(mapOf(pkg("com.opos.ads") to StandbyBucket.RESTRICTED, pkg("com.x") to StandbyBucket.ACTIVE), buckets)
        assertEquals(StandbyBucket.RARE, PolicyParser.parseSingleBucket(" 40\n"))
        assertEquals(setOf(pkg("com.opos.ads")), PolicyParser.parseRestrictedPackages("com.opos.ads\n"))
        assertTrue(PolicyParser.parseRestrictedPackages("No operations.\n").isEmpty())
        assertTrue(PolicyParser.isBackgroundIgnored("RUN_ANY_IN_BACKGROUND: ignore; time=+1m ago"))
        assertFalse(PolicyParser.isBackgroundIgnored("RUN_ANY_IN_BACKGROUND: allow"))
        assertFalse(PolicyParser.isBackgroundIgnored("No operations.\nDefault mode: allow"))
    }

    @Test
    fun `parsery nie wywracaja sie na smieciach`() {
        val junk = "\u0000%%% uid:\nJOB #\nUID : \npackage:\n9,,,\n: 5\n" + "x".repeat(5000)
        AlarmParser.parseWakeups(junk); PowerParser.parsePartialWakelocks(junk); JobParser.parse(junk)
        MemInfoParser.parse(junk); CpuInfoParser.parse(junk); BatteryStatsParser.parseCheckin(junk)
        BatteryStatsParser.parseText(junk); DeviceIdleParser.parseWhitelist(junk); PolicyParser.parseBuckets(junk)
        assertTrue(PmParser.parseInventory(junk, junk, junk, junk).isEmpty())
    }
}
