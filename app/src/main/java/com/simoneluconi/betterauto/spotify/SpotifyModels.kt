package com.simoneluconi.betterauto.spotify

import androidx.compose.ui.graphics.ImageBitmap

data class SpotifyTrack(
    val id: String,
    val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val imageUrl: String?,
    val durationMs: Long,
    /** Unique key inside a queue so duplicate tracks stay distinct when reordering. */
    val queueKey: String = uri,
)

data class SpotifyPlaylist(
    val id: String,
    val name: String,
    val imageUrl: String?,
    val trackCount: Int,
    val isLikedSongs: Boolean = false,
)

data class SpotifyAuthState(
    val clientId: String = "",
    val signedIn: Boolean = false,
    val userName: String? = null,
    val userImageUrl: String? = null,
    val busy: Boolean = false,
    val error: String? = null,
)

data class PlaylistTracksState(
    val playlist: SpotifyPlaylist,
    val tracks: List<SpotifyTrack> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
)

enum class SpotifyToastKind {
    ADDED_TO_QUEUE,
    PLAYING_PLAYLIST,
    INFO,
}

data class SpotifyToast(
    val id: Long,
    val kind: SpotifyToastKind,
    val title: String,
    val subtitle: String? = null,
    val queuePlace: Int? = null,
)

data class SpotifyUiState(
    val signedIn: Boolean = false,
    val currentUri: String? = null,
    val currentTrackId: String? = null,
    val currentLiked: Boolean? = null,
    val queue: List<SpotifyTrack> = emptyList(),
    val queueLoading: Boolean = false,
    val queueSyncing: Boolean = false,
    val playlists: List<SpotifyPlaylist> = emptyList(),
    val playlistsLoading: Boolean = false,
    val openPlaylist: PlaylistTracksState? = null,
    val statusMessage: String? = null,
    val toast: SpotifyToast? = null,
    val error: String? = null,
    val artTick: Int = 0,
) {
    val upNext: SpotifyTrack? get() = queue.firstOrNull()
}
