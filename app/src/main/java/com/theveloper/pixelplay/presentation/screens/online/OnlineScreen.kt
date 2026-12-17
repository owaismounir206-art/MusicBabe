package com.theveloper.pixelplay.presentation.screens.online

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.JoinInner
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.theveloper.pixelplay.R
import com.theveloper.pixelplay.data.model.Song
import com.theveloper.pixelplay.data.online.OnlineCollectionItem
import com.theveloper.pixelplay.data.online.OnlineCollectionKind
import com.theveloper.pixelplay.data.online.OnlineSongItem
import com.theveloper.pixelplay.data.online.toSong
import com.theveloper.pixelplay.presentation.components.LivingBackdrop
import com.theveloper.pixelplay.presentation.components.MiniPlayerHeight
import com.theveloper.pixelplay.presentation.components.SmartImage
import com.theveloper.pixelplay.presentation.components.fluido.FluidoHeroMixCard
import com.theveloper.pixelplay.presentation.components.fluido.FluidoMixesShelf
import com.theveloper.pixelplay.presentation.components.fluido.FluidoSearchPill
import com.theveloper.pixelplay.presentation.components.fluido.fluidoTone
import com.theveloper.pixelplay.presentation.navigation.Screen
import com.theveloper.pixelplay.presentation.navigation.navigateToTopLevelSafely
import com.theveloper.pixelplay.presentation.viewmodel.PlayerViewModel
import com.theveloper.pixelplay.ui.theme.FluidText
import com.theveloper.pixelplay.ui.theme.Scena
import com.theveloper.pixelplay.ui.theme.fluidClickable
import com.theveloper.pixelplay.ui.theme.fluidEnter
import com.theveloper.pixelplay.ui.theme.scena
import com.theveloper.pixelplay.ui.theme.scenaDisplay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Player wiring shared by the Online screens. */
@Composable
fun rememberOnlineActions(playerViewModel: PlayerViewModel, navController: NavHostController): OnlineActions =
    remember(playerViewModel, navController) {
        OnlineActions(
            playSongs = { songs, index, queueName ->
                val queue = songs.map(OnlineSongItem::toSong)
                queue.getOrNull(index)?.let { start ->
                    playerViewModel.showAndPlaySong(start, queue, queueName = queueName)
                    // A music video opens the player on the video, a song on the cover.
                    playerViewModel.setMusicVideoVisible(songs[index].isVideo)
                }
            },
            playNext = { playerViewModel.addSongNextToQueue(it.toSong()) },
            addToQueue = { playerViewModel.addSongToQueue(it.toSong()) },
            open = { navController.navigate(Screen.OnlineCollection.createRoute(it)) },
            save = { song ->
                playerViewModel.downloadSongInApp(
                    com.theveloper.pixelplay.data.model.OnlineTrack(
                        id = kotlin.math.abs(song.videoId.hashCode().toLong()),
                        title = song.title,
                        artistName = song.artist,
                        albumTitle = song.album,
                        albumCoverUrl = song.thumbnailUrl,
                        durationSeconds = song.durationSeconds.toInt(),
                        youtubeVideoId = song.videoId
                    )
                )
            }
        )
    }

