package com.heybuddy.server.terminal

import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.websocket.CloseReason
import io.ktor.websocket.close
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/** Open terminal sockets per phone, so removing a phone also ends what it has open. */
class LiveTerminals {

    private val byDevice = ConcurrentHashMap<String, MutableSet<DefaultWebSocketServerSession>>()

    private val devicesState = MutableStateFlow<Set<String>>(emptySet())

    /** Phones with a terminal open now. A socket sends no keyed calls, so last-seen alone would call them gone. */
    val devices: StateFlow<Set<String>> = devicesState.asStateFlow()

    fun add(deviceId: String, socket: DefaultWebSocketServerSession) {
        byDevice.computeIfAbsent(deviceId) { ConcurrentHashMap.newKeySet() }.add(socket)
        publish()
    }

    fun remove(deviceId: String, socket: DefaultWebSocketServerSession) {
        byDevice[deviceId]?.remove(socket)
        publish()
    }

    fun closeAll(deviceId: String) {
        byDevice.remove(deviceId)?.forEach { socket ->
            socket.launch { socket.close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, REASON_PHONE_REMOVED)) }
        }
        publish()
    }

    private fun publish() {
        devicesState.value = byDevice.filterValues { it.isNotEmpty() }.keys.toSet()
    }
}
