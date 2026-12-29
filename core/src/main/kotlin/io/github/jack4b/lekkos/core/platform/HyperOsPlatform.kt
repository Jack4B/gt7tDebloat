package io.github.jack4b.lekkos.core.platform

import io.github.jack4b.lekkos.core.model.PackageName
import io.github.jack4b.lekkos.core.model.RomRegion

/**
 * HyperOS i MIUI na telefonach Xiaomi, Redmi i POCO. Czerwone linie i baza są gotowe, ale nikt nie
 * sprawdził ich na telefonie, więc zostaje sam odczyt. Kolejny krok to [SupportLevel.TRIAL] po teście
 * z `docs/PLATFORMY.md`.
 */
object HyperOsPlatform : OemPlatform {
    override val id = "hyperos"
    override val displayName = "HyperOS / MIUI"
    override val support = SupportLevel.READ_ONLY
    override val manufacturers = setOf("xiaomi")
    override val catalogAsset = "hyperos_packages.json"
    override val unlockHint = ShellUnlockHint.XIAOMI_SECURITY_SETTINGS

    /** Nakładek `*.overlay.miui` i zasobów Wi-Fi pilnują reguły wspólne z [AndroidCore]. */
    override val criticalRules = PackageRules(
        exact = setOf(
            // Rdzeń
            "miui",
            "com.miui.system",
            "com.miui.rom",
            "com.miui.core",
            "com.android.provision",
            // Zgłaszane pętle restartów po usunięciu albo zamrożeniu
            "com.miui.securitycenter",
            "com.miui.securitycore",
            "com.miui.securityadd",
            "com.miui.powerkeeper",
            "com.miui.packageinstaller",
            "com.miui.global.packageinstaller",
            "com.android.updater",
            "com.android.htmlviewer",
            "com.google.android.ext.shared",
            // Uprawnienia i ochrona, z których korzysta Bezpieczeństwo
            "com.lbe.security.miui",
            "com.miui.guardprovider",
            "com.xiaomi.powerchecker",
            // Konto, blokada aktywacji, chmura i push
            "com.xiaomi.account",
            "com.xiaomi.finddevice",
            "com.xiaomi.micloud.sdk",
            "com.xiaomi.xmsf",
            // Pulpit z gestami, centrum sterowania, tapeta, ekran blokady
            "com.miui.home",
            "com.mi.android.globallauncher",
            "miui.systemui.plugin",
            "com.miui.notification",
            "com.xiaomi.misettings",
            "com.miui.miwallpaper",
            "com.miui.face",
            // Telefonia, Bluetooth, GPS i bezpieczny obszar procesora
            "com.xiaomi.phone",
            "com.xiaomi.bluetooth",
            "com.xiaomi.mbnloader",
            "com.miui.euicc",
            "com.xiaomi.bsp.gps.nps",
        ),
        prefixes = setOf(
            "com.miui.systemui.",
            "com.miui.core.internal.services",
            "com.miui.core.internal.editor.",
            "com.trustonic.",
        ),
    )

    override val artPackages = listOf(
        "com.android.systemui",
        "com.miui.home",
        "com.mi.android.globallauncher",
        "com.android.settings",
        "com.miui.securitycenter",
        "com.android.camera",
        "com.miui.gallery",
        "com.google.android.inputmethod.latin",
    ).map(::PackageName)

    private const val HYPER_NAME = "ro.mi.os.version.name"
    private const val HYPER_BUILD = "ro.mi.os.version.incremental"
    private const val MIUI_NAME = "ro.miui.ui.version.name"
    private const val BUILD = "ro.build.version.incremental"
    private const val REGION = "ro.miui.build.region"

    private val number = Regex("""^(?:OS|V)?(\d+(?:\.\d+)+)""")

    /** `OS2.0.204.0.VGPMIXM`: Android, dwie litery modelu, dwie regionu, dwie wariantu (XM = bez operatora). */
    private val buildCode = Regex("""\.[A-Z]{3}([A-Z]{2})[A-Z]{2}$""")

    /**
     * Tylko nazwy wersji. LineageOS na telefonach Xiaomi też ustawia `ro.miui.build.region`,
     * a bywa, że i `ro.mi.os.version.code`, więc te klucze o systemie nie świadczą.
     */
    override fun matches(props: Map<String, String>): Boolean =
        !props[HYPER_NAME].isNullOrBlank() || !props[MIUI_NAME].isNullOrBlank()

    override fun describe(props: Map<String, String>): RomInfo {
        fun prop(key: String) = props[key]?.takeIf(String::isNotBlank)
        val hyper = prop(HYPER_NAME)
        // HyperOS 1 w starszych kluczach nadal podaje „V816”, czyli numer MIUI, którego nigdy nie było.
        val build = if (hyper != null) prop(HYPER_BUILD) ?: prop(BUILD) else prop(BUILD)
        val expected = if (hyper != null) "OS" else "V"
        val version = build?.takeIf { it.startsWith(expected) }?.let(::numberOf)
            ?: hyper?.let(::numberOf)
            ?: prop(MIUI_NAME)?.let(::miuiNumber)
        return RomInfo(
            name = if (hyper != null) "HyperOS" else "MIUI",
            version = version.orEmpty(),
            region = region(build, prop(REGION)),
            buildId = build,
        )
    }

    private fun numberOf(text: String): String? = number.find(text)?.groupValues?.get(1)

    /** `V140` → 14.0, `V125` → 12.5; starsze wydania mają samo `V11`. */
    private fun miuiNumber(name: String): String {
        val digits = name.removePrefix("V")
        return if (digits.length == 3 && digits.all(Char::isDigit)) "${digits.take(2)}.${digits.last()}" else digits
    }

    /** Oznaczenie kompilacji ma pierwszeństwo; `ro.miui.region` pomijamy, bo właściciel sam ją zmienia. */
    private fun region(build: String?, marked: String?): RomRegion {
        val code = build?.let { buildCode.find(it) }?.groupValues?.get(1) ?: marked ?: return RomRegion.UNKNOWN
        return if (code.equals("CN", ignoreCase = true)) RomRegion.CHINA else RomRegion.GLOBAL
    }
}