/**
 * The Home. From the top: the greeting, the search field (it opens the Search tab), shortcuts,
 * what you were listening to, your mixes, then quick picks and shelves from YouTube Music.
 * Pull down to refresh.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)
@Composable
fun OnlineScreen(
    navController: NavHostController,
    playerViewModel: PlayerViewModel,
    paddingValuesParent: PaddingValues,
    viewModel: OnlineViewModel = hiltViewModel(),
) {
    val home by viewModel.home.collectAsStateWithLifecycle()
    val stablePlayerState by playerViewModel.stablePlayerState.collectAsStateWithLifecycle()
    val yourMix by playerViewModel.yourMixSongs.collectAsStateWithLifecycle()
    val dailyMix by playerViewModel.dailyMixSongs.collectAsStateWithLifecycle()
    val previewMix by playerViewModel.homeMixPreviewSongs.collectAsStateWithLifecycle()
    val mixes by playerViewModel.generatedMixes.collectAsStateWithLifecycle()
    val actions = rememberOnlineActions(playerViewModel, navController)
    val context = LocalContext.current
    val bottomPadding = paddingValuesParent.calculateBottomPadding() + 38.dp +
        (if (stablePlayerState.currentSong != null) MiniPlayerHeight else 0.dp)
    val topPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    val openSearch: () -> Unit = {
        playerViewModel.requestSearchFocus()
        navController.navigateToTopLevelSafely(Screen.Search.route)
    }
    val openCollection: (String, String) -> Unit = { title, browseId ->
        actions.open(OnlineCollectionItem(kind = OnlineCollectionKind.PLAYLIST, title = title, browseId = browseId))
    }

    val listState = rememberLazyListState()
    PullToRefreshBox(
        isRefreshing = home.loading && (home.quickPicks.isNotEmpty() || home.shelves.isNotEmpty()),
        onRefresh = viewModel::refresh,
        modifier = Modifier.fillMaxSize()
    ) {
        // A glow in the colours of what plays (or of the first pick) behind the top of the page,
        // moving slower than the list and fading as it scrolls away.
        val glowArt = stablePlayerState.currentSong?.albumArtUriString ?: home.quickPicks.firstOrNull()?.thumbnailUrl
        Box(
            Modifier
                .fillMaxWidth()
                .height(420.dp)
                .graphicsLayer {
                    val scrolled = if (listState.firstVisibleItemIndex > 0) size.height else listState.firstVisibleItemScrollOffset.toFloat()
                    translationY = -scrolled * 0.4f
                    alpha = (1f - scrolled / size.height).coerceIn(0f, 1f)
                    compositingStrategy = CompositingStrategy.Offscreen
                }
                .drawWithContent {
                    drawContent()
                    drawRect(
                        Brush.verticalGradient(0f to Color.Black, 0.55f to Color.Black.copy(alpha = 0.6f), 1f to Color.Transparent),
                        blendMode = BlendMode.DstIn
                    )
                }
        ) {
            LivingBackdrop(artUri = glowArt, intensity = 0.28f)
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = topPadding + 20.dp, bottom = bottomPadding)
        ) {
            item(key = "header") {
                HomeHeader(
                    onAccount = { navController.navigate(Screen.YouTubeAccount.route) },
                    onDownloads = { navController.navigate(Screen.Downloads.route) },
                    onSettings = { navController.navigate(Screen.Settings.route) },
                    modifier = Modifier.fluidEnter(0)
                )
                Spacer(Modifier.height(16.dp))
            }
            item(key = "search") {
                FluidoSearchPill(
                    placeholder = stringResource(R.string.search_placeholder_unified),
                    onClick = openSearch,
                    leading = Icons.Rounded.Search,
                    modifier = Modifier
                        .padding(horizontal = Scena.Gutter)
                        .fluidEnter(1)
                )
                Spacer(Modifier.height(14.dp))
            }
            item(key = "shortcuts") {
                val shortcuts = listOf(
                    HomeShortcut(stringResource(R.string.explore_new_releases), Icons.Rounded.NewReleases) {
                        openCollection(context.getString(R.string.explore_new_releases), "FEmusic_new_releases")
                    },
                    HomeShortcut(stringResource(R.string.explore_charts), Icons.AutoMirrored.Rounded.TrendingUp) {
                        openCollection(context.getString(R.string.explore_charts), "FEmusic_charts")
                    },
                    HomeShortcut(stringResource(R.string.explore_podcasts), Icons.Rounded.Podcasts) {
                        navController.navigate(Screen.Podcasts.route)
                    },
                    HomeShortcut(stringResource(R.string.jam_title), Icons.Rounded.Groups) {
                        navController.navigate(Screen.Jam.route)
                    },
                    HomeShortcut(stringResource(R.string.blend_title), Icons.Rounded.JoinInner) {
                        navController.navigate(Screen.Blend.route)
                    },
                    HomeShortcut(stringResource(R.string.home_shortcut_videos), Icons.Rounded.VideoLibrary) {
                        navController.navigate(Screen.MusicVideos.route)
                    },
                    HomeShortcut(stringResource(R.string.home_shortcut_stats), Icons.Rounded.BarChart) {
                        navController.navigate(Screen.Stats.route)
                    },
                )
                HomeShortcutRow(shortcuts, Modifier.fluidEnter(2))
                Spacer(Modifier.height(28.dp))
            }

            if (home.recent.isNotEmpty()) {
                item(key = "recent") {
                    val queueName = stringResource(R.string.home_recent)
                    Column(Modifier.fluidEnter(3)) {
                        OnlineSectionHeader(title = queueName)
                        Spacer(Modifier.height(12.dp))
                        ResumeGrid(
                            songs = home.recent.take(6),
                            onPlay = { song -> playerViewModel.showAndPlaySong(song, home.recent, queueName = queueName) }
                        )
                    }
                    Spacer(Modifier.height(28.dp))
                }
            }

            val mixSongs = yourMix.ifEmpty { dailyMix }
            val fallbackMix = mixSongs.isEmpty()
            val heroSongs = mixSongs.ifEmpty { previewMix }
            if (heroSongs.isNotEmpty()) {
                item(key = "your_mix") {
                    val title = stringResource(R.string.scena_home_mix_subtitle)
                    val mixArtists = remember(heroSongs) {
                        heroSongs.map { it.displayArtist }.filter { it.isNotBlank() }.distinct().take(3).joinToString(", ")
                    }
                    val covers = remember(heroSongs) { heroSongs.mapNotNull { it.albumArtUriString }.distinct().take(3) }
                    FluidoHeroMixCard(
                        eyebrow = stringResource(R.string.fluido_your_mix),
                        title = title,
                        subtitle = pluralStringResource(R.plurals.fluido_mix_summary, heroSongs.size, heroSongs.size, mixArtists),
                        covers = covers,
                        playLabel = stringResource(R.string.online_play),
                        shuffleDescription = stringResource(R.string.online_shuffle),
                        onPlay = {
                            if (fallbackMix) playerViewModel.showAndPlaySongFromLibrary(heroSongs.first(), queueName = title)
                            else playerViewModel.showAndPlaySong(heroSongs.first(), heroSongs, title)
                        },
                        onShuffle = {
                            if (fallbackMix) playerViewModel.shuffleAllSongs(queueName = title)
                            else playerViewModel.playSongsShuffled(songsToPlay = heroSongs, queueName = title, startAtZero = true)
                        },
                        modifier = Modifier
                            .padding(horizontal = Scena.Gutter)
                            .fluidEnter(3)
                    )
                    Spacer(Modifier.height(28.dp))
                }
            }
            if (mixes.isNotEmpty()) {
                item(key = "mixes") {
                    FluidoMixesShelf(
                        mixes = mixes,
                        onPlay = { mix, title -> playerViewModel.playGeneratedMix(mix, title) },
                        modifier = Modifier.fluidEnter(4)
                    )
                    Spacer(Modifier.height(32.dp))
                }
            }

            if (home.quickPicks.isNotEmpty()) {
                item(key = "quick_picks") {
                    Column(Modifier.fluidEnter(4)) {
                        OnlineSectionHeader(
                            title = stringResource(R.string.online_quick_picks),
                            overline = stringResource(R.string.online_quick_picks_overline),
                            onPlayAll = { actions.playSongs(home.quickPicks, 0, context.getString(R.string.online_quick_picks)) }
                        )
                        Spacer(Modifier.height(12.dp))
                        QuickPicksGrid(
                            songs = home.quickPicks,
                            onPlay = { actions.playSongs(home.quickPicks, it, context.getString(R.string.online_quick_picks)) }
                        )
                    }
                    Spacer(Modifier.height(32.dp))
                }
            } else if (home.loading) {
                item(key = "placeholder") { OnlineHomePlaceholder() }
            }
            items(home.shelves, key = { it.id }) { shelf ->
                Column(Modifier.fluidEnter(5)) {
                    OnlineShelfSection(shelf = shelf, actions = actions)
                }
                Spacer(Modifier.height(32.dp))
            }
            if (home.loading && home.quickPicks.isNotEmpty() && home.shelves.isEmpty()) {
                item(key = "loading_more") { CenteredLoading() }
            }
            if (home.failed) {
                item(key = "failed") {
                    OnlineMessage(
                        text = stringResource(R.string.online_unavailable),
                        icon = Icons.Rounded.WifiOff,
                        actionLabel = stringResource(R.string.online_retry),
                        onAction = viewModel::refresh
                    )
                }
            }
        }
    }
}

/** Date, greeting, and one button for account, downloads and settings. */
@Composable
internal fun HomeHeader(
    onAccount: () -> Unit,
    onDownloads: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scena = MaterialTheme.scena
    val today = remember {
        SimpleDateFormat("EEEE d MMMM", Locale.getDefault()).format(Date())
    }
    Row(
        modifier
            .fillMaxWidth()
            .padding(start = Scena.Gutter + 2.dp, end = Scena.Gutter - 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = today.uppercase(Locale.getDefault()),
                style = MaterialTheme.typography.labelMedium,
                color = scena.ink2,
                maxLines = 1
            )
            FluidText(
                text = stringResource(greetingRes()),
                style = scenaDisplay(34.sp),
                color = scena.ink,
                maxLines = 1
            )
        }
        var menu by remember { mutableStateOf(false) }
        Box {
            FilledTonalIconButton(onClick = { menu = true }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.Person, contentDescription = stringResource(R.string.home_cd_menu))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.account_title)) },
                    leadingIcon = { Icon(Icons.Rounded.AccountCircle, null) },
                    onClick = { menu = false; onAccount() }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.downloads_title)) },
                    leadingIcon = { Icon(Icons.Rounded.Download, null) },
                    onClick = { menu = false; onDownloads() }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.home_settings)) },
                    leadingIcon = { Icon(Icons.Rounded.Settings, null) },
                    onClick = { menu = false; onSettings() }
                )
            }
        }
    }
}

