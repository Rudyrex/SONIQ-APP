package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.audiofx.AudioEffect
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.model.AudioTrack
import com.example.model.EqualizerMode
import com.example.model.formatDurationMs
import com.example.ui.components.AddToPlaylistSheet
import com.example.ui.components.MiniPlayerBar
import com.example.ui.screens.EqualizerScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.NowPlayingScreen
import com.example.ui.screens.PlaylistDetailScreen
import com.example.ui.screens.PlaylistsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.SonaTheme
import com.example.viewmodel.SonaViewModel
import kotlinx.coroutines.launch

object SonaRoutes {
    const val ROUTE_LIBRARY = "library"
    const val ROUTE_PLAYLISTS = "playlists"
    const val ROUTE_PLAYLIST_DETAIL = "playlist_detail/{playlistId}"
    const val ROUTE_SETTINGS = "settings"
    const val ROUTE_EQUALIZER = "equalizer"

    fun playlistDetail(id: Long) = "playlist_detail/$id"
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val app = applicationContext as SonaApplication
            val viewModel: SonaViewModel = viewModel(factory = SonaViewModel.Factory(app))
            SonaApp(viewModel = viewModel)
        }
    }
}

@Composable
fun SonaApp(viewModel: SonaViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val libraryState by viewModel.libraryState.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val allTracks by viewModel.allTracks.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val eqHardwareInfo by viewModel.equalizerHardwareInfo.collectAsStateWithLifecycle()

    val audioPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    fun checkAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            audioPermission
        ) == PackageManager.PERMISSION_GRANTED
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* Notification permission handled gracefully by OS */ }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.onPermissionStatusChanged(granted)
        if (granted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val notifGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!notifGranted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val openAudioDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            viewModel.onPickedAudioFile(uri) {
                coroutineScope.launch {
                    val minLabel = formatDurationMs(settings.minDurationSec * 1000L)
                    snackbarHostState.showSnackbar(
                        "Solo se admiten formatos MP3, AAC, M4A, FLAC, WAV u OGG mayores a $minLabel."
                    )
                }
            }
        }
    }

    val systemEqLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { /* Return from system equalizer */ }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.onPermissionStatusChanged(checkAudioPermission())
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        val granted = checkAudioPermission()
        viewModel.onPermissionStatusChanged(granted)
        if (!granted) {
            audioPermissionLauncher.launch(audioPermission)
        }
    }

    LaunchedEffect(playbackState.isPlaying) {
        if (playbackState.isPlaying && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val notifGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!notifGranted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    var isNowPlayingExpanded by remember { mutableStateOf(false) }
    var trackPendingPlaylist by remember { mutableStateOf<AudioTrack?>(null) }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val showBottomNavigation = currentRoute != SonaRoutes.ROUTE_EQUALIZER
    val showMiniPlayer = playbackState.currentTrack != null &&
        !isNowPlayingExpanded &&
        currentRoute != SonaRoutes.ROUTE_EQUALIZER

    SonaTheme(
        darkTheme = settings.isDarkTheme,
        accentPalette = settings.accentPalette
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isWideScreen = maxWidth >= 600.dp

            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentColor = MaterialTheme.colorScheme.onBackground,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    if (!isWideScreen && showBottomNavigation) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            if (showMiniPlayer) {
                                MiniPlayerBar(
                                    playbackState = playbackState,
                                    onExpand = { isNowPlayingExpanded = true },
                                    onTogglePlayPause = { viewModel.togglePlayPause() },
                                    onNext = { viewModel.skipToNext() },
                                    onClose = { viewModel.closePlayer() }
                                )
                            }
                            SonaBottomBar(
                                currentRoute = currentRoute,
                                onNavigate = { route ->
                                    navController.navigate(route) {
                                        popUpTo(SonaRoutes.ROUTE_LIBRARY) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            )
                        }
                    } else if (showMiniPlayer) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(bottom = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            MiniPlayerBar(
                                playbackState = playbackState,
                                onExpand = { isNowPlayingExpanded = true },
                                onTogglePlayPause = { viewModel.togglePlayPause() },
                                onNext = { viewModel.skipToNext() },
                                onClose = { viewModel.closePlayer() },
                                modifier = Modifier.fillMaxWidth(0.75f)
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .padding(
                            start = innerPadding.calculateLeftPadding(androidx.compose.ui.unit.LayoutDirection.Ltr),
                            end = innerPadding.calculateRightPadding(androidx.compose.ui.unit.LayoutDirection.Ltr)
                        )
                ) {
                    if (isWideScreen && showBottomNavigation) {
                        SonaNavigationRail(
                            currentRoute = currentRoute,
                            onNavigate = { route ->
                                navController.navigate(route) {
                                    popUpTo(SonaRoutes.ROUTE_LIBRARY) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        )
                    }

                    val bottomContentPadding = innerPadding.calculateBottomPadding()

                    NavHost(
                        navController = navController,
                        startDestination = SonaRoutes.ROUTE_LIBRARY,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        composable(SonaRoutes.ROUTE_LIBRARY) {
                            LibraryScreen(
                                libraryState = libraryState,
                                searchQuery = searchQuery,
                                sortField = settings.sortField,
                                sortDirection = settings.sortDirection,
                                playbackState = playbackState,
                                onSearchQueryChange = viewModel::updateSearchQuery,
                                onSelectSortOption = viewModel::setSortOption,
                                onRequestPermission = { audioPermissionLauncher.launch(audioPermission) },
                                onPickAudioFile = {
                                    openAudioDocumentLauncher.launch(
                                        arrayOf(
                                            "audio/mpeg",
                                            "audio/aac",
                                            "audio/aac-adts",
                                            "audio/mp4",
                                            "audio/x-m4a",
                                            "audio/flac",
                                            "audio/x-flac",
                                            "audio/wav",
                                            "audio/x-wav",
                                            "audio/ogg",
                                            "application/ogg"
                                        )
                                    )
                                },
                                onRefresh = viewModel::scanInBackground,
                                onPlayTrack = viewModel::playTrack,
                                onAddToPlaylist = { trackPendingPlaylist = it },
                                bottomContentPadding = bottomContentPadding
                            )
                        }

                        composable(SonaRoutes.ROUTE_PLAYLISTS) {
                            PlaylistsScreen(
                                playlists = playlists,
                                onCreatePlaylist = viewModel::createPlaylist,
                                onRenamePlaylist = viewModel::renamePlaylist,
                                onDeletePlaylist = viewModel::deletePlaylist,
                                onOpenPlaylist = { playlistId ->
                                    navController.navigate(SonaRoutes.playlistDetail(playlistId))
                                },
                                bottomContentPadding = bottomContentPadding
                            )
                        }

                        composable(
                            route = SonaRoutes.ROUTE_PLAYLIST_DETAIL,
                            arguments = listOf(navArgument("playlistId") { type = NavType.LongType })
                        ) { entry ->
                            val playlistId = entry.arguments?.getLong("playlistId") ?: -1L
                            val playlist by viewModel.observePlaylist(playlistId)
                                .collectAsStateWithLifecycle()
                            PlaylistDetailScreen(
                                playlist = playlist,
                                libraryTracks = allTracks,
                                playbackState = playbackState,
                                onBack = { navController.popBackStack() },
                                onPlayTrack = viewModel::playTrack,
                                onShufflePlay = viewModel::shuffleAndPlay,
                                onAddTrack = { pid, track ->
                                    viewModel.addTrackToPlaylist(pid, track)
                                },
                                onRemoveTrack = viewModel::removeTrackFromPlaylist,
                                bottomContentPadding = bottomContentPadding
                            )
                        }

                        composable(SonaRoutes.ROUTE_SETTINGS) {
                            SettingsScreen(
                                settings = settings,
                                onToggleDarkTheme = viewModel::setDarkTheme,
                                onSelectAccentPalette = viewModel::setAccentPalette,
                                onSelectEqualizerMode = viewModel::setEqualizerMode,
                                onOpenAppEqualizer = {
                                    navController.navigate(SonaRoutes.ROUTE_EQUALIZER)
                                },
                                onOpenSystemEqualizer = {
                                    val eqIntent = Intent(
                                        AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL
                                    ).apply {
                                        putExtra(
                                            AudioEffect.EXTRA_PACKAGE_NAME,
                                            context.packageName
                                        )
                                        putExtra(
                                            AudioEffect.EXTRA_CONTENT_TYPE,
                                            AudioEffect.CONTENT_TYPE_MUSIC
                                        )
                                    }
                                    if (eqIntent.resolveActivity(context.packageManager) != null) {
                                        systemEqLauncher.launch(eqIntent)
                                    } else {
                                        coroutineScope.launch {
                                            snackbarHostState.showSnackbar(
                                                "No hay un ecualizador del sistema disponible en este dispositivo."
                                            )
                                        }
                                    }
                                },
                                onMinDurationSecChange = viewModel::setMinDurationSec,
                                bottomContentPadding = bottomContentPadding
                            )
                        }

                        composable(SonaRoutes.ROUTE_EQUALIZER) {
                            EqualizerScreen(
                                settings = settings,
                                hardwareInfo = eqHardwareInfo,
                                onBack = { navController.popBackStack() },
                                onSelectPreset = viewModel::selectEqualizerPreset,
                                onUpdateBand = viewModel::updateEqualizerBand,
                                onReset = viewModel::resetEqualizer,
                                onEnableAppEqualizer = {
                                    viewModel.setEqualizerMode(EqualizerMode.APP)
                                },
                                modifier = Modifier.navigationBarsPadding()
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = isNowPlayingExpanded && playbackState.currentTrack != null,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut()
            ) {
                BackHandler {
                    isNowPlayingExpanded = false
                }
                NowPlayingScreen(
                    playbackState = playbackState,
                    onCollapse = { isNowPlayingExpanded = false },
                    onTogglePlayPause = viewModel::togglePlayPause,
                    onPrevious = viewModel::skipToPrevious,
                    onNext = viewModel::skipToNext,
                    onCycleOrderMode = viewModel::cycleOrderMode,
                    onSeekTo = viewModel::seekTo,
                    onOpenEqualizer = {
                        isNowPlayingExpanded = false
                        navController.navigate(SonaRoutes.ROUTE_EQUALIZER) {
                            launchSingleTop = true
                        }
                    },
                    onAddToPlaylist = { track -> trackPendingPlaylist = track }
                )
            }

            trackPendingPlaylist?.let { track ->
                AddToPlaylistSheet(
                    track = track,
                    playlists = playlists,
                    onDismiss = { trackPendingPlaylist = null },
                    onSelectPlaylist = { playlist ->
                        viewModel.addTrackToPlaylist(playlist.id, track) { added ->
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar(
                                    if (added) {
                                        "Agregada a \"${playlist.name}\""
                                    } else {
                                        "Ya está en \"${playlist.name}\""
                                    }
                                )
                            }
                        }
                        trackPendingPlaylist = null
                    },
                    onCreatePlaylist = { name ->
                        viewModel.createPlaylist(name)
                    }
                )
            }
        }
    }
}

@Composable
private fun SonaBottomBar(
    currentRoute: String?,
    onNavigate: (String) -> Unit
) {
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 2.dp
    ) {
        val itemColors = NavigationBarItemDefaults.colors(
            selectedIconColor = MaterialTheme.colorScheme.primary,
            selectedTextColor = MaterialTheme.colorScheme.primary,
            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
            indicatorColor = MaterialTheme.colorScheme.primaryContainer
        )

        val isLibrary = currentRoute == SonaRoutes.ROUTE_LIBRARY
        NavigationBarItem(
            selected = isLibrary,
            onClick = { onNavigate(SonaRoutes.ROUTE_LIBRARY) },
            icon = {
                Icon(
                    imageVector = if (isLibrary) Icons.Rounded.LibraryMusic else Icons.Outlined.LibraryMusic,
                    contentDescription = stringResource(R.string.nav_library)
                )
            },
            label = { Text(stringResource(R.string.nav_library)) },
            colors = itemColors,
            modifier = Modifier.testTag("nav_library")
        )

        val isPlaylists = currentRoute == SonaRoutes.ROUTE_PLAYLISTS ||
            currentRoute == SonaRoutes.ROUTE_PLAYLIST_DETAIL
        NavigationBarItem(
            selected = isPlaylists,
            onClick = { onNavigate(SonaRoutes.ROUTE_PLAYLISTS) },
            icon = {
                Icon(
                    imageVector = if (isPlaylists) Icons.AutoMirrored.Rounded.QueueMusic else Icons.AutoMirrored.Outlined.QueueMusic,
                    contentDescription = stringResource(R.string.nav_playlists)
                )
            },
            label = { Text(stringResource(R.string.nav_playlists)) },
            colors = itemColors,
            modifier = Modifier.testTag("nav_playlists")
        )

        val isSettings = currentRoute == SonaRoutes.ROUTE_SETTINGS
        NavigationBarItem(
            selected = isSettings,
            onClick = { onNavigate(SonaRoutes.ROUTE_SETTINGS) },
            icon = {
                Icon(
                    imageVector = if (isSettings) Icons.Rounded.Settings else Icons.Outlined.Settings,
                    contentDescription = stringResource(R.string.nav_settings)
                )
            },
            label = { Text(stringResource(R.string.nav_settings)) },
            colors = itemColors,
            modifier = Modifier.testTag("nav_settings")
        )
    }
}

@Composable
private fun SonaNavigationRail(
    currentRoute: String?,
    onNavigate: (String) -> Unit
) {
    NavigationRail(
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.navigationBarsPadding()
    ) {
        val railColors = NavigationRailItemDefaults.colors(
            selectedIconColor = MaterialTheme.colorScheme.primary,
            selectedTextColor = MaterialTheme.colorScheme.primary,
            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
            indicatorColor = MaterialTheme.colorScheme.primaryContainer
        )

        val isLibrary = currentRoute == SonaRoutes.ROUTE_LIBRARY
        NavigationRailItem(
            selected = isLibrary,
            onClick = { onNavigate(SonaRoutes.ROUTE_LIBRARY) },
            icon = {
                Icon(
                    imageVector = if (isLibrary) Icons.Rounded.LibraryMusic else Icons.Outlined.LibraryMusic,
                    contentDescription = stringResource(R.string.nav_library)
                )
            },
            label = { Text(stringResource(R.string.nav_library)) },
            colors = railColors,
            modifier = Modifier.testTag("rail_library")
        )

        val isPlaylists = currentRoute == SonaRoutes.ROUTE_PLAYLISTS ||
            currentRoute == SonaRoutes.ROUTE_PLAYLIST_DETAIL
        NavigationRailItem(
            selected = isPlaylists,
            onClick = { onNavigate(SonaRoutes.ROUTE_PLAYLISTS) },
            icon = {
                Icon(
                    imageVector = if (isPlaylists) Icons.AutoMirrored.Rounded.QueueMusic else Icons.AutoMirrored.Outlined.QueueMusic,
                    contentDescription = stringResource(R.string.nav_playlists)
                )
            },
            label = { Text(stringResource(R.string.nav_playlists)) },
            colors = railColors,
            modifier = Modifier.testTag("rail_playlists")
        )

        val isSettings = currentRoute == SonaRoutes.ROUTE_SETTINGS
        NavigationRailItem(
            selected = isSettings,
            onClick = { onNavigate(SonaRoutes.ROUTE_SETTINGS) },
            icon = {
                Icon(
                    imageVector = if (isSettings) Icons.Rounded.Settings else Icons.Outlined.Settings,
                    contentDescription = stringResource(R.string.nav_settings)
                )
            },
            label = { Text(stringResource(R.string.nav_settings)) },
            colors = railColors,
            modifier = Modifier.testTag("rail_settings")
        )
    }
}
