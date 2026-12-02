package com.kineticos.companion.ble.rpc

import com.kineticos.companion.proto.Flipper
import java.io.ByteArrayOutputStream

/**
 * Wire framing for the KineticOS RPC session: each `PB.Main` is prefixed by its length as a
 * base-128 varint, in both directions. Nothing else is on the wire (no magic, no checksum).
 * See KineticOS documentation/Companion-Protocol.md section 2.1.
 *
 * BLE write and indication boundaries do not align with message boundaries, so decoding is
 * incremental: feed whatever arrived and collect any messages it completed.
 */
object PbFraming {
    /** Largest length we accept. The firmware's session buffer is 1024 bytes; frames carry at most ~1.1 KB. */
    const val MAX_FRAME_BYTES = 64 * 1024

    fun encodeVarint(value: Int): ByteArray {
        require(value >= 0) { "negative length" }
        val out = ByteArrayOutputStream(5)
        var v = value
        while (v and 0x7F.inv() != 0) {
            out.write((v and 0x7F) or 0x80)
            v = v ushr 7
        }
        out.write(v)
        return out.toByteArray()
    }

    /** Encodes one message as `varint(len) || bytes`. */
    fun encode(message: Flipper.Main): ByteArray {
        val body = message.toByteArray()
        return encodeVarint(body.size) + body
    }

    /** Incremental decoder. Not thread-safe; feed it from a single collector. */
    class Decoder {
        private var buffer = ByteArray(0)

        /** Bytes received but not yet part of a complete message. */
        val pendingBytes: Int get() = buffer.size

        /**
         * Appends [chunk] and returns every message it completed, in order.
         * @throws FramingException on a malformed varint or an oversized length.
         */
        fun feed(chunk: ByteArray): List<Flipper.Main> {
            buffer += chunk
            val out = mutableListOf<Flipper.Main>()
            var pos = 0
            while (true) {
                val header = readVarint(buffer, pos) ?: break
                val (length, headerSize) = header
                if (length > MAX_FRAME_BYTES) throw FramingException("Frame length $length exceeds $MAX_FRAME_BYTES")
                val start = pos + headerSize
                if (buffer.size - start < length) break
                val body = buffer.copyOfRange(start, start + length)
                out += try {
                    Flipper.Main.parseFrom(body)
                } catch (e: Exception) {
                    throw FramingException("Undecodable PB.Main (${e.message})")
                }
                pos = start + length
            }
            if (pos > 0) buffer = buffer.copyOfRange(pos, buffer.size)
            return out
        }

        fun reset() {
            buffer = ByteArray(0)
        }
    }

    /** Returns (value, bytes consumed), or null if [bytes] ends mid-varint. */
    internal fun readVarint(bytes: ByteArray, offset: Int): Pair<Int, Int>? {
        var result = 0L
        var shift = 0
        var i = offset
        while (i < bytes.size) {
            val b = bytes[i].toInt() and 0xFF
            result = result or ((b and 0x7F).toLong() shl shift)
            i++
            if (b and 0x80 == 0) {
                if (result > Int.MAX_VALUE) throw FramingException("Varint overflow")
                return result.toInt() to (i - offset)
            }
            shift += 7
            if (shift >= 35) throw FramingException("Varint longer than 5 bytes")
        }
        return null
    }
}

class FramingException(message: String) : Exception(message)
