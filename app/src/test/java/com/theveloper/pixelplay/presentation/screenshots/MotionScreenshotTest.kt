package com.theveloper.pixelplay.presentation.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.presentation.components.AudioAlignmentBanner
import com.theveloper.pixelplay.presentation.components.LyricsSyncAmbience
import com.theveloper.pixelplay.presentation.components.progressOutline
import com.theveloper.pixelplay.presentation.components.rememberTypingFeedback
import com.theveloper.pixelplay.presentation.components.subcomps.EnhancedSongListItem
import com.theveloper.pixelplay.presentation.components.typingGlow
import com.theveloper.pixelplay.presentation.components.typingKick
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
 * Frames in the middle of the new motion: a song just picked (list row and grid tile), typing in
 * the search bar, and a lyrics sync running in the background (banner, folded pill, ambient light
 * and the ring on the lyrics button). Run with: ./gradlew :app:testDebugUnitTest -Ppixelplay.screenshots=true
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w392dp-h900dp-xhdpi", application = Application::class)
class MotionScreenshotTest {

    @get:Rule
    val compose = createComposeRule()

    private val song = Song.emptySong().copy(id = "7", title = "Notte di vetro", artist = "Lumi", duration = 198_000L)

    @Test
    fun pickedSongMidPulse() {
        compose.mainClock.autoAdvance = false
        var current by mutableStateOf(false)
        compose.setContent {
            PixelPlayTheme(darkTheme = true) {
                val scena = MaterialTheme.scena
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(scena.bg)
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    EnhancedSongListItem(
                        song = song,
                        isPlaying = current,
                        isCurrentSong = current,
                        albumArtSize = 56.dp,
                        onMoreOptionsClick = {},
                        onClick = {}
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SongGridTile(
                            song = song,
                            isCurrentSong = current,
                            isPlaying = current,
                            isSelected = false,
                            selectionIndex = null,
                            isSelectionMode = false,
                            onLongPress = {},
                            onMoreOptionsClick = {},
                            onClick = {},
                            modifier = Modifier.weight(1f)
                        )
                        Box(Modifier.weight(1f))
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(200L)
        Snapshot.withMutableSnapshot { current = true }
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(300L)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/motion_pick.png")
    }

    @Test
    fun typingInSearch() {
        compose.mainClock.autoAdvance = false
        var query by mutableStateOf("")
        compose.setContent {
            PixelPlayTheme(darkTheme = true) {
                val scena = MaterialTheme.scena
                Box(
                    Modifier
                        .fillMaxWidth()
                        .background(scena.bg)
                        .padding(16.dp)
                ) {
                    val feedback = rememberTypingFeedback(query)
                    val shape = RoundedCornerShape(28.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .typingGlow(feedback, shape, MaterialTheme.colorScheme.primary)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh, shape)
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(24.dp)
                                .typingKick(feedback)
                        )
                        Text(
                            text = query,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(start = 12.dp),
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(200L)
        Snapshot.withMutableSnapshot { query = "emb" }
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(60L)
        Snapshot.withMutableSnapshot { query = "embe" }
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(330L)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/motion_typing.png")
    }

    @Test
    fun lyricsSyncInBackground() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            PixelPlayTheme(darkTheme = true) {
                val scena = MaterialTheme.scena
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(520.dp)
                        .background(scena.bg)
                ) {
                    LyricsSyncAmbience(color = scena.acc, modifier = Modifier.fillMaxSize())
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Text("Down by the river we waited", color = scena.ink2, style = MaterialTheme.typography.headlineSmall)
                        Text("for the light to come over the hill", color = scena.ink, style = MaterialTheme.typography.headlineMedium)
                        Box(
                            Modifier
                                .size(48.dp)
                                .progressOutline(progress = { 0.42f }, shape = RoundedCornerShape(18.dp), color = scena.ink)
                                .background(scena.bg2, RoundedCornerShape(18.dp))
                        )
                    }
                    Column(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AudioAlignmentBanner(progress = 42, phase = R.string.lyrics_sync_phase_listening, onCancel = {})
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(1_400L)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/motion_sync.png")
    }
}
