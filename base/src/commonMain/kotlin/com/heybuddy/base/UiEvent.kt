package com.heybuddy.base

sealed class UiEvent {
    class Toast(val message: String) : UiEvent()
    class MessageDialog(val title: String, val message: String) : UiEvent()
    class ShowLoader(val message: String) : UiEvent()
    data object HideLoader : UiEvent()
}
