package com.theveloper.pixelplay.presentation.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.theveloper.pixelplay.data.model.SearchFilterType
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.data.recommend.GeneratedMix
import com.theveloper.pixelplay.data.recommend.MixKind
import com.theveloper.pixelplay.presentation.components.fluido.FluidoHeroMixCard
import com.theveloper.pixelplay.presentation.components.fluido.FluidoMixesShelf
import com.theveloper.pixelplay.presentation.components.fluido.FluidoSearchPill
import com.theveloper.pixelplay.presentation.screens.online.HomeHeader
import com.theveloper.pixelplay.presentation.screens.online.HomeShortcut
import com.theveloper.pixelplay.presentation.screens.online.HomeShortcutRow
import com.theveloper.pixelplay.presentation.screens.online.OnlineSectionHeader
import com.theveloper.pixelplay.presentation.screens.online.ResumeGrid
import com.theveloper.pixelplay.presentation.screens.search.SearchFilterRow
import com.theveloper.pixelplay.presentation.screens.search.SearchSectionTitle
import com.theveloper.pixelplay.presentation.screens.search.SearchStartContent
import com.theveloper.pixelplay.presentation.screens.search.SearchSuggestionRow
import com.theveloper.pixelplay.presentation.screens.search.SearchTopResultCard
import com.theveloper.pixelplay.presentation.screens.search.TopResultModel
import com.theveloper.pixelplay.ui.theme.PixelPlayTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Pictures of the new Home and of the Search tab's pieces, light and dark.
 * Run with: ./gradlew :app:testDebugUnitTest -Ppixelplay.screenshots=true
 * PNGs land in app/build/outputs/roborazzi.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w392dp-h850dp-xhdpi", application = Application::class)
class HomeSearchScreenshotTest {

    @get:Rule
    val compose = createComposeRule()

    private fun out(name: String) = "build/outputs/roborazzi/$name.png"

    private val recent = listOf(
        "Luce di Notte" to "Aurora Vale",
        "Città di vetro" to "Neon Coast",
        "Halo" to "Beyoncé",
        "Bohemian Rhapsody" to "Queen",
        "Vita spericolata" to "Vasco Rossi",
        "Despacito" to "Luis Fonsi",
    ).mapIndexed { i, (title, artist) ->
        Song.emptySong().copy(id = "s$i", title = title, artist = artist, duration = 200_000L)
    }

    @Composable
    private fun Home() {
        Column(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .padding(top = 24.dp),
        ) {
            HomeHeader(onAccount = {}, onDownloads = {}, onSettings = {})
            androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 16.dp))
            FluidoSearchPill(
                placeholder = "Cosa vuoi ascoltare?",
                onClick = {},
                leading = Icons.Rounded.Search,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 14.dp))
            HomeShortcutRow(
                listOf(
                    HomeShortcut("Novità", Icons.Rounded.NewReleases) {},
                    HomeShortcut("Classifiche", Icons.AutoMirrored.Rounded.TrendingUp) {},
                    HomeShortcut("Podcast", Icons.Rounded.Podcasts) {},
                    HomeShortcut("Jam", Icons.Rounded.Groups) {},
                    HomeShortcut("Statistiche", Icons.Rounded.BarChart) {},
                )
            )
            androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 28.dp))
            OnlineSectionHeader(title = "Riprendi l'ascolto")
            androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 12.dp))
            ResumeGrid(songs = recent, onPlay = {})
            androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 28.dp))
            FluidoHeroMixCard(
                eyebrow = "Il tuo mix",
                title = "Scelti per te",
                subtitle = "Aurora Vale, Neon Coast e altri 18 brani",
                covers = listOf(null, null, null),
                playLabel = "Riproduci",
                shuffleDescription = "Casuale",
                onPlay = {},
                onShuffle = {},
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 28.dp))
            FluidoMixesShelf(
                listOf(
                    GeneratedMix("a", MixKind.ON_REPEAT, "", List(24) { "s$it" }, emptyList()),
                    GeneratedMix("b", MixKind.ARTIST, "Mina", List(40) { "s$it" }, emptyList()),
                    GeneratedMix("c", MixKind.DECADE, "1990", List(31) { "s$it" }, emptyList()),
                ),
                onPlay = { _, _ -> },
            )
        }
    }

    @Composable
    private fun SearchResultsTop() {
        Column(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .padding(top = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SearchFilterRow(current = SearchFilterType.ALL, onSelect = {})
            SearchSuggestionRow(listOf("queen bohemian rhapsody", "queen live aid", "queen greatest hits"), onSuggestion = {})
            SearchSectionTitle("Risultato principale")
            SearchTopResultCard(
                model = TopResultModel(title = "Queen", subtitle = "Artista", art = null, round = true),
                onOpen = {},
                onPlay = {},
            )
            SearchSectionTitle("Brani", actionLabel = "Mostra tutti (12)", onAction = {})
            SearchSectionTitle("Su YouTube Music", actionLabel = "Altro", onAction = {})
        }
    }

    @Composable
    private fun SearchStart() {
        Column(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                // The genre grid that hosts this header pads it by 18 dp.
                .padding(top = 16.dp, start = 18.dp, end = 18.dp),
        ) {
            SearchStartContent(
                recentSearches = listOf("bohemian rhapsody", "vasco rossi", "beyoncé halo"),
                moods = listOf("Relax" to "a", "Allenamento" to "b", "Festa" to "c", "Concentrazione" to "d", "Romantico" to "e", "Triste" to "f"),
                onRecent = {},
                onForget = {},
                onClearRecent = {},
                onMood = {},
            )
        }
    }

    @Test
    fun homeLight() {
        compose.setContent { PixelPlayTheme(darkTheme = false) { Home() } }
        compose.onRoot().captureRoboImage(out("home_light"))
    }

    @Test
    fun homeDark() {
        compose.setContent { PixelPlayTheme(darkTheme = true) { Home() } }
        compose.onRoot().captureRoboImage(out("home_dark"))
    }

    @Test
    fun searchResultsDark() {
        compose.setContent { PixelPlayTheme(darkTheme = true) { SearchResultsTop() } }
        compose.onRoot().captureRoboImage(out("search_results_dark"))
    }

    @Test
    fun searchResultsLight() {
        compose.setContent { PixelPlayTheme(darkTheme = false) { SearchResultsTop() } }
        compose.onRoot().captureRoboImage(out("search_results_light"))
    }

    @Test
    fun searchStartLight() {
        compose.setContent { PixelPlayTheme(darkTheme = false) { SearchStart() } }
        compose.onRoot().captureRoboImage(out("search_start_light"))
    }
}
