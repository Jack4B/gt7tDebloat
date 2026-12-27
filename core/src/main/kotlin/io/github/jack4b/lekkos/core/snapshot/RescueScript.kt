package io.github.jack4b.lekkos.core.snapshot

import io.github.jack4b.lekkos.core.model.PackageName
import io.github.jack4b.lekkos.core.model.PackageState
import io.github.jack4b.lekkos.core.shell.ShellCommand

/**
 * Skrypt ratunkowy na komputer, na wypadek gdyby telefon nie dał uruchomić aplikacji.
 *
 * Każdy wiersz sprawdza stan po stronie telefonu i działa tylko wtedy, gdy czegoś brakuje. Skrypt
 * można więc puścić dowolną liczbę razy, a wersje .sh i .bat wykonują identyczne polecenia.
 */
object RescueScript {

    /** @param priority pakiety przywracane w pierwszej kolejności (znane z bazy i zmienione). */
    fun shell(snapshot: Snapshot, priority: Set<PackageName>): String = buildString {
        val lines = deviceLines(snapshot, priority)
        appendLine("#!/bin/sh")
        appendLine("# LekkOS — skrypt ratunkowy / rescue script")
        header(snapshot).forEach { appendLine("# $it") }
        appendLine("# Użycie / usage: sh $0")
        appendLine("set -u")
        appendLine("command -v adb >/dev/null 2>&1 || { echo 'Brak adb w PATH / adb not found'; exit 1; }")
        appendLine("echo 'Czekam na telefon / waiting for device...'")
        appendLine("adb wait-for-device || exit 1")
        lines.forEachIndexed { index, line ->
            appendLine("echo '[${index + 1}/${lines.size}] ${line.label}'")
            // </dev/null: adb shell inaczej połyka resztę skryptu ze standardowego wejścia.
            appendLine("adb shell \"${line.command}\" </dev/null")
        }
        appendLine("echo 'Gotowe. Uruchom telefon ponownie / Done. Reboot: adb reboot'")
    }

    fun batch(snapshot: Snapshot, priority: Set<PackageName>): String = buildString {
        val lines = deviceLines(snapshot, priority)
        appendLine("@echo off")
        appendLine("chcp 65001 >nul")
        appendLine("rem LekkOS - skrypt ratunkowy / rescue script")
        header(snapshot).forEach { appendLine("rem $it") }
        appendLine("where adb >nul 2>nul || (echo Brak adb w PATH / adb not found & pause & exit /b 1)")
        appendLine("echo Czekam na telefon / waiting for device...")
        appendLine("adb wait-for-device || exit /b 1")
        lines.forEachIndexed { index, line ->
            appendLine("echo [${index + 1}/${lines.size}] ${line.label}")
            appendLine("adb shell \"${line.command}\"")
        }
        appendLine("echo Gotowe. Uruchom telefon ponownie / Done. Reboot: adb reboot")
        appendLine("pause")
    }.replace("\n", "\r\n")

    private class Line(val label: String, val command: String)

    private fun header(snapshot: Snapshot) = listOf(
        "Telefon / device: ${snapshot.device.displayName.asComment()}, " +
            "${snapshot.device.romName.asComment()} ${snapshot.device.romVersion.asComment()}",
        "Snapshot: ${snapshot.id.asComment()}",
        "Pakiety / packages: ${snapshot.packages.count { it.state == PackageState.ENABLED }}",
    )

    /** Nagłówek pochodzi z właściwości telefonu; nie może zawierać niczego, co przerwie komentarz. */
    private fun String.asComment() = filter { it.isLetterOrDigit() || it in " .-_()/" }.take(60)

    private fun deviceLines(snapshot: Snapshot, priority: Set<PackageName>): List<Line> {
        val ordered = snapshot.packages.sortedWith(compareBy({ it.name !in priority }, { it.name }))
        val restore = ordered.filter { it.state == PackageState.ENABLED && (it.system || it.name in priority) }.map {
            val pkg = it.name
            val find = "pm list packages --user 0 -e $pkg"
            Line(
                label = pkg.value,
                command = "$find | grep -qxF package:$pkg || " +
                    "{ ${ShellCommand.installExisting(pkg).display}; ${ShellCommand.enable(pkg).display}; }",
            )
        }
        val background = ordered.filter { it.name in priority && !it.backgroundRestricted }.map {
            val query = ShellCommand.backgroundRestrictedPackages().display
            Line(
                label = "${it.name} (tlo / background)",
                command = "$query | grep -qxF ${it.name} && " +
                    ShellCommand.setBackgroundAllowed(it.name, true).display,
            )
        }
        val doze = ordered.filter { it.name in priority && it.dozeWhitelisted }.map {
            val add = if (it.dozeSystem) ShellCommand.dozeSystemWhitelistAdd(it.name) else ShellCommand.dozeWhitelistAdd(it.name)
            Line(label = "${it.name} (Doze)", command = add.display)
        }
        return restore + background + doze
    }
}
