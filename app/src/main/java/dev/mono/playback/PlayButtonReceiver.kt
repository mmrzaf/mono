package dev.mono.playback

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaButtonReceiver
import dev.mono.Mono
import kotlinx.coroutines.launch

/**
 * Starts playback from a headset button while the app is not running. The system crashes a service
 * that is started this way and does not play, so the button is ignored when no queue is saved.
 */
@OptIn(UnstableApi::class)
class PlayButtonReceiver : BroadcastReceiver() {
    private val starter = MediaButtonReceiver()

    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as Mono).container
        val pending = goAsync()
        container.scope.launch {
            try {
                if (container.playbackStore.hasQueue()) starter.onReceive(context, intent)
            } finally {
                pending.finish()
            }
        }
    }
}
