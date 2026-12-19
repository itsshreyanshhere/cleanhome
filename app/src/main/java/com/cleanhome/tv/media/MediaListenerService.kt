package com.cleanhome.tv.media

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import com.cleanhome.tv.core.safely
import com.cleanhome.tv.overlay.OverlayBridge
import java.util.concurrent.Executors

/**
 * Notification listener used ONLY to see active MediaSessions (getActiveSessions requires an enabled listener).
 * Notifications themselves are ignored. When a session that was playing pauses, stops or disappears, its
 * package, title and artwork are recorded in [MediaHistoryStore].
 */
class MediaListenerService : NotificationListenerService() {
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private var manager: MediaSessionManager? = null
    private val tracked = HashMap<MediaSessionKey, Tracked>()

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list ->
        safely("sessions changed", Unit) { onSessions(list.orEmpty()) }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        safely("listener connect", Unit) {
            val m = getSystemService(MediaSessionManager::class.java) ?: return@safely
            manager = m
            val cn = component(this)
            m.addOnActiveSessionsChangedListener(sessionsListener, cn, main)
            onSessions(m.getActiveSessions(cn))
        }
    }

    override fun onListenerDisconnected() {
        safely("listener disconnect", Unit) { manager?.removeOnActiveSessionsChangedListener(sessionsListener) }
        tracked.values.forEach { it.release() }
        tracked.clear()
        publishPlaying()
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        tracked.values.forEach { it.release() }
        tracked.clear()
        io.shutdown()
        super.onDestroy()
    }

    private fun onSessions(controllers: List<MediaController>) {
        val current = controllers.filter { it.packageName != packageName }.associateBy { MediaSessionKey(it.sessionToken) }
        // Sessions that went away while playing count as stopped.
        (tracked.keys - current.keys).forEach { key ->
            tracked.remove(key)?.let { t ->
                if (t.wasPlaying) t.record()
                t.release()
            }
        }
        current.forEach { (key, controller) ->
            if (key !in tracked) tracked[key] = Tracked(controller).also { it.attach() }
        }
        publishPlaying()
    }

    /** Tells the screen-time overlay whether anything is playing (its Smart mode). */
    private fun publishPlaying() = safely("publish playing", Unit) { OverlayBridge.setPlaying(tracked.values.any { it.playing }) }

    private inner class Tracked(val controller: MediaController) : MediaController.Callback() {
        var wasPlaying = controller.playbackState?.state == PlaybackState.STATE_PLAYING
        /** Playing right now (wasPlaying stays true until a pause is recorded). */
        var playing = wasPlaying
        var metadata: MediaMetadata? = controller.metadata

        fun attach() = safely("register callback", Unit) { controller.registerCallback(this, main) }
        fun release() = safely("unregister callback", Unit) { controller.unregisterCallback(this) }

        override fun onMetadataChanged(m: MediaMetadata?) {
            if (m != null) metadata = m
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            playing = state?.state == PlaybackState.STATE_PLAYING
            publishPlaying()
            when (state?.state) {
                PlaybackState.STATE_PLAYING -> wasPlaying = true
                PlaybackState.STATE_PAUSED, PlaybackState.STATE_STOPPED, PlaybackState.STATE_NONE ->
                    if (wasPlaying) {
                        wasPlaying = false
                        record()
                    }
                else -> Unit
            }
        }

        override fun onSessionDestroyed() {
            playing = false
            publishPlaying()
            if (wasPlaying) record()
            wasPlaying = false
        }

        fun record() {
            val pkg = controller.packageName ?: return
            val m = metadata
            val title = m?.let {
                it.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)?.takeIf(String::isNotBlank)
                    ?: it.getString(MediaMetadata.METADATA_KEY_TITLE)?.takeIf(String::isNotBlank)
            }.orEmpty()
            val art: Bitmap? = m?.let {
                safely("artwork", null) {
                    it.getBitmap(MediaMetadata.METADATA_KEY_ART)
                        ?: it.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                        ?: it.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
                }
            }
            val ctx = applicationContext
            safely("schedule record", Unit) {
                io.execute { safely("record media", Unit) { MediaHistoryStore.record(ctx, pkg, title, art) } }
            }
        }
    }

    /** MediaSession.Token has equals/hashCode; wrap it to make intent explicit. */
    private data class MediaSessionKey(val token: android.media.session.MediaSession.Token)

    companion object {
        fun component(context: Context) = ComponentName(context, MediaListenerService::class.java)
    }
}
