package io.github.jack4b.lekkos.core

import io.github.jack4b.lekkos.core.report.Redactor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportRedactionTest {
    private val redactor = Redactor(setOf(pkg("com.opos.ads"), pkg("com.android.systemui")))

    @Test
    fun `dane osobowe znikaja`() {
        val secrets = listOf(
            "jan.kowalski@example.com", "352099001761481", "+48 601 234 567", "192.168.1.17", "aa:bb:cc:dd:ee:ff",
            "fe80::1ff:fe23:4567:890a", "9774d56d682e549c", "/storage/emulated/0/DCIM/wakacje.jpg", "content://media/external/12",
            "RZCX71ABCDE", "MojeWifi",
        )
        val log = """
            user=${secrets[0]} imei: ${secrets[1]} tel ${secrets[2]}
            ip ${secrets[3]} mac ${secrets[4]} v6 ${secrets[5]}
            id ${secrets[6]} file ${secrets[7]} uri ${secrets[8]}
            [ro.serialno]: [${secrets[9]}] SSID="${secrets[10]}"
        """.trimIndent()
        val clean = redactor.redact(log)
        secrets.forEach { assertFalse("Wyciekło: $it\n$clean", it in clean) }
    }

    @Test
    fun `prywatne aplikacje dostaja aliasy a systemowe zostaja`() {
        val clean = redactor.redact(
            "freeze com.opos.ads ok; crash in org.dating.secret and org.dating.secret.push, pl.bank.app failed",
            installed = setOf(pkg("com.opos.ads"), pkg("org.dating.secret"), pkg("pl.bank.app")),
        )
        assertEquals("freeze com.opos.ads ok; crash in <aplikacja-1> and <aplikacja-1>, <aplikacja-2> failed", clean)
    }

    @Test
    fun `slad stosu i komendy pozostaja czytelne`() {
        val trace = """
            java.lang.IllegalStateException: boom
                at io.github.jack4b.lekkos.core.engine.SessionEngine.execute(SessionEngine.kt:74)
                at androidx.compose.runtime.Recomposer.run(Recomposer.kt:1023)
            pm disable-user --user 0 com.opos.ads -> exit 255 at 12:30:45
        """.trimIndent()
        assertEquals(trace, redactor.redact(trace, setOf(pkg("com.opos.ads"))))
        assertTrue("0.0.0.0" !in redactor.redact("bind 0.0.0.0"))
    }
}