internal class HomeShortcut(val label: String, val icon: ImageVector, val onClick: () -> Unit)

/** Explore and the app's own places, one tap away, in tonal pills. */
@Composable
internal fun HomeShortcutRow(shortcuts: List<HomeShortcut>, modifier: Modifier = Modifier) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = Scena.Gutter),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        itemsIndexed(shortcuts, key = { _, s -> s.label }) { index, shortcut ->
            val tone = fluidoTone(index)
            Row(
                Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .background(tone.container)
                    .fluidClickable(pressedScale = 0.94f, onClick = shortcut.onClick)
                    .padding(start = 12.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(shortcut.icon, contentDescription = null, tint = tone.content, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(shortcut.label, style = MaterialTheme.typography.labelLarge, color = tone.content, maxLines = 1)
            }
        }
    }
}

/** "Pick up again": two columns of compact tiles, cover on the left, as on Spotify's home. */
@Composable
internal fun ResumeGrid(songs: List<Song>, onPlay: (Song) -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = Scena.Gutter),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        songs.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { song ->
                    ResumeTile(song = song, onClick = { onPlay(song) }, modifier = Modifier.weight(1f))
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ResumeTile(song: Song, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val scena = MaterialTheme.scena
    Row(
        modifier
            .height(60.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .fluidClickable(pressedScale = 0.97f, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SmartImage(
            model = song.albumArtUriString,
            contentDescription = null,
            modifier = Modifier.size(60.dp),
            targetSize = coil.size.Size(180, 180)
        )
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(
                song.title,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = scena.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CenteredLoading(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        LoadingIndicator()
    }
}

@Composable
fun OnlineMessage(
    text: String,
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val scena = MaterialTheme.scena
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        icon?.let {
            Box(
                Modifier
                    .padding(4.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(18.dp)
            ) { Icon(it, contentDescription = null, tint = scena.ink2) }
        }
        Text(text, style = MaterialTheme.typography.bodyLarge, color = scena.ink2, textAlign = TextAlign.Center)
        if (actionLabel != null && onAction != null) {
            FluidPillButton(text = actionLabel, onClick = onAction, icon = Icons.Rounded.Refresh)
        }
    }
}

private fun greetingRes(): Int = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 5..11 -> R.string.online_greeting_morning
    in 12..17 -> R.string.online_greeting_afternoon
    in 18..22 -> R.string.online_greeting_evening
    else -> R.string.online_greeting_night
}
