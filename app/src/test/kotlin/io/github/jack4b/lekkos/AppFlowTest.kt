package io.github.jack4b.lekkos

import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.jack4b.lekkos.core.FakePhone
import io.github.jack4b.lekkos.core.hyperOsPhone
import io.github.jack4b.lekkos.core.model.PackageState
import io.github.jack4b.lekkos.data.ThemeMode
import io.github.jack4b.lekkos.shizuku.ShizukuState
import io.github.jack4b.lekkos.ui.AppViewModel
import io.github.jack4b.lekkos.ui.LekkosUi
import io.github.jack4b.lekkos.ui.components.AppIconFetcher
import io.github.jack4b.lekkos.ui.components.AppIconKeyer
import io.github.jack4b.lekkos.ui.theme.LekkosTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBuild

/**
 * Cała aplikacja od kliknięcia do komendy: prawdziwy interfejs, nawigacja, baza Room i silnik.
 * Zmyślony jest tylko telefon po drugiej stronie Shizuku.
 */
@OptIn(ExperimentalTestApi::class, DelicateCoilApi::class, ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
class AppFlowTest {
    @get:Rule
    val compose = createComposeRule()

    private var phone = demoPhone()
    private val shizuku = MutableStateFlow<ShizukuState>(ShizukuState.Ready(2000))

    /** Leniwie: aplikacja sprawdza telefon zaraz po starcie, więc test najpierw ustawia jego stan. */
    private val graph: AppGraph by lazy { demoGraph(ApplicationProvider.getApplicationContext(), phone, shizuku) }

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        SingletonImageLoader.setUnsafe(
            ImageLoader.Builder(context).components {
                add(AppIconKeyer())
                add(AppIconFetcher.Factory(context.packageManager))
            }.build(),
        )
    }

    private fun launch(theme: ThemeMode = ThemeMode.DARK, wallpaper: Boolean = true) {
        runBlocking {
            graph.settings.setTheme(theme)
            graph.settings.setDynamicColor(wallpaper)
        }
        val model = AppViewModel(graph)
        compose.setContent {
            val state by model.state.collectAsStateWithLifecycle()
            LekkosTheme(state.settings) { LekkosUi(graph, model, state) }
        }
    }

    /** Praca toczy się na prawdziwych wątkach w tle, więc czekamy na tekst, a nie na zegar testu. */
    private fun waitFor(text: String, substring: Boolean = false) =
        compose.waitUntil(15_000) {
            shadowOf(Looper.getMainLooper()).idle()
            compose.onAllNodes(hasText(text, substring)).fetchSemanticsNodes().isNotEmpty()
        }

    private fun tap(text: String) {
        waitFor(text)
        compose.onAllNodes(hasText(text) and hasClickAction()).onFirst().performClick()
    }

    /** Profil leży pod dolnym przyciskiem, więc najpierw trzeba do niego przewinąć, jak na telefonie. */
    private fun openProfile(name: String) {
        compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(name))
        compose.onNode(hasText(name) and hasClickAction()).performScrollTo().performClick()
        waitFor("Podgląd zmian")
    }

    private fun runPlan() =
        compose.onNode(hasText("Zamroź ", substring = true) and hasText("pakiet", substring = true) and hasClickAction()).performClick()

    private fun shot(name: String) {
        compose.waitForIdle()
        captureScreenRoboImage("build/screenshots/$name.png")
    }

    private fun scan() {
        tap("Skanuj telefon")
        waitFor("Kondycja ColorOS 17")
        compose.mainClock.advanceTimeBy(1_500)
    }

    private fun FakePhone.frozen() = apps.filterValues { it.state == PackageState.DISABLED }.keys

    @Test
    fun `profil przechodzi przez podglad, wykonanie i cofniecie`() {
        launch()
        shot("01-start")
        scan()
        shot("02-audyt")

        openProfile("Minimalny")
        waitFor("pm disable-user --user 0 com.opos.ads")
        assertTrue("Sam podgląd niczego nie zmienia", phone.frozen().isEmpty())
        shot("03-podglad")

        runPlan()
        waitFor("Udane:", substring = true)
        shot("04-wynik")
        val frozen = phone.frozen()
        assertTrue("com.opos.ads" in frozen)
        assertTrue("com.facebook.system" in frozen)
        assertEquals("Bez pakietów krytycznych", PackageState.ENABLED, phone.state("com.oplus.appplatform"))

        tap("Cofnij")
        waitFor("Cofnięto")
        assertTrue(phone.frozen().isEmpty())
    }

    @Test
    fun `pojedyncze zamrozenie mozna cofnac ze snackbara`() {
        launch()
        scan()
        tap("Debloat")
        waitFor("Szukaj we wszystkich pakietach")
        compose.onNode(hasSetTextAction()).performTextInput("com.opos")
        compose.waitUntil(5_000) { compose.onAllNodes(hasClickAction() and hasText("wybudz", substring = true)).fetchSemanticsNodes().size == 1 }
        compose.onNode(hasClickAction() and hasText("wybudz", substring = true)).performClick()
        waitFor("Komenda")
        shot("05-szczegoly")
        tap("Zamroź")
        waitFor("Zamrożono", substring = true)
        assertEquals(PackageState.DISABLED, phone.state("com.opos.ads"))
        shot("06-snackbar")
        tap("Cofnij")
        waitFor("Cofnięto")
        assertEquals(PackageState.ENABLED, phone.state("com.opos.ads"))
    }

    @Test
    fun `agresywny profil wymaga potwierdzenia ryzyka`() {
        launch(ThemeMode.AMOLED)
        scan()
        openProfile("Agresywny")
        waitFor("Rozumiem, że wyłączę funkcje opisane przy tych pakietach")
        val confirm = compose.onNode(hasText("Zamroź ", substring = true) and hasText("pakiet", substring = true) and hasClickAction())
        confirm.assertIsNotEnabled()
        shot("07-potwierdzenie-amoled")
        tap("Rozumiem, że wyłączę funkcje opisane przy tych pakietach")
        confirm.assertIsEnabled()
    }

    @Test
    fun `zablokowane przez producenta pokazuje sie jako blad, nie jako sukces`() {
        phone.firmwareLocked += "com.opos.ads"
        launch()
        scan()
        openProfile("Minimalny")
        waitFor("pm disable-user --user 0 com.opos.ads")
        runPlan()
        waitFor("Zrobione częściowo")
        compose.onNodeWithText("Zablokowane przez producenta").assertExists()
        shot("08-czesciowo")
    }

    /** Przypadek z prawdziwego GT 7T: Spotify w użyciu i pakiet, którego ColorOS nie daje zamrozić. */
    @Test
    @Config(qualifiers = "pl-w360dp-h800dp-xxhdpi")
    fun `aplikacja w uzyciu zostaje, a zablokowana mozna ograniczyc w tle`() {
        RuntimeEnvironment.setFontScale(1.3f)
        phone.app("com.spotify.music", uid = 10_450)
        phone.usage["com.spotify.music"] = "41:10:05"
        phone.firmwareLocked += "com.opos.ads"
        launch()
        scan()
        shot("21-audyt-duza-czcionka")
        openProfile("Zalecany")
        waitFor("pm disable-user --user 0 com.opos.ads")
        compose.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText("Spotify"))
        compose.onNode(hasText("Spotify") and isToggleable()).assertIsOff()
        shot("22-w-uzyciu")
        runPlan()
        waitFor("Zrobione częściowo")
        shot("23-czesciowo-duza-czcionka")
        assertEquals(PackageState.ENABLED, phone.state("com.spotify.music"))

        tap("Ogranicz 1 pakiet")
        waitFor("Podgląd zmian")
        tap("Ogranicz 1 pakiet")
        waitFor("Udane: 1, nieudane: 0")
        assertEquals(setOf("com.opos.ads"), phone.restricted.toSet())
        tap("Gotowe")
        tap("Debloat")
        waitFor("Szukaj we wszystkich pakietach")
        compose.onNode(hasSetTextAction()).performTextInput("com.opos")
        tap("OPPO Ads")
        waitFor("Komenda")
        shot("24-szczegoly-duza-czcionka")
    }

    @Test
    fun `monitorowanie uprawnien wykrywane jest przed pierwsza zmiana`() {
        phone.permissionMonitoring = true
        launch()
        waitFor("Telefon blokuje zmiany")
        shot("09-blokada")
        tap("Pokaż kroki")
        waitFor("Wyłącz monitorowanie uprawnień")
        shot("10-konfiguracja")
    }

    @Test
    fun `na xiaomi instrukcja pasuje do telefonu jeszcze przed skanem`() {
        ShadowBuild.setManufacturer("Xiaomi")
        phone = hyperOsPhone().apply { permissionMonitoring = true }
        launch()
        waitFor("Debugowanie USB (ustawienia bezpieczeństwa)", substring = true)
        tap("Pokaż kroki")
        waitFor("Włącz ustawienia bezpieczeństwa debugowania")
        compose.onNode(hasText("ColorOS", substring = true)).assertDoesNotExist()
        shot("30-xiaomi-konfiguracja")
    }

    @Test
    fun `odmowa odinstalowania odsyla do zamrozenia`() {
        phone.uninstallBlocked = true
        launch()
        scan()
        openProfile("Minimalny")
        tap("Usuń")
        waitFor("Odinstaluj ", substring = true)
        compose.onNode(hasText("Odinstaluj ", substring = true) and hasText("pakiet", substring = true) and hasClickAction()).performClick()
        waitFor("Zamiast tego możesz je zamrozić.", substring = true)
        assertTrue(phone.apps.values.none { it.state == PackageState.NOT_INSTALLED })
        shot("31-odinstalowanie-zablokowane")
    }

    @Test
    fun `bez Shizuku nic sie nie uruchamia`() {
        shizuku.value = ShizukuState.NotRunning
        launch()
        waitFor("Najpierw połącz Shizuku")
        tap("Skanuj telefon")
        waitFor("Pokaż kroki")
        assertTrue(phone.history.isEmpty())
        shot("11-bez-shizuku")
    }

    @Test
    @Config(qualifiers = "pl-w360dp-h800dp-xxhdpi")
    fun `hyperos tylko do odczytu, z probka danych`() {
        RuntimeEnvironment.setFontScale(1.3f)
        phone = hyperOsPhone().apply {
            app("io.github.jack4b.lekkos", system = false, uid = 10_500, path = "/data/app/lekkos/base.apk")
        }
        launch()
        tap("Skanuj telefon")
        waitFor("HyperOS / MIUI: na razie tylko odczyt")
        compose.onNode(hasText("Szybkie profile")).assertDoesNotExist()
        shot("25-hyperos-audyt")
        compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("Xiaomi Analytics", substring = true))
        shot("26-hyperos-audyt-dol")

        tap("Debloat")
        waitFor("Xiaomi Analytics", substring = true)
        compose.onNode(hasText("zamrozić", substring = true)).assertDoesNotExist()
        compose.onNode(hasContentDescription("Zaznacz", substring = true)).assertDoesNotExist()
        shot("27-hyperos-debloat")
        compose.onNode(hasClickAction() and hasText("Xiaomi Analytics", substring = true)).performClick()
        waitFor("Zbiera dane o korzystaniu z telefonu", substring = true)
        compose.onNode(hasText("Zamroź") and hasClickAction()).assertDoesNotExist()
        shot("28-hyperos-szczegoly")
    }

    @Test
    fun `hyperos probka pokazuje sie w calosci przed eksportem`() {
        phone = hyperOsPhone()
        launch()
        tap("Skanuj telefon")
        waitFor("HyperOS / MIUI: na razie tylko odczyt")
        tap("Zbierz próbkę")
        waitFor("[ro.mi.os.version.name]: [OS2.0]", substring = true)
        compose.onNode(hasText("com.example.chat", substring = true)).assertDoesNotExist()
        shot("29-hyperos-probka")
        tap("Eksportuj")
        waitFor("Zapisz w Pobranych")
        assertTrue("Skan i próbka niczego nie zmieniają", phone.writes.none { "disable" in it || "uninstall" in it })
    }

    @Test
    fun `pozostale zakladki w dwoch motywach`() {
        launch(ThemeMode.AMOLED)
        scan()
        shot("12-audyt-amoled")
        openProfile("Zalecany")
        runPlan()
        waitFor("Udane:", substring = true)
        tap("Gotowe")
        // Automatyczny skan po sesji daje „Po” do porównania.
        compose.waitUntil(15_000) {
            shadowOf(Looper.getMainLooper()).idle()
            runBlocking { graph.history.firstAudit()?.id != graph.audits.latest.value?.id }
        }
        tap("Debloat")
        waitFor("Szukaj we wszystkich pakietach")
        shot("13-debloat-amoled")
        compose.onNode(hasContentDescription("Zaznacz AI Call")).performClick()
        waitFor("Zaznaczono 1")
        shot("13b-zaznaczanie")
        tap("Raporty")
        waitFor("Przed")
        compose.onNode(hasContentDescription("Kondycja systemu: 57/100", substring = true)).assertExists()
        shot("14-raporty-amoled")
        tap("Kopie")
        waitFor("Punkt Zero")
        shot("15-kopie-amoled")
        compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("Wygląd"))
        shot("16-kopie-dol-amoled")
        runBlocking { graph.settings.setTheme(ThemeMode.LIGHT) }
        shot("17-kopie-jasny")
        runBlocking { graph.settings.setDynamicColor(false) }
        shot("17b-kopie-jasny-bez-tapety")
        compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("Skrypt ratunkowy"))
        tap("Skrypt ratunkowy")
        waitFor("Zapisz w Pobranych")
        shot("18-eksport")
    }

    @Test
    @Config(qualifiers = "en-w800dp-h1100dp-xhdpi")
    fun `angielski na tablecie`() {
        launch(wallpaper = false)
        tap("Scan phone")
        waitFor("ColorOS 17 health")
        compose.mainClock.advanceTimeBy(1_500)
        shot("19-tablet-en")
        tap("Debloat")
        waitFor("Search all packages")
        shot("20-tablet-debloat-en")
    }
}
