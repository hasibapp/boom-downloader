package com.example.boomdownloader

import android.content.Context
import com.farimarwat.commons.UpdateChannel
import com.farimarwat.commons.UpdateStatus
import com.farimarwat.library.YoutubeDL
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Wraps the single youtubedl-boom AAR (Python + yt-dlp + FFmpeg + aria2c).
 * `init` unpacks the bundled runtimes once; `updateYoutubeDL` replaces the yt-dlp zipapp
 * in-app from the selected GitHub release channel.
 */
object Engine {
  sealed interface State {
    data object Preparing : State
    data class Ready(val versionName: String?) : State
    data class Failed(val message: String) : State
  }

  sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class Done(val status: UpdateStatus, val versionName: String?) : UpdateState
    data class Failed(val message: String) : UpdateState
  }

  private val _state = MutableStateFlow<State>(State.Preparing)
  val state: StateFlow<State> = _state

  private val _updateState = MutableStateFlow<UpdateState>(UpdateState.Idle)
  val updateState: StateFlow<UpdateState> = _updateState

  fun init(context: Context) {
    YoutubeDL.init(
      appContext = context.applicationContext,
      withFfmpeg = true,
      withAria2c = true,
      onSuccess = {
        _state.value = State.Ready(YoutubeDL.versionName(context.applicationContext))
      },
      onError = { error ->
        _state.value = State.Failed(error.message ?: "ইঞ্জিন ইনিশিয়ালাইজেশন ফেল")
      }
    )
  }

  suspend fun updateYoutubeDL(context: Context, channel: UpdateChannel) {
    if (_state.value !is State.Ready) {
      _updateState.value = UpdateState.Failed("ইঞ্জিন এখনো প্রস্তুত নয়")
      return
    }
    _updateState.value = UpdateState.Checking
    try {
      YoutubeDL.updateYoutubeDL(
        appContext = context.applicationContext,
        updateChannel = channel,
        onSuccess = { status ->
          val version = YoutubeDL.versionName(context.applicationContext)
          _updateState.value = UpdateState.Done(status, version)
          if (status == UpdateStatus.DONE) _state.value = State.Ready(version)
        },
        onError = { error ->
          _updateState.value = UpdateState.Failed(error.message ?: "আপডেটের সময় নেটওয়ার্ক ত্রুটি")
        }
      )
    } catch (e: Exception) {
      _updateState.value = UpdateState.Failed(e.message ?: "আপডেট ফেল")
    }
  }
}
