package io.github.jack4b.lekkos.core.report

import io.github.jack4b.lekkos.core.analysis.AuditComparison
import io.github.jack4b.lekkos.core.analysis.AuditReport
import io.github.jack4b.lekkos.core.analysis.Explainer
import io.github.jack4b.lekkos.core.analysis.PackageAudit
import io.github.jack4b.lekkos.core.analysis.PackageFilter
import io.github.jack4b.lekkos.core.model.PackageState
import io.github.jack4b.lekkos.core.platform.PlatformRegistry
import io.github.jack4b.lekkos.core.platform.supportLevel
import io.github.jack4b.lekkos.core.model.RomRegion
import io.github.jack4b.lekkos.core.session.SessionRecord
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class ReportBundle(
    val schema: Int = 1,
    val generatedAt: Long,
    val audit: AuditReport,
    val comparison: AuditComparison? = null,
    val session: SessionRecord? = null,
)

enum class ReportFormat(val extension: String, val mime: String) {
    MARKDOWN("md", "text/markdown"),
    HTML("html", "text/html"),
    JSON("json", "application/json"),
}

/** Neutralny opis treści. Dzięki niemu Markdown i HTML zawsze mówią dokładnie to samo. */
internal sealed interface Block {
    data class Title(val text: String) : Block
    data class Heading(val text: String) : Block
    data class Text(val text: String) : Block
    data class Table(val header: List<String>, val rows: List<List<String>>) : Block

    /** Wynik Przed/Po rysowany jako paski w HTML i jako tabela w Markdown. */
    data class Bars(val title: String, val before: String, val after: String, val beforeShare: Double, val afterShare: Double, val verdict: String) : Block
}

