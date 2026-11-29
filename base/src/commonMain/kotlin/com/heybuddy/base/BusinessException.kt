package com.heybuddy.base

/** An error the user should read as is: [execute] shows its message, never a stack trace. */
class BusinessException(
    message: String,
    val level: Level = Level.MEDIUM
) : Exception(message) {

    // LOW = toast, MEDIUM = dialog.
    enum class Level { LOW, MEDIUM }
}

fun failure(message: String, level: BusinessException.Level = BusinessException.Level.MEDIUM): Nothing {
    throw BusinessException(message, level)
}
