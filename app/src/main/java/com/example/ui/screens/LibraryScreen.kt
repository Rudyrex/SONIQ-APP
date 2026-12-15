package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AudioTrack
import com.example.model.SortDirection
import com.example.model.TrackSortField
import com.example.player.PlaybackUiState
import com.example.ui.components.TrackRow
import com.example.viewmodel.LibraryUiState

@Composable
fun LibraryScreen(
    libraryState: LibraryUiState,
    searchQuery: String,
    sortField: TrackSortField,
    sortDirection: SortDirection,
    playbackState: PlaybackUiState,
    onSearchQueryChange: (String) -> Unit,
    onSelectSortOption: (TrackSortField, SortDirection) -> Unit,
    onRequestPermission: () -> Unit,
    onPickAudioFile: () -> Unit,
    onRefresh: () -> Unit,
    onPlayTrack: (AudioTrack, List<AudioTrack>) -> Unit,
    onAddToPlaylist: (AudioTrack) -> Unit,
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier
) {
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var isSearchOpen by rememberSaveable { mutableStateOf(false) }
    val searchFocusRequester = remember { FocusRequester() }

    LaunchedEffect(isSearchOpen) {
        if (isSearchOpen) {
            runCatching { searchFocusRequester.requestFocus() }
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        modifier = modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp)
                    .padding(horizontal = 16.dp)
            ) {
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f)
                    )

                    IconButton(
                        onClick = {
                            if (isSearchOpen) {
                                isSearchOpen = false
                                onSearchQueryChange("")
                            } else {
                                isSearchOpen = true
                            }
                        },
                        modifier = Modifier.testTag("library_search_toggle_button")
                    ) {
                        Icon(
                            imageVector = if (isSearchOpen) Icons.Rounded.Close else Icons.Rounded.Search,
                            contentDescription = if (isSearchOpen) "Cerrar búsqueda" else "Buscar",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }

                    Box {
                        IconButton(
                            onClick = { sortMenuExpanded = true },
                            modifier = Modifier.testTag("library_sort_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Sort,
                                contentDescription = "Ordenar canciones",
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                        DropdownMenu(
                            expanded = sortMenuExpanded,
                            onDismissRequest = { sortMenuExpanded = false }
                        ) {
                            TrackSortField.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option.label) },
                                    trailingIcon = {
                                        if (option == sortField) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    },
                                    onClick = {
                                        sortMenuExpanded = false
                                        onSelectSortOption(option, sortDirection)
                                    },
                                    modifier = Modifier.testTag("sort_option_${option.name.lowercase()}")
                                )
                            }
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            )
                            SortDirection.entries.forEach { direction ->
                                DropdownMenuItem(
                                    text = { Text(direction.label) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (direction == SortDirection.ASCENDING) {
                                                Icons.Rounded.ArrowUpward
                                            } else {
                                                Icons.Rounded.ArrowDownward
                                            },
                                            contentDescription = null,
                                            tint = if (direction == sortDirection) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                    },
                                    trailingIcon = {
                                        if (direction == sortDirection) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    },
                                    onClick = {
                                        sortMenuExpanded = false
                                        onSelectSortOption(sortField, direction)
                                    },
                                    modifier = Modifier.testTag("sort_direction_${direction.name.lowercase()}")
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                when (libraryState) {
                    is LibraryUiState.CacheWarming -> {
                        Box(modifier = Modifier.fillMaxSize())
                    }

                    is LibraryUiState.PermissionRequired -> {
                        PermissionEmptyCard(
                            onGrantPermission = onRequestPermission,
                            onPickAudioFile = onPickAudioFile
                        )
                    }

                    is LibraryUiState.Loading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(bottom = bottomContentPadding),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "Escaneando todas las carpetas…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    is LibraryUiState.Loaded -> {
                        AnimatedVisibility(
                            visible = isSearchOpen || searchQuery.isNotEmpty(),
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            Column {
                                val searchPlaceholder = if (libraryState.totalCount == 1) {
                                    "Buscar en 1 canción…"
                                } else {
                                    "Buscar en ${libraryState.totalCount} canciones…"
                                }
                                OutlinedTextField(
                                    value = searchQuery,
                                    onValueChange = onSearchQueryChange,
                                    placeholder = {
                                        Text(
                                            text = searchPlaceholder,
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Search,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    },
                                    trailingIcon = {
                                        if (searchQuery.isNotEmpty()) {
                                            IconButton(
                                                onClick = { onSearchQueryChange("") },
                                                modifier = Modifier.testTag("library_clear_search")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Clear,
                                                    contentDescription = "Limpiar búsqueda",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    },
                                    singleLine = true,
                                    shape = RoundedCornerShape(18.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(searchFocusRequester)
                                        .testTag("library_search_input")
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                            }
                        }

                        if (libraryState.tracks.isEmpty()) {
                            EmptyAudioState(
                                isFiltered = searchQuery.isNotBlank(),
                                onRefresh = onRefresh,
                                onPickAudioFile = onPickAudioFile
                            )
                        } else {
                            val listState = rememberLazyListState()
                            var keepPinnedToTop by remember { mutableStateOf(true) }

                            LaunchedEffect(listState) {
                                snapshotFlow {
                                    listState.isScrollInProgress to
                                        (listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0)
                                }.collect { (scrolling, atTop) ->
                                    if (scrolling) {
                                        keepPinnedToTop = atTop
                                    }
                                }
                            }

                            LaunchedEffect(libraryState.sortField, libraryState.sortDirection, searchQuery) {
                                keepPinnedToTop = true
                                listState.scrollToItem(0)
                            }

                            LaunchedEffect(libraryState.tracks) {
                                if (keepPinnedToTop) {
                                    listState.scrollToItem(0)
                                }
                            }

                            LazyColumn(
                                state = listState,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                contentPadding = PaddingValues(bottom = bottomContentPadding + 16.dp),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("library_track_list")
                            ) {
                                items(
                                    items = libraryState.tracks,
                                    key = { it.contentUri.toString() }
                                ) { track ->
                                    val isCurrent =
                                        playbackState.currentTrack?.contentUri == track.contentUri
                                    TrackRow(
                                        track = track,
                                        isCurrent = isCurrent,
                                        isPlaying = isCurrent && playbackState.isPlaying,
                                        onClick = { onPlayTrack(track, libraryState.tracks) },
                                        onAddToPlaylist = { onAddToPlaylist(track) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionEmptyCard(
    onGrantPermission: () -> Unit,
    onPickAudioFile: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 24.dp)
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_empty_library_1797191776820),
            contentDescription = stringResource(R.string.permission_title),
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .height(190.dp)
                .clip(RoundedCornerShape(24.dp))
        )
        Spacer(modifier = Modifier.height(24.dp))
        Text(
            text = stringResource(R.string.permission_title),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.permission_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(24.dp))
        Button(
            onClick = onGrantPermission,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("grant_audio_permission_button")
        ) {
            Text(stringResource(R.string.permission_grant_button))
        }
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedButton(
            onClick = onPickAudioFile,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("permission_pick_file_button")
        ) {
            Text(stringResource(R.string.permission_pick_file_button))
        }
    }
}

@Composable
private fun EmptyAudioState(
    isFiltered: Boolean,
    onRefresh: () -> Unit,
    onPickAudioFile: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp)
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_empty_library_1797191776820),
            contentDescription = stringResource(R.string.empty_library_title),
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .height(170.dp)
                .clip(RoundedCornerShape(24.dp))
        )
        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = if (isFiltered) "Sin coincidencias" else stringResource(R.string.empty_library_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (isFiltered) {
                "Prueba con otro título, nombre de archivo o artista."
            } else {
                stringResource(R.string.empty_library_subtitle)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (!isFiltered) {
            Spacer(modifier = Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalButton(
                    onClick = onRefresh,
                    modifier = Modifier.testTag("empty_refresh_button")
                ) {
                    Text("Escanear de nuevo")
                }
                OutlinedButton(
                    onClick = onPickAudioFile,
                    modifier = Modifier.testTag("empty_pick_file_button")
                ) {
                    Text("Elegir archivo")
                }
            }
        }
    }
}
