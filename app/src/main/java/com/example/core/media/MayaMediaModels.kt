package com.example.core.media

import android.provider.MediaStore

enum class MediaAppPreference(val id: String) {
    YTMUSIC("ytmusic"),
    YOUTUBE("youtube"),
    AUTO("auto");

    companion object {
        fun fromString(raw: String?): MediaAppPreference {
            val n = raw.orEmpty().lowercase().trim()
            return when {
                n in setOf("ytmusic", "yt_music", "yt music", "youtube music", "youtube_music") -> YTMUSIC
                n in setOf("youtube", "yt", "youtube video") -> YOUTUBE
                else -> AUTO
            }
        }
    }
}

enum class MediaFocusType(
    val mimeType: String,
    val label: String
) {
    SONG(MediaStore.Audio.Media.ENTRY_CONTENT_TYPE, "song"),
    ARTIST(MediaStore.Audio.Artists.ENTRY_CONTENT_TYPE, "artist"),
    ALBUM(MediaStore.Audio.Albums.ENTRY_CONTENT_TYPE, "album"),
    PLAYLIST(MediaStore.Audio.Playlists.ENTRY_CONTENT_TYPE, "playlist"),
    UNSTRUCTURED("vnd.android.cursor.item/*", "music");

    companion object {
        fun fromHintOrQuery(hint: String, query: String): MediaFocusType {
            val h = hint.lowercase().trim()
            when (h) {
                "artist" -> return ARTIST
                "album" -> return ALBUM
                "playlist" -> return PLAYLIST
                "song", "track" -> return SONG
            }
            val q = query.lowercase().trim()
            return when {
                q.contains("playlist") || q.contains("liked songs") || q.contains("liked music") ||
                    q.contains("mix") || q.contains("radio") -> PLAYLIST
                q.contains("album") -> ALBUM
                q.contains("ke gaane") || q.contains("songs by") || q.contains("by ") ||
                    q.endsWith(" songs") || q.endsWith(" gaane") -> ARTIST
                else -> SONG
            }
        }
    }
}

data class YouTubeVideoItem(
    val videoId: String,
    val title: String,
    val channelTitle: String,
    val thumbnailUrl: String,
    val isOfficialChannel: Boolean = false
)

data class YouTubeSearchCardAttachment(
    val query: String,
    val results: List<YouTubeVideoItem>,
    val currentIndex: Int = 0
) {
    val activeVideo: YouTubeVideoItem?
        get() = results.getOrNull(currentIndex.coerceIn(0, (results.size - 1).coerceAtLeast(0)))

    val hasNextResult: Boolean
        get() = results.size > 1

    fun withNextResult(): YouTubeSearchCardAttachment {
        if (results.isEmpty()) return this
        return copy(currentIndex = (currentIndex + 1) % results.size)
    }
}

data class NowPlayingState(
    val isActive: Boolean = false,
    val isPlaying: Boolean = false,
    val title: String = "",
    val artist: String = "",
    val appName: String = "",
    val packageName: String = "",
    val hasSessionAccess: Boolean = false,
    val canControl: Boolean = false
) {
    val displayTitle: String
        get() = title.ifBlank {
            if (appName.isNotBlank()) "Playing on $appName" else "Media playing"
        }

    val displaySubtitle: String
        get() = listOf(artist, appName).filter { it.isNotBlank() }.joinToString(" · ")
}

enum class MediaOutcomeKind {
    PLAYED_DIRECTLY,
    OPENED_APP_OR_SEARCH,
    MISSING_APP,
    FAILED
}

object MediaPackages {
    const val YOUTUBE_MUSIC = "com.google.android.apps.youtube.music"
    const val YOUTUBE = "com.google.android.youtube"
    const val SPOTIFY = "com.spotify.music"
    const val JIOSAAVN = "com.jio.media.jiobeats"
    const val WYNK = "com.bsbportal.music"
    const val GAANA = "com.gaana"
    const val AMAZON_MUSIC = "com.amazon.mp3"
    const val APPLE_MUSIC = "com.apple.android.music"
    const val PLAY_STORE = "com.android.vending"
}
