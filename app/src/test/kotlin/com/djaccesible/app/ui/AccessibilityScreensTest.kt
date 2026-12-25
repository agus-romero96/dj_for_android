package com.djaccesible.app.ui

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onRoot
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import android.graphics.Canvas
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import org.junit.Rule
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.djaccesible.app.BrowserLocation
import com.djaccesible.app.BrowserState
import com.djaccesible.app.LibraryState
import com.djaccesible.app.MainTab
import com.djaccesible.app.UiState
import com.djaccesible.app.data.FolderContents
import com.djaccesible.app.data.FolderRef
import com.djaccesible.app.feedback.AndroidFeedbackPhrases
import com.djaccesible.app.ui.normal.FeedbackOptions
import com.djaccesible.app.ui.normal.LibraryActions
import com.djaccesible.app.ui.normal.NormalScreen
import com.djaccesible.app.ui.theme.DjTheme
import com.djaccesible.core.audio.AudioApi
import com.djaccesible.core.audio.EngineInfo
import com.djaccesible.core.domain.AudioFileFormat
import com.djaccesible.core.domain.LoadStatus
import com.djaccesible.core.domain.MixerState
import com.djaccesible.core.domain.Track
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Hito 7: la Vista Normal con fuente al 200 % y en modo oscuro, revisada con las mismas reglas que
 * Accessibility Scanner (ATF) y con reglas propias: toda parada pulsable tiene nombre y mide al
 * menos 48 dp. Guarda capturas en app/build/a11y/ para revisión visual.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h2000dp-xhdpi")
class AccessibilityScreensTest {

    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val phrases = AndroidFeedbackPhrases(ApplicationProvider.getApplicationContext())

    private val trackA = Track("a", "Canción de prueba con un título bastante largo", "Artista A", 215_000L, "content://a", AudioFileFormat.MP3)
    private val trackB = Track("b", "Otra canción", null, 180_000L, "content://b", AudioFileFormat.FLAC)

    private val mixer = MixerState()
        .withDeck(com.djaccesible.core.domain.DeckId.A) {
            it.copy(track = trackA, loadStatus = LoadStatus.Ready, durationMs = trackA.durationMs, positionMs = 61_000L, isPlaying = true)
        }
        .withDeck(com.djaccesible.core.domain.DeckId.B) {
            it.copy(track = trackB, loadStatus = LoadStatus.Ready, durationMs = trackB.durationMs, pflEnabled = true)
        }

    private val engineInfo = EngineInfo(AudioApi.AAUDIO, 48000, 256, 512, 2048, 0, 22.0, false, true, 0, 1)

    private val root = FolderRef("content://tree", "root", "Música")
    private val folderBrowser = BrowserState(
        location = BrowserLocation.Folder(listOf(root, FolderRef("content://tree", "sub", "Electrónica"))),
        roots = listOf(root),
        contents = FolderContents(
            folders = listOf(FolderRef("content://tree", "s2", "Remixes")),
            tracks = listOf(trackA, trackB),
        ),
    )

    private val noActions = LibraryActions({ _, _ -> }, {}, {}, {}, {}, {}, {})

    private fun ui(tab: MainTab, browser: BrowserState = BrowserState(roots = listOf(root))) = UiState(
        tab = tab,
        library = LibraryState.Loaded(listOf(trackA, trackB)),
        browser = browser,
        alert = "Deck A: pista cargada",
        screenReaderActive = true,
    )

    @Test fun mezcla_claro_fuente_normal() = check("mezcla_claro_1x", dark = false, fontScale = 1f) { Screen(ui(MainTab.MIX)) }

    @Test fun mezcla_oscuro_fuente_200() = check("mezcla_oscuro_2x", dark = true, fontScale = 2f) { Screen(ui(MainTab.MIX)) }

    @Test fun biblioteca_inicio_oscuro_fuente_200() =
        check("biblioteca_inicio_oscuro_2x", dark = true, fontScale = 2f) { Screen(ui(MainTab.LIBRARY)) }

    @Test fun biblioteca_carpeta_claro_fuente_200() =
        check("biblioteca_carpeta_claro_2x", dark = false, fontScale = 2f) { Screen(ui(MainTab.LIBRARY, folderBrowser)) }

    @Composable
    private fun Screen(state: UiState) {
        NormalScreen(
            mixer = mixer,
            ui = state,
            engineInfo = engineInfo,
            phrases = phrases,
            onAction = {},
            onTabSelected = {},
            libraryActions = noActions,
            feedbackOptions = FeedbackOptions(com.djaccesible.app.FeedbackSettings(), {}, {}, {}),
            onEnterBooth = {},
        )
    }

    private fun check(name: String, dark: Boolean, fontScale: Float, content: @Composable () -> Unit) = with(rule) {
        setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                DjTheme(darkTheme = dark) { content() }
            }
        }
        saveCapture(name)
        val problems = ownRules()
        assertTrue("Problemas en $name:\n" + problems.joinToString("\n"), problems.isEmpty())
        enableAccessibilityChecks()
        onRoot().tryPerformAccessibilityChecks()
        Unit
    }

    private fun saveCapture(name: String) {
        val dir = File("build/a11y").apply { mkdirs() }
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Reglas propias: nombre en cada parada pulsable y tamaño táctil mínimo de 48 dp. */
    private fun ownRules(): List<String> {
        val problems = mutableListOf<String>()
        val minPx = 48f * 2f  // xhdpi: 1 dp = 2 px
        fun visit(node: SemanticsNode) {
            val c = node.config
            val clickable = c.getOrNull(SemanticsActions.OnClick) != null
            if (clickable) {
                val label = (c.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
                    c.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }).joinToString(" ").trim()
                val b = node.touchBoundsInRoot
                if (label.isEmpty()) problems += "Sin nombre: nodo ${node.id} en $b"
                if (b.width < minPx - 1 || b.height < minPx - 1) {
                    problems += "Menor de 48 dp (${b.width / 2}x${b.height / 2} dp): \"$label\""
                }
            }
            node.children.forEach(::visit)
        }
        visit(rule.onRoot().fetchSemanticsNode())
        problems += brokenWords()
        return problems
    }

    /** Con fuente grande, ningún texto debe partirse a mitad de palabra ("Cabin / a"). */
    private fun brokenWords(): List<String> {
        val problems = mutableListOf<String>()
        fun visit(node: SemanticsNode) {
            val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
            layouts.forEach { layout ->
                val text = layout.layoutInput.text.text
                for (line in 0 until layout.lineCount - 1) {
                    val end = layout.getLineEnd(line)
                    if (end in 1 until text.length && text[end - 1].isLetterOrDigit() && text[end].isLetterOrDigit()) {
                        problems += "Palabra partida: \"$text\" en la posición $end"
                    }
                }
            }
            node.children.forEach(::visit)
        }
        visit(rule.onRoot(useUnmergedTree = true).fetchSemanticsNode())
        return problems
    }
}