class ReportRenderer(private val lang: Lang, private val zone: ZoneId = ZoneId.systemDefault()) {
    private val texts = Texts(lang)
    private val explainer = Explainer(lang)
    private val time = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
    }

    fun render(bundle: ReportBundle, format: ReportFormat): String = when (format) {
        ReportFormat.MARKDOWN -> MarkdownWriter.write(blocks(bundle))
        ReportFormat.HTML -> HtmlWriter.write(blocks(bundle), lang)
        ReportFormat.JSON -> json.encodeToString(bundle)
    }

    private fun format(epochMs: Long) = time.format(Instant.ofEpochMilli(epochMs).atZone(zone))

    private fun blocks(bundle: ReportBundle): List<Block> = buildList {
        val audit = bundle.audit
        val device = audit.device
        val canChange = PlatformRegistry.byId(device.platformId).supportLevel.canModify
        add(Block.Title(texts.t("Raport LekkOS", "LekkOS report") + ": ${device.displayName}"))
        add(Block.Text(texts.t("Wygenerowano", "Generated") + " ${format(bundle.generatedAt)}"))
        add(
            Block.Table(
                listOf(texts.t("Telefon", "Phone"), ""),
                listOf(
                    listOf("Model", "${device.brand} ${device.model}".trim()),
                    listOf("System", "${device.romName} ${device.romVersion}, Android ${device.androidRelease}"),
                    listOf(texts.t("Wariant", "Variant"), region(device.region)),
                    listOf(texts.t("Kompilacja", "Build"), device.buildId),
                ),
            ),
        )

        bundle.comparison?.let { addComparison(it) }
        bundle.session?.let { addSession(it) }

        val s = audit.summary
        add(Block.Heading(texts.t("Stan z ", "State as of ") + format(audit.createdAt)))
        add(
            Block.Table(
                listOf(texts.t("Pomiar", "Measurement"), texts.t("Wartość", "Value")),
                if (!audit.rated) unratedRows(audit) else listOfNotNull(
                    listOf(texts.t("Kondycja systemu", "System health"), "${s.healthScore}/100"),
                    listOf(texts.t("Aktywne zbędne pakiety", "Active bloatware"), "${s.activeBloat}"),
                    listOf(texts.t("Zamrożone / odinstalowane", "Frozen / uninstalled"), "${s.frozen} / ${s.removed}"),
                    s.bloatRamKb?.let { listOf(texts.t("RAM zbędnych pakietów", "Bloatware RAM"), texts.megabytes(it)) },
                    s.bloatWakeups?.let {
                        listOf(
                            texts.t("Wybudzenia od startu telefonu", "Wakeups since boot"),
                            "$it (${texts.decimal(s.bloatWakeupsPerHour ?: 0.0)}/h)",
                        )
                    },
                    s.bloatPowerMah?.let { listOf(texts.t("Energia od ładowania", "Energy since charge"), "${texts.decimal(it)} mAh") },
                    s.screenOffDischargeMah?.let {
                        listOf(texts.t("Zużycie całego telefonu przy zgaszonym ekranie", "Whole phone, screen-off drain"), "${texts.decimal(it)} mAh")
                    },
                ),
            ),
        )
        if (audit.missingSources.isNotEmpty()) {
            add(
                Block.Text(
                    texts.t("Telefon nie udostępnił danych: ", "The phone did not provide: ") +
                        audit.missingSources.sorted().joinToString { texts.source(it) } + ".",
                ),
            )
        }

        if (!audit.rated) {
            add(
                Block.Text(
                    texts.t(
                        "LekkOS nie ma jeszcze bazy pakietów dla tego systemu, więc niczego nie ocenia.",
                        "LekkOS has no package database for this system yet, so it does not rate anything.",
                    ),
                ),
            )
            val busiest = audit.packages.filter(PackageFilter.BACKGROUND::matches).sortedByDescending { it.impact }.take(TOP_UNRATED)
            if (busiest.isNotEmpty()) {
                add(Block.Heading(texts.t("Najbardziej aktywne w tle", "Most active in the background")))
                add(packageTable(busiest, canChange))
            }
        }
        val active = audit.packages.filter { it.isActiveBloat }.sortedByDescending { it.impact }
        if (active.isNotEmpty()) {
            add(Block.Heading(texts.t("Aktywne zbędne pakiety", "Active bloatware")))
            add(packageTable(active, canChange))
        }
        val inactive = audit.packages
            .filter { it.known && it.pkg.state != PackageState.ENABLED }
        if (inactive.isNotEmpty()) {
            add(Block.Heading(texts.t("Zamrożone i odinstalowane", "Frozen and uninstalled")))
            add(
                Block.Table(
                    listOf(texts.t("Aplikacja", "App"), texts.t("Pakiet", "Package"), texts.t("Stan", "State")),
                    inactive.map { listOf(it.label, it.name.value, texts.state(it.pkg.state)) },
                ),
            )
        }
    }

    private fun unratedRows(audit: AuditReport) = listOfNotNull(
        listOf(texts.t("Włączone pakiety", "Enabled packages"), "${audit.packages.count { it.pkg.state == PackageState.ENABLED }}"),
        listOf(texts.t("Aktywne w tle", "Active in the background"), "${audit.packages.count(PackageFilter.BACKGROUND::matches)}"),
        audit.summary.freeRamKb?.let { listOf(texts.t("Wolny RAM", "Free RAM"), texts.megabytes(it)) },
    )

    private fun MutableList<Block>.addComparison(comparison: AuditComparison) {
        add(Block.Heading(texts.t("Przed i po", "Before and after")))
        add(Block.Text("${format(comparison.beforeAt)} → ${format(comparison.afterAt)}"))
        comparison.rows.forEach { row ->
            val top = maxOf(row.before, row.after).takeIf { it > 0 } ?: 1.0
            add(
                Block.Bars(
                    title = texts.metric(row.metric),
                    before = texts.metricValue(row.metric, row.before),
                    after = texts.metricValue(row.metric, row.after),
                    beforeShare = row.before / top,
                    afterShare = row.after / top,
                    verdict = when {
                        row.delta == 0.0 -> texts.t("bez zmian", "no change")
                        row.improved -> texts.t("lepiej", "better")
                        else -> texts.t("gorzej", "worse")
                    },
                ),
            )
        }
        if (!comparison.wakeupsReliable) {
            add(
                Block.Text(
                    texts.t(
                        "Tempo wybudzeń jest wstępne: między skanami minęło mniej niż 30 minut.",
                        "The wakeup rate is preliminary: less than 30 minutes passed between scans.",
                    ),
                ),
            )
        }
    }

    private fun MutableList<Block>.addSession(session: SessionRecord) {
        add(Block.Heading(texts.session(session.kind) + ", " + format(session.startedAt)))
        add(
            Block.Text(
                texts.t("Udane: ", "Succeeded: ") + "${session.succeeded}, " +
                    texts.t("nieudane: ", "failed: ") + "${session.failed}",
            ),
        )
        add(
            Block.Table(
                listOf(
                    texts.t("Pakiet", "Package"), texts.t("Akcja", "Action"),
                    texts.t("Wynik", "Result"), texts.t("Komendy", "Commands"),
                ),
                session.results.map { result ->
                    listOf(
                        result.pkg.value,
                        texts.action(result.action),
                        texts.outcome(result.status) + (result.protection?.let { ": ${texts.protection(it)}" } ?: ""),
                        result.commands.joinToString("; ") { log ->
                            "${log.command} → ${log.output.lineSequence().firstOrNull().orEmpty().ifBlank { "${log.exitCode}" }}"
                        },
                    )
                },
            ),
        )
    }

    private fun packageTable(items: List<PackageAudit>, canChange: Boolean) = Block.Table(
        listOf(
            texts.t("Aplikacja", "App"), texts.t("Pakiet", "Package"), texts.t("Kategoria", "Category"),
            texts.t("Ryzyko", "Risk"), texts.t("Wpływ", "Impact"), texts.t("Wyjaśnienie", "Explanation"),
        ),
        items.map {
            listOf(it.label, it.name.value, texts.category(it.category), texts.risk(it.risk), "${it.impact}", explainer.explain(it, canChange))
        },
    )

    private fun region(value: RomRegion) = when (value) {
        RomRegion.GLOBAL -> "Global"
        RomRegion.CHINA -> texts.t("Chiny", "China")
        RomRegion.UNKNOWN -> texts.t("nieustalony", "unknown")
    }

    private companion object {
        const val TOP_UNRATED = 20
    }
}
