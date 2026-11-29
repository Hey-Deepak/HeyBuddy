package com.heybuddy.shared.api

import kotlinx.serialization.Serializable

object ApiRoutes {
    const val HELLO = "/hello"
    const val PAIR = "/pair"
    const val MAC = "/mac"
    const val TERMINALS = "/terminals"
    const val UNPAIR = "/unpair"

    fun ticket(terminalId: String) = "/terminal/ticket/$terminalId"

    fun terminal(terminalId: String) = "/terminal/$terminalId"
}

// Close reasons of the terminal socket. The phone's terminal.html matches these strings too.
object TerminalCloseReasons {
    const val FORBIDDEN = "forbidden"
    const val UNKNOWN_TERMINAL = "unknown terminal"
    const val TERMINAL_ENDED = "terminal ended"
    const val PHONE_REMOVED = "phone removed"
}

object ApiErrors {
    const val WRONG_CODE = "wrong_code"
    const val CODE_EXPIRED = "code_expired"

    // 5 wrong tries: the code stays dead until the user clicks New code on the Mac.
    const val TOO_MANY_TRIES = "too_many_tries"
    const val UNKNOWN_DEVICE = "unknown_device"
}

/** [proof] is set only when the request named a known device and a nonce; see MacProof. */
@Serializable
data class Hello(
    val app: String,
    val protocol: Int,
    val proof: String? = null
)

@Serializable
enum class DevicePlatform { Android, Ios, Mac, Linux, Windows }

@Serializable
data class PairRequest(
    val code: String,
    val deviceName: String,
    val platform: DevicePlatform
)

@Serializable
data class PairResponse(
    val deviceId: String,
    val deviceKey: String,
    val macName: String
)

@Serializable
data class ApiError(
    val error: String,
    val attemptsLeft: Int? = null
)

@Serializable
data class MacInfo(
    val macName: String,
    val deviceName: String
)

@Serializable
data class TerminalSession(
    val id: String,
    val folder: String,
    val command: String,
    val startedAtEpochMs: Long,
    val attachedClients: Int
)

@Serializable
data class TicketResponse(
    val ticket: String
)
