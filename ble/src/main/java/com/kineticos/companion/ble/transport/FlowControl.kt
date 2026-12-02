package com.kineticos.companion.ble.transport

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Client side of the serial service's flow control (Companion-Protocol.md section 1.3).
 *
 * The firmware publishes how many bytes it can accept as a big-endian u32 on the flow-control
 * characteristic, on session open and again only after the client has drained the budget to zero
 * and the RPC thread has emptied its buffer. So the client must spend the remaining window exactly
 * (splitting writes when needed) and must not wait while any window remains, or it deadlocks.
 *
 * Pure logic, no Android types, so it is unit-tested on the JVM.
 */
class FlowControlWindow(initial: Int = 0) {
    private val _remaining = MutableStateFlow(initial)
    val remaining: StateFlow<Int> = _remaining.asStateFlow()
    private val lock = Mutex()

    /** A notification or read of the flow-control characteristic: replaces the budget. */
    fun onWindowValue(value: ByteArray) {
        _remaining.value = parseWindow(value)
    }

    fun setWindow(bytes: Int) {
        _remaining.value = bytes.coerceAtLeast(0)
    }

    /**
     * Reserves up to [want] bytes. Returns at once with min(want, remaining) when any window is
     * left; suspends only while the window is zero.
     */
    suspend fun acquire(want: Int): Int {
        require(want > 0)
        while (true) {
            _remaining.first { it > 0 }
            lock.withLock {
                val left = _remaining.value
                if (left > 0) {
                    val granted = minOf(want, left)
                    _remaining.value = left - granted
                    return granted
                }
            }
        }
    }

    companion object {
        /** Big-endian u32 (`serial_service.c:177-193`). Values above Int.MAX_VALUE are clamped. */
        fun parseWindow(value: ByteArray): Int {
            require(value.size >= 4) { "flow-control value must be 4 bytes, got ${value.size}" }
            val v = ((value[0].toLong() and 0xFF) shl 24) or ((value[1].toLong() and 0xFF) shl 16) or
                ((value[2].toLong() and 0xFF) shl 8) or (value[3].toLong() and 0xFF)
            return v.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        }
    }
}

/**
 * Splits outgoing bytes into GATT writes no larger than [maxWrite] and no larger than the current
 * flow-control window. [writeChunk] performs one acknowledged write.
 */
class FlowControlledWriter(
    private val window: FlowControlWindow,
    private val maxWrite: () -> Int,
    private val writeChunk: suspend (ByteArray) -> Unit,
) {
    private val serial = Mutex()

    /** Sends all of [bytes] in order. Concurrent callers are serialised so frames never interleave. */
    suspend fun write(bytes: ByteArray) = serial.withLock {
        var offset = 0
        while (offset < bytes.size) {
            val want = minOf(bytes.size - offset, maxWrite().coerceAtLeast(1))
            val granted = window.acquire(want)
            writeChunk(bytes.copyOfRange(offset, offset + granted))
            offset += granted
        }
    }
}
