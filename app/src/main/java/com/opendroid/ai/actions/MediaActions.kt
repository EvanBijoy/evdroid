package com.opendroid.ai.actions

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import android.view.KeyEvent
import androidx.core.net.toUri
import com.opendroid.ai.actions.base.Action
import com.opendroid.ai.actions.base.ActionResult
import com.opendroid.ai.core.util.DeviceCapabilities
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MediaActions @Inject constructor(
    private val playbackVerifier: MediaPlaybackVerifier,
    private val reactiveUiLoop: dagger.Lazy<com.opendroid.ai.core.agent.ReactiveUiLoop>
) {

    fun getActions(): List<Action> = listOf(
        PlayMusicAction(playbackVerifier, reactiveUiLoop),
        PauseMusicAction(),
        ResumeMusicAction(),
        NextTrackAction(),
        PrevTrackAction(),
        SetVolumeMusicAction(),
        NowPlayingInfoAction(),
        SeekMediaAction(),
        PlayYoutubeAction(playbackVerifier, reactiveUiLoop),
        TakePhotoAction(),
        RecordVideoAction()
    )

    private class PlayMusicAction(
        private val playbackVerifier: MediaPlaybackVerifier,
        private val reactiveUiLoop: dagger.Lazy<com.opendroid.ai.core.agent.ReactiveUiLoop>
    ) : Action {
        override val name: String = "PLAY_MUSIC"
        override suspend fun execute(params: Map<String, String>, context: Context): ActionResult {
            val query = params["query"] ?: ""
            val app = params["app"] ?: "spotify"
            return try {
                val normalizedApp = app.lowercase()
                if (normalizedApp !in setOf("spotify", "youtube", "local")) {
                    return ActionResult(false, null, "That music app is not supported.")
                }

                val (baselineState, baselineTitle) = MediaSessionHelper.getAppPlaybackSnapshot(context, normalizedApp)

                // 1. Prefer direct background MediaController.playFromSearch when a session is active (no UI switch)
                if (query.isNotBlank() && MediaSessionHelper.playFromActiveSession(context, normalizedApp, query)) {
                    if (playbackVerifier.awaitVerifiedPlayback(context, normalizedApp, query, baselineTitle, baselineState, 2_500L)) {
                        return ActionResult(true, "Playing '$query' in the background!", null)
                    }
                }

                val encQuery = URLEncoder.encode(query, "UTF-8")
                val intent = when (normalizedApp) {
                    "spotify" -> {
                        val searchIntent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
                            setPackage("com.spotify.music")
                            putExtra(android.app.SearchManager.QUERY, query)
                            putExtra(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.Audio.Media.ENTRY_CONTENT_TYPE)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        if (searchIntent.resolveActivity(context.packageManager) != null && query.isNotBlank()) {
                            searchIntent
                        } else {
                            Intent(Intent.ACTION_VIEW, "spotify:search:$encQuery".toUri()).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                        }
                    }
                    "youtube" -> {
                        Intent(Intent.ACTION_VIEW, "https://music.youtube.com/search?q=$encQuery".toUri()).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    }
                    else -> {
                        Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
                            putExtra(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.Audio.Media.ENTRY_CONTENT_TYPE)
                            putExtra(MediaStore.EXTRA_MEDIA_TITLE, query)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    }
                }
                if (intent.resolveActivity(context.packageManager) == null) {
                    return ActionResult(false, null, "The requested music app isn't available on this device.")
                }
                context.startActivity(intent)
                if (playbackVerifier.awaitVerifiedPlayback(context, normalizedApp, query, baselineTitle, baselineState, 2_000L)) {
                    ActionResult(true, if (query.isNotEmpty()) "Playing '$query' for you!" else "Music is playing!", null)
                } else {
                    // Deterministic Accessibility tap on Spotify/YTM search results (avoids top search bar & bottom miniplayer)
                    val service = com.opendroid.ai.accessibility.OpenDroidAccessibilityService.getInstance()
                    if (service != null && query.isNotBlank()) {
                        val filterLabels = setOf("songs", "artists", "albums", "playlists", "podcasts", "profiles", "genres", "top", "all")
                        var clicked = false
                        val deadline = System.currentTimeMillis() + 4_000L
                        while (System.currentTimeMillis() < deadline && !clicked) {
                            val nodes = service.dumpInteractiveNodes(maxNodes = 60)
                            val candidate = nodes.firstOrNull { node ->
                                !node.editable &&
                                    node.centerY in 480..1900 &&
                                    node.text.lowercase().trim() !in filterLabels &&
                                    (node.text.contains(query, ignoreCase = true) ||
                                        node.contentDesc.contains(query, ignoreCase = true))
                            } ?: nodes.firstOrNull { node ->
                                !node.editable &&
                                    node.centerY in 520..1200 &&
                                    node.contentDesc.equals("Play", ignoreCase = true)
                            }
                            if (candidate != null) {
                                clicked = service.clickNode(candidate.index)
                                break
                            }
                            kotlinx.coroutines.delay(450L)
                        }
                        if (clicked && playbackVerifier.awaitVerifiedPlayback(context, normalizedApp, query, baselineTitle, baselineState, 3_000L)) {
                            return ActionResult(true, "Playing '$query'!", null)
                        }
                    }
                    ActionResult(false, null, "The music app opened, but playback could not be verified.")
                }
            } catch (e: Exception) {
                Log.e("PlayMusic", "Music action failed: ${e.javaClass.simpleName}")
                ActionResult(false, null, "Couldn't play that right now. Try again?")
            }
        }
    }

    private class PauseMusicAction : Action {
        override val name: String = "PAUSE_MUSIC"
        override suspend fun execute(params: Map<String, String>, context: Context): ActionResult {
            return try {
                if (!MediaSessionHelper.pause(context)) {
                    sendMediaKeyEvent(context, KeyEvent.KEYCODE_MEDIA_PAUSE)
                }
                ActionResult(true, "Music paused!", null)
            } catch (e: Exception) {
                Log.e("PauseMusic", "Pause failed: ${e.localizedMessage}")
                ActionResult(false, null, "Couldn't pause the music.")
            }
        }
    }

    private class ResumeMusicAction : Action {
        override val name: String = "RESUME_MUSIC"
        override suspend fun execute(params: Map<String, String>, context: Context): ActionResult {
            return try {
                if (!MediaSessionHelper.play(context)) {
                    sendMediaKeyEvent(context, KeyEvent.KEYCODE_MEDIA_PLAY)
                }
                ActionResult(true, "Music resumed!", null)
            } catch (e: Exception) {
                Log.e("ResumeMusic", "Resume failed: ${e.localizedMessage}")
                ActionResult(false, null, "Couldn't resume the music.")
            }
        }
    }

    private class NextTrackAction : Action {
        override val name: String = "NEXT_TRACK"
        override suspend fun execute(params: Map<String, String>, context: Context): ActionResult {
            return try {
                if (!MediaSessionHelper.skipNext(context)) {
                    sendMediaKeyEvent(context, KeyEvent.KEYCODE_MEDIA_NEXT)
                }
                ActionResult(true, "Skipped to the next song!", null)
            } catch (e: Exception) {
                Log.e("NextTrack", "Skip failed: ${e.localizedMessage}")
                ActionResult(false, null, "Couldn't skip the track.")
            }
        }
    }

    private class PrevTrackAction : Action {
        override val name: String = "PREV_TRACK"
        override suspend fun execute(params: Map<String, String>, context: Context): ActionResult {
            return try {
                if (!MediaSessionHelper.skipPrevious(context)) {
                    sendMediaKeyEvent(context, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                }
                ActionResult(true, "Going back to the previous song!", null)
            } catch (e: Exception) {
                Log.e("PrevTrack", "Back failed: ${e.localizedMessage}")
                ActionResult(false, null, "Couldn't go back.")
            }
        }
    }

    private class SetVolumeMusicAction : Action {
        override val name: String = "SET_VOLUME_MUSIC"
        override suspend fun execute(params: Map<String, String>, context: Context): ActionResult {
            val level = params["level"]?.toIntOrNull() ?: 50
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            return try {
                val maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                val targetVolume = (level * maxVolume) / 100
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVolume, AudioManager.FLAG_SHOW_UI)
                ActionResult(true, "Music volume is at $level% now.", null)
            } catch (e: Exception) {
                Log.e("SetVolumeMusic", "Volume failed: ${e.localizedMessage}")
                ActionResult(false, null, "Couldn't change the music volume.")
            }
        }
    }

    private class NowPlayingInfoAction : Action {
        override val name: String = "NOW_PLAYING_INFO"
        override suspend fun execute(params: Map<String, String>, context: Context): ActionResult {
            val info = MediaSessionHelper.getActiveNowPlaying(context)
                ?: return ActionResult(false, null, "Nothing is playing right now, or notification access isn't granted.")
            val state = if (info.isPlaying) "Playing" else "Paused"
            val by = if (info.artist.isNotBlank()) " by ${info.artist}" else ""
            return ActionResult(true, "$state '${info.title}'$by on ${info.appLabel}.", null)
        }
    }

    private class SeekMediaAction : Action {
        override val name: String = "SEEK_MEDIA"
        override suspend fun execute(params: Map<String, String>, context: Context): ActionResult {
            val seconds = params["seconds"]?.toLongOrNull() ?: 0L
            val info = MediaSessionHelper.getActiveNowPlaying(context)
                ?: return ActionResult(false, null, "No active media session to seek.")
            val deltaMs = seconds * 1000L
            val targetMs = if (params["mode"]?.lowercase() == "absolute") {
                deltaMs
            } else {
                (info.positionMs + deltaMs).coerceAtLeast(0L)
            }
            return if (MediaSessionHelper.seekTo(context, targetMs)) {
                ActionResult(true, "Seeked '${info.title}'.", null)
            } else {
                ActionResult(false, null, "Couldn't seek the current track.")
            }
        }
    }

    private class PlayYoutubeAction(
        private val playbackVerifier: MediaPlaybackVerifier,
        private val reactiveUiLoop: dagger.Lazy<com.opendroid.ai.core.agent.ReactiveUiLoop>
    ) : Action {
        override val name: String = "PLAY_YOUTUBE"
        override suspend fun execute(params: Map<String, String>, context: Context): ActionResult {
            val query = params["query"] ?: ""
            return try {
                val (baselineState, baselineTitle) = MediaSessionHelper.getAppPlaybackSnapshot(context, "youtube")
                val encQuery = URLEncoder.encode(query, "UTF-8")
                val uri = "https://www.youtube.com/results?search_query=$encQuery".toUri()
                val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                    setPackage("com.google.android.youtube")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (intent.resolveActivity(context.packageManager) != null) {
                    context.startActivity(intent)
                    val service = com.opendroid.ai.accessibility.OpenDroidAccessibilityService.getInstance()
                    if (service != null && query.isNotBlank()) {
                        val cleanTerms = query.lowercase()
                            .replace(Regex("""\b(any|a|the|video|videos|by|on|youtube|from|play)\b"""), " ")
                            .trim()
                            .split(Regex("\\s+"))
                            .filter { it.length >= 2 }
                        var clicked = false
                        val deadline = System.currentTimeMillis() + 4_500L
                        while (System.currentTimeMillis() < deadline && !clicked) {
                            val nodes = service.dumpInteractiveNodes(maxNodes = 60)
                            val videoCard = nodes.firstOrNull { node ->
                                !node.editable &&
                                    node.centerY in 380..1950 &&
                                    !node.contentDesc.contains("Shorts", ignoreCase = true) &&
                                    !node.text.equals("Filters", ignoreCase = true) &&
                                    (node.contentDesc.contains("minute", ignoreCase = true) ||
                                        node.contentDesc.contains("second", ignoreCase = true) ||
                                        node.contentDesc.contains("hour", ignoreCase = true) ||
                                        node.contentDesc.contains("view", ignoreCase = true) ||
                                        (cleanTerms.isNotEmpty() && cleanTerms.all {
                                            node.text.contains(it, ignoreCase = true) ||
                                                node.contentDesc.contains(it, ignoreCase = true)
                                        }))
                            }
                            if (videoCard != null) {
                                clicked = service.clickNode(videoCard.index)
                                break
                            }
                            kotlinx.coroutines.delay(500L)
                        }
                    }
                    if (playbackVerifier.awaitVerifiedPlayback(context, "youtube", query, baselineTitle, baselineState, 3_500L)) {
                        ActionResult(true, if (query.isNotEmpty()) "Playing '$query' on YouTube!" else "YouTube is playing!", null)
                    } else {
                        ActionResult(false, null, "YouTube opened, but playback could not be verified.")
                    }
                } else {
                    val browserIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(browserIntent)
                    ActionResult(false, null, "The YouTube app isn't installed; I opened the search in your browser, but playback could not be verified.")
                }
            } catch (e: Exception) {
                Log.e("PlayYoutube", "YouTube action failed: ${e.javaClass.simpleName}")
                ActionResult(false, null, "Couldn't open YouTube right now.")
            }
        }
    }

    private class TakePhotoAction : Action {
        override val name: String = "TAKE_PHOTO"
        override suspend fun execute(params: Map<String, String>, context: Context): ActionResult {
            // Camera hardware is optional (see AndroidManifest uses-feature).
            if (!DeviceCapabilities.hasCamera(context)) {
                return ActionResult(false, null, "This device doesn't have a camera.")
            }
            val camera = params["camera"] ?: "back"
            return try {
                val intent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    if (camera.lowercase() == "front") {
                        putExtra("android.intent.extras.CAMERA_FACING", 1)
                        putExtra("android.intent.extras.LENS_FACING_FRONT", 1)
                        putExtra("android.intent.extra.USE_FRONT_CAMERA", true)
                    } else {
                        putExtra("android.intent.extras.CAMERA_FACING", 0)
                        putExtra("android.intent.extras.LENS_FACING_BACK", 1)
                    }
                }
                context.startActivity(intent)
                ActionResult(true, "Camera is ready — snap away!", null)
            } catch (e: Exception) {
                Log.e("TakePhoto", "Camera failed: ${e.localizedMessage}")
                ActionResult(false, null, "Couldn't open the camera.")
            }
        }
    }

    private class RecordVideoAction : Action {
        override val name: String = "RECORD_VIDEO"
        override suspend fun execute(params: Map<String, String>, context: Context): ActionResult {
            // Camera hardware is optional (see AndroidManifest uses-feature).
            if (!DeviceCapabilities.hasCamera(context)) {
                return ActionResult(false, null, "This device doesn't have a camera.")
            }
            val camera = params["camera"] ?: "back"
            return try {
                val intent = Intent(MediaStore.INTENT_ACTION_VIDEO_CAMERA).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    if (camera.lowercase() == "front") {
                        putExtra("android.intent.extras.CAMERA_FACING", 1)
                    } else {
                        putExtra("android.intent.extras.CAMERA_FACING", 0)
                    }
                }
                context.startActivity(intent)
                ActionResult(true, "Camera is ready for video!", null)
            } catch (e: Exception) {
                Log.e("RecordVideo", "Video camera failed: ${e.localizedMessage}")
                ActionResult(false, null, "Couldn't open the video camera.")
            }
        }
    }

    companion object {
        private fun sendMediaKeyEvent(context: Context, keyCode: Int) {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val eventTime = SystemClock.uptimeMillis()
            
            val downEvent = KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, keyCode, 0)
            audioManager.dispatchMediaKeyEvent(downEvent)
            
            val upEvent = KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, keyCode, 0)
            audioManager.dispatchMediaKeyEvent(upEvent)
        }
    }
}
