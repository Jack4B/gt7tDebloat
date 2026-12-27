package io.github.jack4b.lekkos.core.shell

import io.github.jack4b.lekkos.core.model.PackageName
import io.github.jack4b.lekkos.core.platform.PlatformRegistry

/**
 * Druga, niezależna linia obrony działająca po stronie procesu z uprawnieniami `shell`.
 * Przepuszcza wyłącznie komendy pasujące do zamkniętej listy szablonów, a operacje ograniczające
 * na pakietach krytycznych odrzuca nawet wtedy, gdy warstwa wyżej miałaby błąd.
 */
object CommandPolicy {

    private sealed interface Token {
        data class Literal(val text: String) : Token
        data class OneOf(val options: Set<String>) : Token
        data class Pkg(val prefix: String = "") : Token
    }

    private class Template(val tokens: List<Token>, val restrictive: Boolean)

    private val pkg = Token.Pkg()

    private fun template(vararg parts: Any, restrictive: Boolean = false) = Template(
        parts.flatMap { part ->
            when (part) {
                is String -> part.split(' ').map(Token::Literal)
                is Token -> listOf(part)
                else -> error("Nieobsługiwany element szablonu: $part")
            }
        },
        restrictive,
    )

    private val templates = listOf(
        template("getprop"),
        template("pm list packages --user 0 -u -f -U"),
        template("pm list packages --user 0"),
        template("pm list packages --user 0 -d"),
        template("pm list packages --user 0 -u -s"),
        template("pm list packages --user 0", pkg),
        template("pm list packages --user 0 -d", pkg),
        template("dumpsys package", pkg),
        template("dumpsys -t 40 batterystats -c"),
        template("dumpsys -t 40 batterystats --charged"),
        template("dumpsys -t 70 meminfo"),
        template("dumpsys", Token.OneOf(setOf("power", "deviceidle", "alarm", "jobscheduler", "cpuinfo", "usagestats"))),
        template("dumpsys deviceidle whitelist"),
        template("am get-standby-bucket --user 0"),
        template("am get-standby-bucket --user 0", pkg),
        template("cmd appops query-op --user 0 RUN_ANY_IN_BACKGROUND ignore"),
        template("cmd appops get --user 0", pkg, "RUN_ANY_IN_BACKGROUND"),

        template("pm enable --user 0", pkg),
        template("cmd package install-existing --user 0", pkg),
        template("cmd appops set --user 0", pkg, "RUN_ANY_IN_BACKGROUND allow"),
        template(
            "am set-standby-bucket --user 0", pkg,
            Token.OneOf(setOf("active", "working_set", "frequent", "rare")),
        ),
        template("dumpsys deviceidle whitelist", Token.Pkg("+")),
        template("dumpsys deviceidle sys-whitelist", Token.Pkg("+")),
        template("cmd package compile -m speed-profile -f", pkg),

        template("pm disable-user --user 0", pkg, restrictive = true),
        template("pm uninstall -k --user 0", pkg, restrictive = true),
        template("cmd appops set --user 0", pkg, "RUN_ANY_IN_BACKGROUND ignore", restrictive = true),
        template("am set-standby-bucket --user 0", pkg, "restricted", restrictive = true),
        template("dumpsys deviceidle whitelist", Token.Pkg("-"), restrictive = true),
        template("dumpsys deviceidle sys-whitelist", Token.Pkg("-"), restrictive = true),
    )

    sealed interface Verdict {
        data object Allowed : Verdict
        data class Rejected(val reason: String) : Verdict
    }

    fun check(argv: List<String>): Verdict {
        val (template, target) = templates.firstNotNullOfOrNull { candidate ->
            candidate.match(argv)?.let { candidate to it.target }
        } ?: return Verdict.Rejected("Komenda spoza listy dozwolonych")

        if (template.restrictive && target != null && PlatformRegistry.isCriticalAnywhere(target)) {
            return Verdict.Rejected("Pakiet krytyczny: $target")
        }
        return Verdict.Allowed
    }

    private class Match(val target: PackageName?)

    private fun Template.match(argv: List<String>): Match? {
        if (argv.size != tokens.size) return null
        var target: PackageName? = null
        tokens.zip(argv).forEach { (token, arg) ->
            when (token) {
                is Token.Literal -> if (token.text != arg) return null
                is Token.OneOf -> if (arg !in token.options) return null
                is Token.Pkg -> {
                    if (!arg.startsWith(token.prefix)) return null
                    target = PackageName.parse(arg.removePrefix(token.prefix)) ?: return null
                }
            }
        }
        return Match(target)
    }
}
