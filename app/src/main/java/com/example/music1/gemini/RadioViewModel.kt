package com.example.music1.gemini

import android.app.Application
import android.content.ComponentName
import androidx.lifecycle.AndroidViewModel
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class RadioViewModel(application: Application) : AndroidViewModel(application) {
    
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private val _controller = MutableStateFlow<Player?>(null)
    val player: StateFlow<Player?> = _controller.asStateFlow()

    // Pass application to RadioController
    val radioController = RadioController(application)

    init {
        val sessionToken = SessionToken(application, ComponentName(application, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(application, sessionToken).buildAsync()
        controllerFuture?.addListener({
            val controller = controllerFuture?.get()
            _controller.value = controller
            if (controller != null) {
                radioController.setPlayer(controller)
            }
        }, MoreExecutors.directExecutor())
    }

    override fun onCleared() {
        super.onCleared()
        controllerFuture?.let {
            MediaController.releaseFuture(it)
        }
        radioController.exit()
    }
}
