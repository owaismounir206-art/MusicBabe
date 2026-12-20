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
import com.theveloper.pixelplay.data.model.SyncedWord
import com.theveloper.pixelplay.presentation.components.LyricLinePhase
import com.theveloper.pixelplay.presentation.components.LyricLineRow
import com.theveloper.pixelplay.presentation.components.LyricsStyle
import com.theveloper.pixelplay.presentation.components.PlainLyricsLine
import com.theveloper.pixelplay.ui.theme.PixelPlayTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Every lyrics style with a word-timed active line caught in the middle of a word, plus one plain
 * verse. Run with: ./gradlew :app:testDebugUnitTest -Ppixelplay.screenshots=true
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w392dp-h850dp-xhdpi", application = Application::class)
class LyricsStylesScreenshotTest(private val lyricsStyle: LyricsStyle) {

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun styles(): List<Array<Any>> = LyricsStyle.entries.map { arrayOf<Any>(it) }
    }

    @get:Rule
    val compose = createComposeRule()

    private fun timed(start: Int, text: String, stepMs: Int = 500): SyncedLine {
        val words = text.split(" ").mapIndexed { index, word ->
            SyncedWord(time = start + index * stepMs, word = word)
        }
        return SyncedLine(time = start, line = text, words = words)
    }

    @Test
    fun styleRendersActiveLineAndNeighbours() {
        val past = timed(0, "Down by the river we waited")
        val active = timed(4_000, "for the light to come over the hill")
        val next = timed(9_000, "and the night let go of us")
        val second = timed(13_000, "Somebody sang it back to me")
        compose.setContent {
            PixelPlayTheme(darkTheme = true) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF1F2430))
                        .padding(horizontal = 16.dp, vertical = 24.dp)
                ) {
                    listOf(
                        Triple(past, 4_000, LyricLinePhase.Past) to 1,
                        Triple(active, 9_000, LyricLinePhase.Active) to 0,
                        Triple(next, 13_000, LyricLinePhase.Future) to 1,
                        Triple(second, 18_000, LyricLinePhase.Future) to 2,
                    ).forEachIndexed { index, (row, distance) ->
                        val (line, nextTime, phase) = row
                        LyricLineRow(
                            line = line,
                            nextTime = nextTime,
                            // Mid-way through "come" (the fifth word, 6.0 s .. 6.5 s).
                            position = 6_250L,
                            distanceFromCurrent = distance,
                            accentColor = Color.White,
                            style = MaterialTheme.typography.titleLarge.copy(fontFamily = null),
                            phase = phase,
                            lyricsAlignment = if (index == 3) "right" else "left",
                            lyricsStyle = lyricsStyle,
                            onClick = {}
                        )
                    }
                    PlainLyricsLine(
                        line = "A verse without any timing",
                        style = MaterialTheme.typography.titleLarge.copy(fontFamily = null),
                        lyricsStyle = lyricsStyle,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 16.dp)
                    )
                }
            }
        }
        compose.onRoot().captureRoboImage(
            "build/outputs/roborazzi/lyrics_style_${lyricsStyle.key}.png"
        )
    }
}
