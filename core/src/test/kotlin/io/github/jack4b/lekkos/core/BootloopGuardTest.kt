package io.github.jack4b.lekkos.core

import io.github.jack4b.lekkos.core.model.InstalledPackage
import io.github.jack4b.lekkos.core.model.PackageState
import io.github.jack4b.lekkos.core.model.Risk
import io.github.jack4b.lekkos.core.platform.PlatformRegistry
import io.github.jack4b.lekkos.core.platform.SupportLevel
import io.github.jack4b.lekkos.core.safety.BootloopGuard
import io.github.jack4b.lekkos.core.safety.GuardContext
import io.github.jack4b.lekkos.core.safety.GuardDecision
import io.github.jack4b.lekkos.core.safety.ProtectionReason
import io.github.jack4b.lekkos.core.session.ActionType
import io.github.jack4b.lekkos.core.shell.CommandPolicy
import io.github.jack4b.lekkos.core.shell.ShellCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BootloopGuardTest {
    private val context = GuardContext(SupportLevel.FULL, setOf(pkg("io.github.jack4b.lekkos")), emptySet(), emptySet())

    private fun installed(name: String, system: Boolean = true, uid: Int = 10_100, path: String = "/system/app/x.apk") =
        InstalledPackage(pkg(name), PackageState.ENABLED, system, uid, path)

    private fun decide(action: ActionType, item: InstalledPackage, ctx: GuardContext = context) =
        BootloopGuard.evaluate(action, item, oplusCatalog[item.name], ctx)

    private val mustNeverBeTouched = listOf(
        "android", "oplus", "com.android.systemui", "com.android.settings", "com.android.phone",
        "com.android.server.telecom", "com.android.packageinstaller", "com.google.android.packageinstaller",
        "com.android.permissioncontroller", "com.google.android.permissioncontroller", "com.android.launcher",
        "com.oppo.launcher", "net.oneplus.launcher", "com.android.providers.telephony", "com.android.providers.settings",
        "com.android.mms", "com.google.android.dialer", "com.android.incallui", "com.google.android.gms", "com.google.android.webview",
        "com.oplus.appplatform", "com.oplus.exsystemservice", "com.oplus.athena", "com.oplus.battery",
        "com.oplus.cosa", "com.oplus.uiengine", "com.oplus.safecenter", "com.oplus.securitypermission",
        "com.oplus.encryption", "com.oplus.wirelesssettings", "com.coloros.simsettings", "com.oplus.face",
        "com.oplus.framework.rro.realme", "com.android.networkstack.tethering", "com.android.bluetooth",
        "com.mediatek.ims", "com.android.cellbroadcastreceiver", "com.android.systemui.overlay.x",
        "moe.shizuku.privileged.api",
    )

    @Test
    fun `krytyczne pakiety sa zablokowane dla kazdej akcji ograniczajacej`() {
        val restrictive = ActionType.entries.filter { it.restrictive }
        mustNeverBeTouched.forEach { name ->
            restrictive.forEach { action ->
                assertEquals("$action $name", GuardDecision.Denied(ProtectionReason.CRITICAL), decide(action, installed(name)))
            }
        }
    }

    @Test
    fun `proces z uprawnieniami powloki odrzuca krytyczne pakiety niezaleznie od straznika`() {
        mustNeverBeTouched.map(::pkg).forEach { name ->
            listOf(
                ShellCommand.freeze(name),
                ShellCommand.uninstallKeepingData(name),
                ShellCommand.setBackgroundAllowed(name, false),
                ShellCommand.dozeWhitelistRemove(name),
            ).forEach { assertTrue("$it", CommandPolicy.check(it.argv) is CommandPolicy.Verdict.Rejected) }
            assertEquals(CommandPolicy.Verdict.Allowed, CommandPolicy.check(ShellCommand.enable(name).argv))
        }
    }

    @Test
    fun `zaden pakiet do ruszenia z bazy nie jest krytyczny`() {
        (oplusCatalog.packages + hyperOsCatalog.packages).forEach {
            assertEquals(it.id.value, it.risk == Risk.PROTECTED, PlatformRegistry.isCriticalAnywhere(it.id))
        }
    }

    @Test
    fun `zwyklej aplikacji nie da sie odinstalowac bo nie ma skad jej przywrocic`() {
        val app = installed("com.example.bank", system = false)
        assertEquals(GuardDecision.Denied(ProtectionReason.IRREVERSIBLE), decide(ActionType.UNINSTALL, app))
        assertEquals(GuardDecision.Allowed, decide(ActionType.FREEZE, app))
    }

    @Test
    fun `nieznany pakiet systemowy mozna tylko zamrozic`() {
        val unknown = installed("com.oplus.mystery")
        assertEquals(GuardDecision.Allowed, decide(ActionType.FREEZE, unknown))
        assertEquals(GuardDecision.Denied(ProtectionReason.UNKNOWN_FREEZE_ONLY), decide(ActionType.UNINSTALL, unknown))
    }

    @Test
    fun `nieznany pakiet na prawach rdzenia i overlaye sa nietykalne`() {
        assertEquals(GuardDecision.Denied(ProtectionReason.CORE_UID), decide(ActionType.FREEZE, installed("com.oplus.corething", uid = 1000)))
        assertEquals(GuardDecision.Allowed, decide(ActionType.FREEZE, installed("com.oplus.logkit", uid = 1000)))
        assertEquals(
            GuardDecision.Denied(ProtectionReason.OVERLAY),
            decide(ActionType.FREEZE, installed("com.oplus.theme.x", path = "/product/overlay/x/x.apk")),
        )
    }

    @Test
    fun `aktywny launcher i lista uzytkownika sa chronione`() {
        val nova = installed("com.teslacoilsw.launcher", system = false)
        assertEquals(
            GuardDecision.Denied(ProtectionReason.ACTIVE_ROLE),
            decide(ActionType.FREEZE, nova, context.copy(activeRoles = setOf(nova.name))),
        )
        val ads = installed("com.opos.ads")
        assertEquals(
            GuardDecision.Denied(ProtectionReason.USER_PROTECTED),
            decide(ActionType.FREEZE, ads, context.copy(userProtected = setOf(ads.name))),
        )
    }

    @Test
    fun `na nieznanym systemie dziala tylko przywracanie`() {
        val other = context.copy(support = SupportLevel.READ_ONLY)
        val ads = installed("com.opos.ads")
        assertEquals(GuardDecision.Denied(ProtectionReason.UNSUPPORTED_PLATFORM), decide(ActionType.FREEZE, ads, other))
        assertEquals(GuardDecision.Allowed, decide(ActionType.UNFREEZE, ads, other))
    }

    @Test
    fun `swiezo dodany system rusza tylko pozycje bezpieczne i niczego nie odinstalowuje`() {
        val trial = context.copy(support = SupportLevel.TRIAL)
        val denied = GuardDecision.Denied(ProtectionReason.TRIAL_PLATFORM)
        val safe = installed("com.miui.msa.global")
        fun decide(action: ActionType, item: InstalledPackage) =
            BootloopGuard.evaluate(action, item, hyperOsCatalog[item.name], trial)

        assertEquals(GuardDecision.Allowed, decide(ActionType.FREEZE, safe))
        assertEquals(GuardDecision.Allowed, decide(ActionType.RESTRICT_BACKGROUND, safe))
        assertEquals(denied, decide(ActionType.UNINSTALL, safe))
        assertEquals("poziom Zalecane", denied, decide(ActionType.FREEZE, installed("com.miui.daemon")))
        assertEquals("spoza bazy", denied, decide(ActionType.FREEZE, installed("com.miui.nieznany")))
        assertEquals(GuardDecision.Denied(ProtectionReason.CRITICAL), decide(ActionType.FREEZE, installed("com.miui.home")))
        assertEquals(GuardDecision.Allowed, decide(ActionType.UNFREEZE, installed("com.miui.daemon")))
    }

    @Test
    fun `przywracanie dziala nawet dla pakietow krytycznych`() {
        assertEquals(GuardDecision.Allowed, decide(ActionType.REINSTALL, installed("com.android.systemui")))
        assertFalse(ActionType.REINSTALL.restrictive)
    }
}
