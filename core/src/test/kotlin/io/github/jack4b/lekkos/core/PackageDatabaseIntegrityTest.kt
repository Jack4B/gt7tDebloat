package io.github.jack4b.lekkos.core

import io.github.jack4b.lekkos.core.catalog.CatalogException
import io.github.jack4b.lekkos.core.catalog.CatalogParser
import io.github.jack4b.lekkos.core.catalog.CatalogProblem
import io.github.jack4b.lekkos.core.catalog.Profile
import io.github.jack4b.lekkos.core.model.Category
import io.github.jack4b.lekkos.core.model.Risk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PackageDatabaseIntegrityTest {
    private val text = asset("oplus_packages.json")

    @Test
    fun `baza nie ma duplikatow i ma pelne opisy w obu jezykach`() {
        val entries = oplusCatalog.packages
        assertTrue("Baza jest podejrzanie mała: ${entries.size}", entries.size > 250)
        assertEquals(entries.size, entries.map { it.id.value.lowercase() }.toSet().size)
        entries.forEach {
            assertTrue("${it.id}: krótki opis PL", it.descriptionPl.length >= 8)
            assertTrue("${it.id}: krótki opis EN", it.descriptionEn.length >= 8)
            assertNotEquals("${it.id}: opis nieprzetłumaczony", it.descriptionPl, it.descriptionEn)
            assertFalse("${it.id}: polskie znaki w EN", Regex("[ąćęłńóśźż]").containsMatchIn(it.descriptionEn))
            assertNotEquals("${it.id}: UNKNOWN to nie kategoria", Category.UNKNOWN, it.category)
        }
    }

    @Test
    fun `profile nie zawieraja eksperckich ani chronionych`() {
        Profile.entries.forEach { profile ->
            val members = oplusCatalog.packages.filter(profile::includes)
            assertTrue("$profile jest pusty", members.isNotEmpty())
            assertTrue("$profile", members.all { it.risk < Risk.EXPERT })
        }
        val minimal = oplusCatalog.packages.filter(Profile.MINIMAL::includes)
        assertTrue(minimal.all { it.risk == Risk.SAFE })
        assertTrue(minimal.all(Profile.RECOMMENDED::includes))
    }

    @Test
    fun `pakiety od ktorych zaleza widzety coloros 17 sa eksperckie`() {
        listOf(
            "com.oplus.aiwidgets", "com.oplus.smartengine", "com.oplus.metis", "com.oplus.ohome", "com.oplus.matrix",
            "com.oplus.pantanal.ums", "com.coloros.assistantscreen", "com.nearme.instant.card", "com.oplus.customize.coreapp",
        ).forEach { assertEquals(it, Risk.EXPERT, oplusCatalog[pkg(it)]?.risk) }
    }

    @Test
    fun `import odrzuca bledne pliki`() {
        fun problem(json: String, platform: String? = "oplus", newerThan: Int? = null) =
            assertThrows(CatalogException::class.java) { CatalogParser.parse(json, platform, newerThan) }.problem

        val entry = """{"id":"com.opos.ads","name":"A","category":"ADS","risk":"SAFE","pl":"opis","en":"text"}"""
        fun catalog(vararg packages: String, schema: Int = 1, platform: String = "oplus") =
            """{"schema":$schema,"platform":"$platform","version":20300101,"packages":[${packages.joinToString()}]}"""

        assertEquals(CatalogProblem.MALFORMED, problem("nope"))
        assertEquals(CatalogProblem.MALFORMED, problem(catalog(entry.replace("com.opos.ads", "x; reboot"))))
        assertEquals(CatalogProblem.WRONG_SCHEMA, problem(catalog(entry, schema = 2)))
        assertEquals(CatalogProblem.UNKNOWN_PLATFORM, problem(catalog(entry, platform = "symbian")))
        assertEquals(CatalogProblem.EMPTY, problem(catalog()))
        assertEquals(CatalogProblem.DUPLICATES, problem(catalog(entry, entry)))
        assertEquals(CatalogProblem.MISSING_DESCRIPTION, problem(catalog(entry.replace("\"opis\"", "\" \""))))
        assertEquals(CatalogProblem.NOT_NEWER, problem(text, newerThan = oplusCatalog.version))
        // Obca baza nie może oznaczyć SystemUI jako bezpiecznego.
        assertEquals(CatalogProblem.RISK_CONFLICT, problem(catalog(entry.replace("com.opos.ads", "com.android.systemui"))))
    }
}
