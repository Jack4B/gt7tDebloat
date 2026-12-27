package io.github.jack4b.lekkos.core.report

import kotlin.math.roundToInt

internal object MarkdownWriter {
    fun write(blocks: List<Block>): String = buildString {
        var barsOpen = false
        blocks.forEach { block ->
            if (barsOpen && block !is Block.Bars) {
                appendLine()
                barsOpen = false
            }
            when (block) {
                is Block.Title -> appendLine("# ${escape(block.text)}\n")
                is Block.Heading -> appendLine("## ${escape(block.text)}\n")
                is Block.Text -> appendLine("${escape(block.text)}\n")
                is Block.Table -> {
                    row(block.header)
                    appendLine("|" + block.header.joinToString("") { " --- |" })
                    block.rows.forEach { row(it) }
                    appendLine()
                }
                is Block.Bars -> {
                    if (!barsOpen) {
                        appendLine("| | | | |\n| --- | ---: | ---: | --- |")
                        barsOpen = true
                    }
                    row(listOf(block.title, block.before, block.after, block.verdict))
                }
            }
        }
    }.trimEnd() + "\n"

    private fun StringBuilder.row(cells: List<String>) {
        appendLine(cells.joinToString(" | ", "| ", " |") { escape(it) })
    }

    // Etykiety aplikacji są cudzym tekstem: nie mogą rozbić tabeli ani wstawić znaczników HTML.
    private fun escape(text: String): String = text
        .replace("\\", "\\\\")
        .replace("|", "\\|")
        .replace("<", "&lt;")
        .replace("`", "\\`")
        .replace(Regex("[\\r\\n]+"), " ")
}

internal object HtmlWriter {
    private val css = """
        :root{color-scheme:light dark;--bg:#f7faf9;--card:#fff;--ink:#0f1c1b;--mute:#55706d;--line:#d5e2e0;--before:#9db3b0;--after:#0f8f84}
        @media(prefers-color-scheme:dark){:root{--bg:#000;--card:#0e1615;--ink:#e3efed;--mute:#93aca9;--line:#223230;--before:#566b68;--after:#6fd8cb}}
        *{box-sizing:border-box}
        body{margin:0 auto;padding:28px 18px 60px;max-width:1040px;background:var(--bg);color:var(--ink);font:16px/1.5 system-ui,sans-serif}
        h1{font-size:1.9rem;line-height:1.15;margin:0 0 6px}h2{font-size:1.25rem;margin:36px 0 10px}
        p{margin:6px 0;color:var(--mute)}
        .t{overflow-x:auto;background:var(--card);border:1px solid var(--line);border-radius:14px;margin:12px 0}
        table{border-collapse:collapse;width:100%;font-size:.9rem}
        th,td{text-align:left;vertical-align:top;padding:9px 13px;border-bottom:1px solid var(--line);overflow-wrap:anywhere;min-width:84px}
        tr:last-child td{border-bottom:0}th{color:var(--mute);font-weight:600}
        .b{margin:14px 0}.b strong{display:block;margin-bottom:5px}
        .r{display:flex;align-items:center;gap:10px;font-variant-numeric:tabular-nums;margin:3px 0}
        .r i{height:12px;border-radius:0 4px 4px 0;background:var(--before);min-width:2px}.r.a i{background:var(--after)}
        .r .w{flex:1}.r span{min-width:86px}
        @media print{:root{--bg:#fff;--card:#fff;--ink:#000;--mute:#444;--line:#bbb;--before:#999;--after:#0f8f84}
        body{max-width:none;padding:0;font-size:11px}tr,.b{break-inside:avoid}*{print-color-adjust:exact;-webkit-print-color-adjust:exact}}
    """.trimIndent()

    fun write(blocks: List<Block>, lang: Lang): String = buildString {
        val title = (blocks.firstOrNull { it is Block.Title } as? Block.Title)?.text.orEmpty()
        appendLine("<!DOCTYPE html>")
        appendLine("<html lang=\"${lang.name.lowercase()}\"><head><meta charset=\"utf-8\">")
        appendLine("<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">")
        // Raport jest samowystarczalny; polityka CSP pilnuje, żeby nic nie pobrał z sieci.
        appendLine("<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; style-src 'unsafe-inline'\">")
        appendLine("<title>${escape(title)}</title><style>\n$css\n</style></head><body>")
        blocks.forEach { block ->
            when (block) {
                is Block.Title -> appendLine("<h1>${escape(block.text)}</h1>")
                is Block.Heading -> appendLine("<h2>${escape(block.text)}</h2>")
                is Block.Text -> appendLine("<p>${escape(block.text)}</p>")
                is Block.Table -> table(block)
                is Block.Bars -> bars(block, lang)
            }
        }
        appendLine("</body></html>")
    }

    private fun StringBuilder.table(block: Block.Table) {
        append("<div class=\"t\"><table><thead><tr>")
        block.header.forEach { append("<th>${escape(it)}</th>") }
        append("</tr></thead><tbody>")
        block.rows.forEach { row ->
            append(row.joinToString("", "<tr>", "</tr>") { "<td>${escape(it)}</td>" })
        }
        appendLine("</tbody></table></div>")
    }

    private fun StringBuilder.bars(block: Block.Bars, lang: Lang) {
        val before = if (lang == Lang.PL) "Przed" else "Before"
        val after = if (lang == Lang.PL) "Po" else "After"
        append("<div class=\"b\"><strong>${escape(block.title)} (${escape(block.verdict)})</strong>")
        append("<div class=\"r\"><span>$before: ${escape(block.before)}</span><div class=\"w\"><i style=\"display:block;width:${percent(block.beforeShare)}%\"></i></div></div>")
        append("<div class=\"r a\"><span>$after: ${escape(block.after)}</span><div class=\"w\"><i style=\"display:block;width:${percent(block.afterShare)}%\"></i></div></div>")
        appendLine("</div>")
    }

    private fun percent(share: Double) = (share.coerceIn(0.0, 1.0) * 100).roundToInt()

    private fun escape(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")
}
