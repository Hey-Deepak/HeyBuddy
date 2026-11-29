package com.heybuddy.base

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Runs [block] off the main thread. A [BusinessException] is shown as written; anything else becomes
 * a short "Something went wrong" dialog. With [showLoader] a loader covers the screen until it ends.
 */
fun BaseViewModel.execute(
    showLoader: Boolean = true,
    block: suspend CoroutineScope.() -> Unit
): Job {
    val handler = CoroutineExceptionHandler { _, throwable ->
        hideLoader()
        showError(throwable)
    }
    return viewModelScope.launch(Dispatchers.IO + handler) {
        if (showLoader) showLoader()
        block()
        if (showLoader) hideLoader()
    }
}

/** Same as [execute], but the result and any error land in [task] instead of a dialog. */
fun <T> BaseViewModel.execute(
    task: Task<T>,
    block: suspend CoroutineScope.() -> T
): Job {
    val handler = CoroutineExceptionHandler { _, throwable ->
        task.value = TaskState.Error(readableMessage(throwable))
    }
    return viewModelScope.launch(Dispatchers.IO + handler) {
        task.value = TaskState.Loading
        task.update(block())
    }
}

private fun BaseViewModel.showError(throwable: Throwable) {
    if (throwable is BusinessException && throwable.level == BusinessException.Level.LOW) {
        showToast(readableMessage(throwable))
    } else {
        showMessageDialog(title = "Something went wrong", message = readableMessage(throwable))
    }
}

fun readableMessage(throwable: Throwable): String {
    return when (throwable) {
        is BusinessException -> throwable.message.orEmpty()
        else -> throwable.message?.takeIf { it.isNotBlank() } ?: throwable::class.simpleName.orEmpty()
    }
}
