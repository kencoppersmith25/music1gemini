package com.example.music1.gemini

import android.app.PendingIntent
import android.content.Intent
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.core.content.IntentCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.cast.CastPlayer
import com.google.android.gms.cast.framework.CastContext
import com.google.common.util.concurrent.Futures

import androidx.media3.common.Player
import androidx.media3.session.SessionResult

import androidx.media3.common.ForwardingPlayer

import androidx.media3.datasource.okhttp.OkHttpDataSource
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private var exoPlayer: ExoPlayer? = null
    private var castPlayer: CastPlayer? = null

    private var lastNextClickTime = 0L
    private var lastPrevClickTime = 0L

    override fun onCreate() {
        super.onCreate()
        android.util.Log.d("KENCHECK", "PlaybackService: CREATED")
        
        // APPLE CORE MEDIA - The "Master Key" for instant handshakes
        val browserUA = "AppleCoreMedia/1.0.0.19G82 (iPhone; CPU iPhone OS 15_6 like Mac OS X) Mobile/19G82"
        
        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(browserUA)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(5000) // Lowered to fail fast like myTuner
            .setReadTimeoutMs(10000)

        val dataSourceFactory = DefaultDataSource.Factory(this, httpDataSourceFactory)

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(30000, 60000, 4000, 8000) // Double the buffer to stop the KUSC stuttering
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val mediaSourceFactory = DefaultMediaSourceFactory(this)
            .setDataSourceFactory(dataSourceFactory)

        val audioAttributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(C.USAGE_MEDIA)
            .build()

        val rawPlayer = ExoPlayer.Builder(this)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setAudioAttributes(audioAttributes, true) 
            .build()
            
        exoPlayer = rawPlayer

        // WRAP PLAYER TO FORCE NAVIGATION COMMANDS VISIBLE
        val forwardingPlayer = object : ForwardingPlayer(rawPlayer) {
            override fun getAvailableCommands(): Player.Commands {
                return super.getAvailableCommands().buildUpon()
                    .add(Player.COMMAND_SEEK_TO_NEXT)
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                    .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    .build()
            }
            override fun isCommandAvailable(command: Int): Boolean {
                return when (command) {
                    Player.COMMAND_SEEK_TO_NEXT, 
                    Player.COMMAND_SEEK_TO_PREVIOUS,
                    Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                    Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> true
                    else -> super.isCommandAvailable(command)
                }
            }
        }

        // INITIALIZE CAST PLAYER
        try {
            val castContext = CastContext.getSharedInstance(this)
            castPlayer = CastPlayer(castContext)
        } catch (e: Exception) {
            android.util.Log.e("KENCHECK", "CastPlayer init failed", e)
        }

        val intent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE)

        mediaSession = MediaSession.Builder(this, forwardingPlayer)
            .setSessionActivity(pendingIntent)
            .setCallback(object : MediaSession.Callback {
                override fun onConnect(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo
                ): MediaSession.ConnectionResult {
                    val connectionResult = super.onConnect(session, controller)
                    val availablePlayerCommands = connectionResult.availablePlayerCommands.buildUpon()
                        .add(Player.COMMAND_SEEK_TO_NEXT)
                        .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                        .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                        .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                        .add(Player.COMMAND_GET_TIMELINE)
                        .build()
                    return MediaSession.ConnectionResult.accept(
                        connectionResult.availableSessionCommands,
                        availablePlayerCommands
                    )
                }

                override fun onPlayerCommandRequest(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    playerCommand: Int
                ): Int {
                    if (playerCommand == Player.COMMAND_SEEK_TO_NEXT || playerCommand == Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM) {
                        android.util.Log.d("KENCHECK", "Lock Screen: NEXT button pressed")
                        BluetoothBridge.sendCommand("NEXT")
                        return SessionResult.RESULT_SUCCESS
                    }
                    if (playerCommand == Player.COMMAND_SEEK_TO_PREVIOUS || playerCommand == Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM) {
                        android.util.Log.d("KENCHECK", "Lock Screen: PREV button pressed")
                        BluetoothBridge.sendCommand("PREV")
                        return SessionResult.RESULT_SUCCESS
                    }
                    return super.onPlayerCommandRequest(session, controller, playerCommand)
                }

                override fun onMediaButtonEvent(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    intent: Intent
                ): Boolean {
                    val keyEvent = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
                    if (keyEvent != null && keyEvent.action == KeyEvent.ACTION_DOWN) {
                        val code = keyEvent.keyCode
                        val currentTime = System.currentTimeMillis()
                        
                        // READ UPDATED DELAY FROM PREFS
                        val prefs = getSharedPreferences("radio_state", android.content.Context.MODE_PRIVATE)
                        val currentDelay = prefs.getLong("double_click_delay", 1500L)
                        
                        android.util.Log.d("KENCHECK", "BT Button Captured: $code (Delay: $currentDelay)")
                        
                        when (code) {
                            KeyEvent.KEYCODE_MEDIA_NEXT, 87 -> {
                                if (currentTime - lastNextClickTime < currentDelay) {
                                    android.util.Log.d("KENCHECK", "BRIDGE: Double Click NEXT -> Category")
                                    BluetoothBridge.sendCommand("NEXT_CATEGORY")
                                } else {
                                    android.util.Log.d("KENCHECK", "BRIDGE: Single Click NEXT -> Station")
                                    BluetoothBridge.sendCommand("NEXT")
                                }
                                lastNextClickTime = currentTime
                                return true
                            }
                            KeyEvent.KEYCODE_MEDIA_PREVIOUS, 88 -> {
                                if (currentTime - lastPrevClickTime < currentDelay) {
                                    android.util.Log.d("KENCHECK", "BRIDGE: Double Click PREV -> Category")
                                    BluetoothBridge.sendCommand("PREV_CATEGORY")
                                } else {
                                    android.util.Log.d("KENCHECK", "BRIDGE: Single Click PREV -> Station")
                                    BluetoothBridge.sendCommand("PREV")
                                }
                                lastPrevClickTime = currentTime
                                return true
                            }
                            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 79, 126, 127 -> {
                                val p = mediaSession?.player
                                if (p != null) {
                                    if (p.isPlaying) p.pause() else p.play()
                                }
                                return true
                            }
                        }
                    }
                    return super.onMediaButtonEvent(session, controller, intent)
                }
            })
            .build()
            
        // LISTEN FOR CAST STATE CHANGES
        castPlayer?.setSessionAvailabilityListener(object : androidx.media3.cast.SessionAvailabilityListener {
            override fun onCastSessionAvailable() {
                android.util.Log.d("KENCHECK", "CAST: Session Available - Switching to CastPlayer")
                switchToCast()
            }
            override fun onCastSessionUnavailable() {
                android.util.Log.d("KENCHECK", "CAST: Session Unavailable - Switching to ExoPlayer")
                switchToExo()
            }
        })
    }

    private fun switchToCast() {
        val cast = castPlayer ?: return
        val exo = exoPlayer ?: return
        val session = mediaSession ?: return
        
        android.util.Log.d("KENCHECK", "CAST: Switching to TV. Stopping Phone Player.")
        
        // Transfer current item
        val currentMediaItem = exo.currentMediaItem
        
        // STOP phone playback immediately to prevent double-audio
        exo.stop()
        exo.clearMediaItems()
        
        session.player = cast
        
        if (currentMediaItem != null) {
            // FORCE RE-PREPARE with a slight delay to allow TV player to initialize
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                cast.setMediaItem(currentMediaItem)
                cast.prepare()
                cast.play()
            }, 1500)
        }
    }

    private fun switchToExo() {
        val exo = exoPlayer ?: return
        val cast = castPlayer ?: return
        val session = mediaSession ?: return
        
        android.util.Log.d("KENCHECK", "CAST: Switching to Phone. Stopping TV.")
        
        cast.stop()
        cast.clearMediaItems()
        
        val currentMediaItem = cast.currentMediaItem
        session.player = exo
        
        if (currentMediaItem != null) {
            exo.setMediaItem(currentMediaItem)
            exo.prepare()
            exo.play()
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player != null) {
            player.pause()
            player.stop()
        }
        stopSelf()
    }

    override fun onDestroy() {
        android.util.Log.d("KENCHECK", "PlaybackService: DESTROYED")
        castPlayer?.release()
        exoPlayer?.release()
        mediaSession?.release()
        super.onDestroy()
    }
}
