package com.kineticos.companion.ble.rpc

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first

/**
 * State machine for the one storage write stream a session may have in flight.
 *
 * The firmware keeps a write open across `storage_write_request` messages that share one
 * `command_id`, and aborts it with `ERROR_CONTINUOUS_COMMAND_INTERRUPTED` if any other storage
 * request arrives mid-stream (Companion-Protocol.md section 5.2). Rather than let an unrelated call
 * break the stream unpredictably, the client preempts: any interleaved call asks the active write to
 * abort, the write closes its stream with a final empty chunk (`has_next = false`, the official
 * app's cancel), and the interleaved call proceeds once the gate is idle again.
 *
 * Transitions:
 * - Idle --tryBegin(id)--> Streaming(id)
 * - Streaming(id) --requestAbort()--> Aborting(id)
 * - Streaming(id) | Aborting(id) --finish(id)--> Idle
 */
class WriteStreamGate {
    sealed interface State {
        data object Idle : State
        data class Streaming(val commandId: Int) : State
        data class Aborting(val commandId: Int) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    /** Starts a write stream. Returns false if another stream is still open. */
    @Synchronized
    fun tryBegin(commandId: Int): Boolean {
        if (_state.value != State.Idle) return false
        _state.value = State.Streaming(commandId)
        return true
    }

    /** True while [commandId] may keep sending chunks; false once an abort was requested. */
    fun shouldContinue(commandId: Int): Boolean = _state.value == State.Streaming(commandId)

    /** Asks the active stream to stop. Returns its command id, or null if idle. */
    @Synchronized
    fun requestAbort(): Int? = when (val s = _state.value) {
        State.Idle -> null
        is State.Streaming -> s.commandId.also { _state.value = State.Aborting(it) }
        is State.Aborting -> s.commandId
    }

    /** The stream for [commandId] is closed (completed, failed or aborted). */
    @Synchronized
    fun finish(commandId: Int) {
        val s = _state.value
        val id = (s as? State.Streaming)?.commandId ?: (s as? State.Aborting)?.commandId
        if (id == commandId) _state.value = State.Idle
    }

    /** Aborts any active stream and suspends until the gate is idle. */
    suspend fun preempt() {
        requestAbort()
        _state.first { it == State.Idle }
    }
}
