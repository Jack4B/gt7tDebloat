package io.github.jack4b.lekkos.core.platform

import io.github.jack4b.lekkos.core.model.PackageName
import io.github.jack4b.lekkos.core.model.RomRegion

/** ColorOS, realme UI i OxygenOS mają wspólny kod OPlus, więc traktujemy je jako jedną platformę. */
object OplusPlatform : OemPlatform {
    override val id = "oplus"
    override val displayName = "ColorOS / realme UI / OxygenOS"
    override val support = SupportLevel.FULL
    override val manufacturers = setOf("oppo", "realme", "oneplus")
    override val catalogAsset = "oplus_packages.json"
    override val unlockHint = ShellUnlockHint.OPLUS_PERMISSION_MONITORING

    override val criticalRules = PackageRules(
        exact = setOf(
            "oplus",
            // Rdzeń OPlus: bez tych pakietów SystemUI wpada w pętlę awarii albo znika sieć
            "com.oplus.appplatform",
            "com.heytap.appplatform",
            "com.oplus.exsystemservice",
            "com.coloros.exsystemservice",
            "com.oplus.persist.system",
            "com.oplus.uiengine",
            "com.oplus.uxdesign",
            "com.coloros.uxdesign",
            "com.oplus.cosa",
            "com.oplus.subsys",
            "com.oplus.nhs",
            "com.oplus.wirelesssettings",
            "com.coloros.wirelesssettings",
            "com.coloros.simsettings",
            "com.oplus.trafficmonitor",
            "com.oplus.notificationmanager",
            "com.coloros.notificationmanager",
            // Zasilanie i zarządca procesów
            "com.oplus.battery",
            "com.coloros.oppoguardelf",
            // Bezpieczeństwo, uprawnienia, blokada ekranu, biometria
            "com.oplus.securitypermission",
            "com.coloros.securitypermission",
            "com.oplus.safecenter",
            "com.coloros.safecenter",
            "com.oplus.encryption",
            "com.coloros.encryption",
            "com.coloros.lockassistant",
            "com.oplus.lockassistant",
            "com.oplus.face",
            "com.oneplus.faceunlock",
            "com.oplus.fingerprints.fingerprintservice",
            "com.oplus.sos",
            "com.oppo.sos",
            // Gesty i ekran ostatnich aplikacji
            "com.oplus.gesture",
            "com.coloros.recents",
            // Launchery
            "com.oplus.launcher",
            "com.oppo.launcher",
            "net.oneplus.launcher",
            // Rejestracja startowa i telefonia starszych wydań
            "com.coloros.bootreg",
            "com.oneplus.dialer",
            "com.oneplus.mms",
            "com.oneplus.contacts",
        ),
        prefixes = setOf(
            "com.oplus.athena",
            "com.coloros.athena",
            "com.oplus.framework",
            "com.oplus.systemui",
            "com.oplus.keyguard",
        ),
    )

    override val artPackages = listOf(
        "com.android.systemui",
        "com.android.launcher",
        "com.android.settings",
        "com.oplus.camera",
        "com.coloros.gallery3d",
        "com.coloros.smartsidebar",
        "com.google.android.inputmethod.latin",
    ).map(::PackageName)

    private val versionKeys = listOf(
        "ro.build.version.oplusrom",
        "ro.build.version.realmeui",
        "ro.build.version.opporom",
        "ro.oxygen.version",
    )
    private val brands = setOf("realme", "oppo", "oneplus")
    private val regionKeys = listOf(
        "ro.vendor.oplus.regionmark",
        "ro.oplus.regionmark",
        "persist.sys.oplus.region",
        "ro.oplus.pipeline.region",
    )

    override fun matches(props: Map<String, String>): Boolean =
        versionKeys.any { !props[it].isNullOrBlank() } || !props["ro.oplus.image.system_ext.area"].isNullOrBlank()

    override fun describe(props: Map<String, String>): RomInfo {
        val brand = props["ro.product.brand"].orEmpty().lowercase()
        val region = region(props)
        val version = versionKeys.firstNotNullOfOrNull { props[it]?.takeIf(String::isNotBlank) }
            .orEmpty().removePrefix("V").removePrefix("v")
        val major = version.substringBefore('.').toIntOrNull() ?: 0
        val name = when {
            brand == "oneplus" && region != RomRegion.CHINA -> "OxygenOS"
            // Od wydania 17 telefony realme dostają ColorOS pod własną nazwą.
            brand == "realme" && major < UNIFIED_COLOROS -> "realme UI"
            brand in brands || version.isNotEmpty() -> "ColorOS"
            else -> displayName
        }
        return RomInfo(name, version, region)
    }

    /** Decyduje zainstalowany ROM, nie sprzęt: telefon CN z ROM-em Global ma być Global. */
    private fun region(props: Map<String, String>): RomRegion {
        when (props["ro.oplus.image.system_ext.area"]?.lowercase()) {
            "domestic" -> return RomRegion.CHINA
            null, "" -> Unit
            else -> return RomRegion.GLOBAL
        }
        val display = props["ro.build.display.id"].orEmpty()
        if ("(CN" in display) return RomRegion.CHINA
        if ("(EX" in display) return RomRegion.GLOBAL
        val mark = regionKeys.firstNotNullOfOrNull { props[it]?.takeIf(String::isNotBlank) }
            ?: return RomRegion.UNKNOWN
        return if (mark.equals("CN", ignoreCase = true)) RomRegion.CHINA else RomRegion.GLOBAL
    }

    private const val UNIFIED_COLOROS = 17
}
