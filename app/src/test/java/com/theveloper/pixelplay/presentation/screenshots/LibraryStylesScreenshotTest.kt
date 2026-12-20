package com.theveloper.pixelplay.presentation.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.ViewHeadline
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.data.model.SongListStyle
import com.theveloper.pixelplay.presentation.components.StylePicker
import com.theveloper.pixelplay.presentation.components.StylePickerOption
import com.theveloper.pixelplay.presentation.components.subcomps.EnhancedSongListItem
import com.theveloper.pixelplay.presentation.screens.SongGridTile
import com.theveloper.pixelplay.ui.theme.PixelPlayTheme
import com.theveloper.pixelplay.ui.theme.scena
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The four Songs tab styles side by side, with the current track in each, and the picker of the
 * sort sheet. Run with: ./gradlew :app:testDebugUnitTest -Ppixelplay.screenshots=true
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w392dp-h1500dp-xhdpi", application = Application::class)
class LibraryStylesScreenshotTest {

    @get:Rule
    val compose = createComposeRule()

    private val songs = listOf(
        Song.emptySong().copy(id = "1", title = "Embers", artist = "Avercage", duration = 242_000L),
        Song.emptySong().copy(id = "2", title = "Notte di vetro", artist = "Lumi", duration = 198_000L),
        Song.emptySong().copy(id = "3", title = "Slow Satellite", artist = "Harbor Lights", duration = 263_000L),
    )

    @Test
    fun songStylesSideBySide() {
        // The playing equaliser loops forever: drive the clock by hand so Compose can go idle.
        compose.mainClock.autoAdvance = false
        compose.setContent {
            PixelPlayTheme(darkTheme = true) {
                val scena = MaterialTheme.scena
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(scena.bg)
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StylePicker(
                        options = listOf(
                            StylePickerOption(SongListStyle.List, "Elenco", Icons.AutoMirrored.Rounded.ViewList),
                            StylePickerOption(SongListStyle.Compact, "Compatta", Icons.Rounded.ViewHeadline),
                            StylePickerOption(SongListStyle.Cards, "Schede", Icons.Rounded.ViewAgenda),
                            StylePickerOption(SongListStyle.Grid, "Griglia", Icons.Rounded.GridView)
                        ),
                        selected = SongListStyle.Cards,
                        onSelect = {}
                    )
                    SongListStyle.entries.filter { it != SongListStyle.Grid }.forEach { style ->
                        Text(style.name, color = scena.ink2, style = MaterialTheme.typography.labelLarge)
                        songs.forEachIndexed { index, song ->
                            val isCards = style == SongListStyle.Cards
                            EnhancedSongListItem(
                                song = song,
                                isPlaying = index == 1,
                                isCurrentSong = index == 1,
                                albumArtSize = when (style) {
                                    SongListStyle.Compact -> 38.dp
                                    SongListStyle.Cards -> 60.dp
                                    else -> 50.dp
                                },
                                dense = style == SongListStyle.Compact,
                                containerColorOverride = if (isCards) scena.bg2.copy(alpha = 0.55f) else null,
                                highlightContainerColor = if (isCards) scena.bg3 else null,
                                onMoreOptionsClick = {},
                                onClick = {}
                            )
                        }
                    }
                    Text("Grid", color = scena.ink2, style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        songs.take(2).forEachIndexed { index, song ->
                            SongGridTile(
                                song = song,
                                isCurrentSong = index == 1,
                                isPlaying = index == 1,
                                isSelected = false,
                                selectionIndex = null,
                                isSelectionMode = false,
                                onLongPress = {},
                                onMoreOptionsClick = {},
                                onClick = {},
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(1_200L)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/library_song_styles.png")
    }
}
