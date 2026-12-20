package com.theveloper.pixelplay.presentation.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.theveloper.pixelplay.data.model.SyncedLine
import com.theveloper.pixelplay.presentation.components.LyricLineRow
import com.theveloper.pixelplay.presentation.components.LyricLinePhase
import com.theveloper.pixelplay.ui.theme.PixelPlayTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A long active line (Japanese with its romanization) wraps on three lines: nothing of it may be
 * cut at the sides. Run with: ./gradlew :app:testDebugUnitTest -Ppixelplay.screenshots=true
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w392dp-h850dp-xhdpi", application = Application::class)
class LyricsLineScreenshotTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun longActiveLineIsNotCut() {
        val past = SyncedLine(0, "刻む馬蹄の音", romanization = "Kizamu batei no oto")
        val active = SyncedLine(
            4_000,
            "照り付く太陽に煽られ 上昇してく体温",
            romanization = "Teri tsuku taiyou ni afurare joushou shiteku taion"
        )
        val next = SyncedLine(9_000, "纏う蒸気は機関車", romanization = "Matou jouki wa kikansha")
        compose.setContent {
            PixelPlayTheme(darkTheme = true) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF3A2A22))
                        .padding(horizontal = 16.dp, vertical = 24.dp)
                ) {
                    listOf(
                        Triple(past, 4_000, LyricLinePhase.Past),
                        Triple(active, 9_000, LyricLinePhase.Active),
                        Triple(next, 14_000, LyricLinePhase.Future),
                    ).forEach { (line, nextTime, phase) ->
                        LyricLineRow(
                            line = line,
                            nextTime = nextTime,
                            position = 5_000L,
                            accentColor = Color.White,
                            style = MaterialTheme.typography.titleLarge.copy(fontFamily = null),
                            phase = phase,
                            onClick = {}
                        )
                    }
                }
            }
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/lyrics_long_active_line.png")
    }
}
