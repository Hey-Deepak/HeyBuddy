package com.heybuddy.base

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

/**
 * DroidLibs-style base: state in `mutableStateOf` fields; toasts, dialogs and the loader go through [uiEvents]
 * to the screen's UiEventHost. The channel lives here, so no setup step is needed (unlike DroidLibs' lateinit).
 */
open class BaseViewModel : ViewModel() {

    private val uiEventChannel = Channel<UiEvent>(Channel.BUFFERED)
    val uiEvents: Flow<UiEvent> = uiEventChannel.receiveAsFlow()

    fun showToast(message: String) {
        uiEventChannel.trySend(UiEvent.Toast(message))
    }

    fun showMessageDialog(title: String, message: String) {
        uiEventChannel.trySend(UiEvent.MessageDialog(title, message))
    }

    fun showLoader(message: String = "") {
        uiEventChannel.trySend(UiEvent.ShowLoader(message))
    }

    fun hideLoader() {
        uiEventChannel.trySend(UiEvent.HideLoader)
    }
}
