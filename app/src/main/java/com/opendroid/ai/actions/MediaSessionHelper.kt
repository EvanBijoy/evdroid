package com.opendroid.ai.actions

import android.app.SearchManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Bundle
import android.provider.MediaStore
import com.opendroid.ai.core.service.OpenDroidNotificationListener

data class NowPlayingInfo(
    val packageName: String,
    val appLabel: String,
    val title: String,
    val artist: String,
    val album: String,
    val isPlaying: Boolean,
    val positionMs: Long,
    val durationMs: Long,
    val albumArt: Bitmap?
)

object MediaSessionHelper {

    private fun getControllers(context: Context): List<MediaController> {
        val manager = context.getSystemService(MediaSessionManager::class.java) ?: return emptyList()
        val listener = ComponentName(context, OpenDroidNotificationListener::class.java)
        return try {
            manager.getActiveSessions(listener)
        } catch (_: SecurityException) {
            emptyList()
        } catch (_: RuntimeException) {
            emptyList()
        }
    }

    private fun pickPrimaryController(context: Context): MediaController? {
        val controllers = getControllers(context)
        return controllers.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: controllers.firstOrNull { it.metadata != null }
            ?: controllers.firstOrNull()
    }

    fun getActiveNowPlaying(context: Context): NowPlayingInfo? {
        val controller = pickPrimaryController(context) ?: return null
        val meta = controller.metadata ?: return null
        val title = meta.getString(MediaMetadata.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() } ?: return null
        val artist = meta.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: ""
        val album = meta.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: ""
        val art = meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: meta.getBitmap(MediaMetadata.METADATA_KEY_ART)
        val state = controller.playbackState
        val isPlaying = state?.state == PlaybackState.STATE_PLAYING
        val positionMs = state?.position ?: 0L
        val durationMs = meta.getLong(MediaMetadata.METADATA_KEY_DURATION).coerceAtLeast(0L)
        val appLabel = when (controller.packageName) {
            "com.spotify.music" -> "SPOTIFY"
            "com.google.android.apps.youtube.music" -> "YT MUSIC"
            "com.google.android.youtube" -> "YOUTUBE"
            else -> controller.packageName.substringAfterLast('.').uppercase()
        }
        return NowPlayingInfo(
            packageName = controller.packageName,
            appLabel = appLabel,
            title = title,
            artist = artist,
            album = album,
            isPlaying = isPlaying,
            positionMs = positionMs,
            durationMs = durationMs,
            albumArt = art
        )
    }

    fun pause(context: Context): Boolean {
        val controller = pickPrimaryController(context) ?: return false
        return try {
            controller.transportControls.pause()
            true
        } catch (_: Exception) {
            false
        }
    }

    fun play(context: Context): Boolean {
        val controller = pickPrimaryController(context) ?: return false
        return try {
            controller.transportControls.play()
            true
        } catch (_: Exception) {
            false
        }
    }

    fun togglePlayPause(context: Context): Boolean {
        val controller = pickPrimaryController(context) ?: return false
        val isPlaying = controller.playbackState?.state == PlaybackState.STATE_PLAYING
        return if (isPlaying) pause(context) else play(context)
    }

    fun skipNext(context: Context): Boolean {
        val controller = pickPrimaryController(context) ?: return false
        return try {
            controller.transportControls.skipToNext()
            true
        } catch (_: Exception) {
            false
        }
    }

    fun skipPrevious(context: Context): Boolean {
        val controller = pickPrimaryController(context) ?: return false
        return try {
            val posMs = controller.playbackState?.position ?: 0L
            controller.transportControls.skipToPrevious()
            // Spotify/media apps restart the current song when >3s in; send a second skipToPrevious to jump back a track.
            if (posMs > 3_000L) {
                Thread.sleep(180L)
                controller.transportControls.skipToPrevious()
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun seekTo(context: Context, positionMs: Long): Boolean {
        val controller = pickPrimaryController(context) ?: return false
        return try {
            controller.transportControls.seekTo(positionMs.coerceAtLeast(0L))
            true
        } catch (_: Exception) {
            false
        }
    }

    fun playFromActiveSession(context: Context, app: String, query: String): Boolean {
        if (query.isBlank()) return false
        val controllers = getControllers(context)
        val target = controllers.firstOrNull { controller ->
            AndroidMediaPlaybackVerifier.isTargetApp(controller.packageName, app)
        } ?: return false
        val extras = Bundle().apply {
            putString(SearchManager.QUERY, query)
            putString(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.Audio.Media.ENTRY_CONTENT_TYPE)
        }
        return try {
            target.transportControls.playFromSearch(query, extras)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun getAppPlaybackSnapshot(context: Context, app: String): Pair<Int?, String?> {
        val controller = getControllers(context).firstOrNull {
            AndroidMediaPlaybackVerifier.isTargetApp(it.packageName, app)
        } ?: return null to null
        return controller.playbackState?.state to controller.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
    }

    fun isAppPlaying(
        context: Context,
        app: String,
        baselineTitle: String? = null,
        baselineState: Int? = null
    ): Boolean {
        return getControllers(context).any { controller ->
            if (!AndroidMediaPlaybackVerifier.isTargetApp(controller.packageName, app)) return@any false
            if (controller.playbackState?.state != PlaybackState.STATE_PLAYING) return@any false
            val title = controller.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
            (!title.isNullOrBlank() && title != baselineTitle) ||
                (baselineState != PlaybackState.STATE_PLAYING && controller.metadata != null)
        }
    }
}
