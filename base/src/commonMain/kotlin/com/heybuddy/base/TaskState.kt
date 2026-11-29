package com.heybuddy.base

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf

sealed class TaskState<out T> {
    data object New : TaskState<Nothing>()
    data object Loading : TaskState<Nothing>()
    data class Data<T>(val data: T) : TaskState<T>()
    data class Error(val message: String) : TaskState<Nothing>()
}

typealias Task<T> = MutableState<TaskState<T>>

fun <T> taskStateOf(): Task<T> = mutableStateOf(TaskState.New)

fun <T> Task<T>.update(data: T) {
    value = TaskState.Data(data)
}

fun <T> Task<T>.dataOrNull(): T? = (value as? TaskState.Data<T>)?.data

fun <T> Task<T>.isLoading() = value is TaskState.Loading
