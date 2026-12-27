package io.github.jack4b.lekkos.core.report

import io.github.jack4b.lekkos.core.model.PackageName

/**
 * Anonimizuje raport błędu, zanim ktokolwiek go zobaczy. Działa zachłannie: lepiej zamazać za dużo
 * niż wypuścić numer IMEI. [publicPackages] to pakiety z bazy i z systemu — ich nazwy są potrzebne
 * do naprawy błędu, a nic nie mówią o właścicielu telefonu.
 */
class Redactor(private val publicPackages: Set<PackageName>) {

    private val rules = listOf(
        Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""") to "<email>",
        Regex("""\b(?:[0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}\b""") to "<mac>",
        Regex("""\b(?:(?:25[0-5]|2[0-4]\d|1?\d?\d)\.){3}(?:25[0-5]|2[0-4]\d|1?\d?\d)\b""") to "<ip>",
        // Wymaga dwóch „::” albo co najmniej pięciu grup, żeby nie zamazywać godzin typu 12:30:45.
        Regex("""\b(?:[0-9A-Fa-f]{1,4}:){5,7}[0-9A-Fa-f]{1,4}\b|\b[0-9A-Fa-f]{1,4}(?::[0-9A-Fa-f]{1,4})*::[0-9A-Fa-f:]*""") to "<ip>",
        Regex("""(?i)\b(serial(?:no)?|imei|meid|imsi|iccid|android_id|ssid|bssid)\b(\]?\s*[:=]\s*\[?)"?[^\s,\]"]+""") to "$1$2<ukryte>",
        Regex("""/(?:storage/emulated/\d+|sdcard|data/media/\d+)/[^\s:'")]+""") to "<ścieżka>",
        Regex("""content://[^\s'")]+""") to "<uri>",
        Regex("""\b[0-9a-fA-F]{16,}\b""") to "<id>",
        // IMEI, numery telefonów, ICCID. Znaczniki czasu w ms mają 13 cyfr i też znikają.
        Regex("""(?<![\w.])\+?\d(?:[ -]?\d){8,19}(?![\w.])""") to "<numer>",
    )
    private val packageLike = Regex("""\b[a-zA-Z][a-zA-Z0-9_]*(?:\.[a-zA-Z0-9_]+){1,}\b""")
    private val publicNames = publicPackages.mapTo(HashSet()) { it.value }

    /** Przestrzenie nazw samego kodu i systemu: potrzebne, żeby ślad stosu miał sens. */
    private val codePrefixes = listOf(
        "io.github.jack4b.lekkos", "android.", "androidx.", "com.android.", "java.", "javax.", "kotlin.",
        "kotlinx.", "dalvik.", "libcore.", "sun.", "rikka.", "moe.shizuku.", "coil3.", "ro.", "dumpsys.",
    )

    /** @param installed pakiety z tego telefonu; te spoza [publicPackages] zdradzają, czego ktoś używa. */
    fun redact(text: String, installed: Set<PackageName> = emptySet()): String {
        val aliases = HashMap<String, String>()
        val installedNames = installed.mapTo(HashSet()) { it.value }
        val withoutApps = packageLike.replace(text) { match ->
            val name = match.value
            val owner = installedNames.firstOrNull { name == it || name.startsWith("$it.") }
            when {
                owner == null || owner in publicNames || codePrefixes.any(name::startsWith) -> name
                else -> aliases.getOrPut(owner) { "<aplikacja-${aliases.size + 1}>" }
            }
        }
        return rules.fold(withoutApps) { acc, (pattern, replacement) -> pattern.replace(acc, replacement) }
    }
}
