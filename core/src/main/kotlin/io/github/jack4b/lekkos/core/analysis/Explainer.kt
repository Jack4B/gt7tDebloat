package io.github.jack4b.lekkos.core.analysis

import io.github.jack4b.lekkos.core.model.PackageState
import io.github.jack4b.lekkos.core.model.Risk
import io.github.jack4b.lekkos.core.report.Lang
import io.github.jack4b.lekkos.core.report.Texts
import io.github.jack4b.lekkos.core.report.plural

/** Zamienia pomiary na jedno zdanie po ludzku: „42 wybudzenia, 95 MB RAM; można bezpiecznie zamrozić”. */
class Explainer(lang: Lang) {
    private val texts = Texts(lang)
    private val lang = lang

    /** Bez [canChange] zostają same pomiary: nie radzimy zamrażać tam, gdzie aplikacja tego nie robi. */
    fun explain(item: PackageAudit, canChange: Boolean = true): String {
        val facts = facts(item)
        val measured = when {
            item.pkg.state != PackageState.ENABLED -> texts.t("Nie działa", "Not running")
            facts.isEmpty() -> texts.t("Nie widać aktywności w tle", "No background activity seen")
            else -> facts.joinToString(", ")
        }
        val silent = !canChange && item.protection == null && item.pkg.state == PackageState.ENABLED
        return if (silent) "$measured." else "$measured; ${advice(item)}."
    }

    fun facts(item: PackageAudit): List<String> = buildList {
        val m = item.metrics
        m.wakeups?.takeIf { it > 0 }?.let {
            add("$it " + lang.plural(it, texts.t("wybudzenie", "wakeup"), "wybudzenia", texts.t("wybudzeń", "wakeups")))
        }
        m.ramKb?.takeIf { it >= 1024 }?.let { add("${texts.megabytes(it)} RAM") }
        m.jobs?.takeIf { it > 0 }?.let {
            add(
                "$it " + lang.plural(
                    it,
                    texts.t("zadanie w tle", "background job"),
                    "zadania w tle",
                    texts.t("zadań w tle", "background jobs"),
                ),
            )
        }
        (m.backgroundPowerMah ?: m.powerMah)?.takeIf { it >= 1 }?.let {
            add("${texts.decimal(it)} mAh " + if (m.backgroundPowerMah != null) texts.t("w tle", "in background") else texts.t("łącznie", "total"))
        }
        m.wakelocks?.takeIf { it > 0 }?.let { add(texts.t("blokuje uśpienie", "holding a wakelock")) }
    }

    private fun advice(item: PackageAudit): String = when {
        item.protection != null -> texts.t("pakiet chroniony", "protected package")
        item.pkg.state != PackageState.ENABLED -> texts.t("można przywrócić w każdej chwili", "can be restored at any time")
        else -> when (item.risk) {
            Risk.SAFE -> texts.t("można bezpiecznie zamrozić", "safe to freeze")
            Risk.RECOMMENDED -> texts.t("można zamrozić, jeśli tego nie używasz", "fine to freeze if you don't use it")
            Risk.ADVANCED -> texts.t("zamrożenie wyłączy opisaną funkcję", "freezing turns off the feature described")
            Risk.EXPERT -> texts.t("może zepsuć inne funkcje, najpierw zamroź na próbę", "may break other features, try freezing first")
            Risk.PROTECTED -> texts.t("pakiet chroniony", "protected package")
            null -> texts.t("brak w bazie, zostaw, jeśli nie masz pewności", "not in the database, leave it if unsure")
        }
    }
}
