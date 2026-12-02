package com.kineticos.companion.ble.rpc

import com.google.protobuf.ByteString
import com.kineticos.companion.ble.transport.Transport
import com.kineticos.companion.ble.transport.TransportState
import com.kineticos.companion.proto.Flipper
import com.kineticos.companion.proto.Flipper.CommandStatus
import com.kineticos.companion.proto.property.Property
import com.kineticos.companion.proto.screen.Gui
import com.kineticos.companion.proto.storage.Storage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ClosedReceiveChannelException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import com.kineticos.companion.proto.system.System as PbSystem

/** Outcome of one typed RPC call. Every call has an explicit timeout and never throws for device errors. */
sealed interface RpcResult<out T> {
    data class Ok<T>(val value: T) : RpcResult<T>
    /** The device answered with a non-OK `command_status`. */
    data class Failed(val status: CommandStatus) : RpcResult<Nothing>
    data class TimedOut(val afterMs: Long) : RpcResult<Nothing>
    /** A write stream closed early because another call interleaved; the target file holds a partial write. */
    data class Aborted(val bytesSent: Int) : RpcResult<Nothing>
    data class Disconnected(val reason: String) : RpcResult<Nothing>

    fun getOrNull(): T? = (this as? Ok<T>)?.value
}

/** One entry of a storage listing. [md5] is empty unless requested. */
data class StorageEntry(val name: String, val isDirectory: Boolean, val size: Long, val md5: String)

/** A screen frame as sent by the firmware: 1024 bytes in u8g2 tile layout, plus orientation. */
data class GuiFrame(val data: ByteArray, val orientation: Gui.ScreenOrientation) {
    /** Converts to the UI's row-major, MSB-first layout (pixel (x, y) = byte (y/8)*128 + x, bit y&7). */
    fun toScreenFrame(width: Int = 128, height: Int = 64): RpcResponse.ScreenFrame {
        val out = ByteArray(width * height / 8)
        for (y in 0 until height) for (x in 0 until width) {
            val src = (y / 8) * width + x
            if (src < data.size && (data[src].toInt() shr (y and 7)) and 1 == 1) {
                val i = y * width + x
                out[i / 8] = (out[i / 8].toInt() or (1 shl (7 - i % 8))).toByte()
            }
        }
        return RpcResponse.ScreenFrame(width, height, out)
    }

    override fun equals(other: Any?) = other is GuiFrame && other.orientation == orientation && other.data.contentEquals(data)
    override fun hashCode() = 31 * data.contentHashCode() + orientation.hashCode()
}

/**
 * Protobuf RPC client for the KineticOS (Flipper 1.5.1) session.
 *
 * - Framing: varint-length-delimited `PB.Main` both ways ([PbFraming]).
 * - Correlation: a fresh non-zero `command_id` per call; responses with `has_next` are collected
 *   until the last one. Messages with `command_id = 0` go to [unsolicited] (screen frames).
 * - Session: the firmware opens it after BLE pairing; there is no opening message. [handshake]
 *   only reads the protobuf version and device name. `StopSession` is sent from [close] only.
 * - Storage writes: see [storageWrite] and [WriteStreamGate].
 */
class FlipperRpcClient(
    override val transport: Transport,
    private val scope: CoroutineScope,
    private val defaultTimeoutMs: Long = 5_000,
) : RpcClient {
    private val pending = ConcurrentHashMap<Int, Channel<Flipper.Main>>()
    private val nextId = AtomicInteger(0)
    private val decoder = PbFraming.Decoder()
    private val _unsolicited = MutableSharedFlow<Flipper.Main>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val writeGate = WriteStreamGate()

    @Volatile private var closed = false
    @Volatile private var streaming = false
    private var session: HandshakeResult? = null

    /** Messages the device sent with `command_id = 0` (screen frames, decode-error notices). */
    val unsolicited: Flow<Flipper.Main> = _unsolicited.asSharedFlow()

    val screenFrames: Flow<GuiFrame> = unsolicited.mapNotNull { m ->
        if (m.contentCase == Flipper.Main.ContentCase.GUI_SCREEN_FRAME) {
            GuiFrame(m.guiScreenFrame.data.toByteArray(), m.guiScreenFrame.orientation)
        } else null
    }

    private val readerJob: Job = scope.launch(start = CoroutineStart.UNDISPATCHED) {
        transport.incoming.collect { chunk ->
            val messages = try {
                decoder.feed(chunk)
            } catch (e: FramingException) {
                // The firmware treats a decode failure as fatal too; fail everything in flight.
                decoder.reset()
                failAll()
                emptyList()
            }
            messages.forEach(::dispatch)
        }
    }

    private val stateJob: Job = scope.launch(start = CoroutineStart.UNDISPATCHED) {
        transport.state.collect { s -> if (s is TransportState.Disconnected || s is TransportState.Failed) failAll() }
    }

    private fun dispatch(m: Flipper.Main) {
        val ch = if (m.commandId == 0) null else pending[m.commandId]
        if (ch != null) ch.trySend(m) else _unsolicited.tryEmit(m)
    }

    private fun failAll() {
        pending.values.forEach { it.close() }
    }

    /** Next command id: starts at 1 (0 is unsolicited), wraps before Int.MAX_VALUE. */
    internal fun allocateId(): Int = nextId.updateAndGet { if (it >= Int.MAX_VALUE - 1) 1 else it + 1 }

    // ---- Generic exchange ------------------------------------------------------------------

    private suspend fun exchange(
        timeoutMs: Long,
        fill: Flipper.Main.Builder.() -> Unit,
    ): RpcResult<List<Flipper.Main>> {
        if (closed) return RpcResult.Disconnected("client closed")
        val id = allocateId()
        val ch = Channel<Flipper.Main>(Channel.UNLIMITED)
        pending[id] = ch
        return try {
            withTimeoutOrNull(timeoutMs) {
                writeGate.preempt()
                send(Flipper.Main.newBuilder().setCommandId(id).apply(fill).build())
                collectResponses(ch)
            } ?: RpcResult.TimedOut(timeoutMs)
        } catch (e: ClosedReceiveChannelException) {
            RpcResult.Disconnected("link closed")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            RpcResult.Disconnected(e.message ?: e.javaClass.simpleName)
        } finally {
            pending.remove(id)
        }
    }

    private suspend fun collectResponses(ch: Channel<Flipper.Main>): RpcResult<List<Flipper.Main>> {
        val out = mutableListOf<Flipper.Main>()
        while (true) {
            val m = ch.receive()
            if (m.commandStatus != CommandStatus.OK) return RpcResult.Failed(m.commandStatus)
            out += m
            if (!m.hasNext) return RpcResult.Ok(out)
        }
    }

    private suspend fun send(m: Flipper.Main) = transport.send(PbFraming.encode(m))

    private inline fun <A, B> RpcResult<A>.map(f: (A) -> B): RpcResult<B> = when (this) {
        is RpcResult.Ok -> RpcResult.Ok(f(value))
        is RpcResult.Failed -> this
        is RpcResult.TimedOut -> this
        is RpcResult.Aborted -> this
        is RpcResult.Disconnected -> this
    }

    // ---- System ----------------------------------------------------------------------------

    suspend fun ping(data: ByteArray = byteArrayOf(), timeoutMs: Long = defaultTimeoutMs): RpcResult<ByteArray> =
        exchange(timeoutMs) {
            systemPingRequest = PbSystem.PingRequest.newBuilder().setData(ByteString.copyFrom(data)).build()
        }.map { it.last().systemPingResponse.data.toByteArray() }

    /** All device-info pairs; keys use `_` separators (for example `firmware_version`, `hardware_name`). */
    suspend fun getDeviceInfo(timeoutMs: Long = defaultTimeoutMs): RpcResult<Map<String, String>> =
        exchange(timeoutMs) { systemDeviceInfoRequest = PbSystem.DeviceInfoRequest.getDefaultInstance() }
            .map { msgs -> msgs.filter { it.hasSystemDeviceInfoResponse() }.associate { it.systemDeviceInfoResponse.key to it.systemDeviceInfoResponse.value } }

    /** Power pairs such as `charge_level` and `charge_state` (`charging`, `charged`, `discharging`). */
    suspend fun getPowerInfo(timeoutMs: Long = defaultTimeoutMs): RpcResult<Map<String, String>> =
        exchange(timeoutMs) { systemPowerInfoRequest = PbSystem.PowerInfoRequest.getDefaultInstance() }
            .map { msgs -> msgs.filter { it.hasSystemPowerInfoResponse() }.associate { it.systemPowerInfoResponse.key to it.systemPowerInfoResponse.value } }

    suspend fun getProtobufVersion(timeoutMs: Long = defaultTimeoutMs): RpcResult<Pair<Int, Int>> =
        exchange(timeoutMs) { systemProtobufVersionRequest = PbSystem.ProtobufVersionRequest.getDefaultInstance() }
            .map { it.last().systemProtobufVersionResponse.let { r -> r.major to r.minor } }

    suspend fun playAlert(timeoutMs: Long = defaultTimeoutMs): RpcResult<Unit> =
        exchange(timeoutMs) { systemPlayAudiovisualAlertRequest = PbSystem.PlayAudiovisualAlertRequest.getDefaultInstance() }
            .map { }

    // ---- Property --------------------------------------------------------------------------

    /** Dotted key whose first segment is `devinfo`, `pwrinfo` or `pwrdebug`. Returns every matching pair. */
    suspend fun propertyGet(key: String, timeoutMs: Long = defaultTimeoutMs): RpcResult<Map<String, String>> =
        exchange(timeoutMs) { propertyGetRequest = Property.GetRequest.newBuilder().setKey(key).build() }
            .map { msgs -> msgs.filter { it.hasPropertyGetResponse() }.associate { it.propertyGetResponse.key to it.propertyGetResponse.value } }

    // ---- Storage ---------------------------------------------------------------------------

    suspend fun storageList(path: String, includeMd5: Boolean = false, timeoutMs: Long = defaultTimeoutMs): RpcResult<List<StorageEntry>> =
        exchange(timeoutMs) {
            storageListRequest = Storage.ListRequest.newBuilder().setPath(path).setIncludeMd5(includeMd5).build()
        }.map { msgs ->
            msgs.filter { it.hasStorageListResponse() }.flatMap { it.storageListResponse.fileList }.map {
                StorageEntry(it.name, it.type == Storage.File.FileType.DIR, it.size.toLong() and 0xFFFFFFFFL, it.md5Sum)
            }
        }

    /** Total and free bytes of a storage root such as `/ext`. */
    suspend fun storageInfo(path: String, timeoutMs: Long = defaultTimeoutMs): RpcResult<Pair<Long, Long>> =
        exchange(timeoutMs) { storageInfoRequest = Storage.InfoRequest.newBuilder().setPath(path).build() }
            .map { it.last().storageInfoResponse.let { r -> r.totalSpace to r.freeSpace } }

    /** Whole file, from byte 0 (the protocol has no offset). Chunks of up to 512 bytes are concatenated. */
    suspend fun storageRead(path: String, timeoutMs: Long = defaultTimeoutMs): RpcResult<ByteArray> =
        exchange(timeoutMs) { storageReadRequest = Storage.ReadRequest.newBuilder().setPath(path).build() }
            .map { msgs ->
                val out = java.io.ByteArrayOutputStream()
                msgs.filter { it.hasStorageReadResponse() }.forEach { out.write(it.storageReadResponse.file.data.toByteArray()) }
                out.toByteArray()
            }

    suspend fun storageDelete(path: String, recursive: Boolean = false, timeoutMs: Long = defaultTimeoutMs): RpcResult<Unit> =
        exchange(timeoutMs) {
            storageDeleteRequest = Storage.DeleteRequest.newBuilder().setPath(path).setRecursive(recursive).build()
        }.map { }

    suspend fun storageMkdir(path: String, timeoutMs: Long = defaultTimeoutMs): RpcResult<Unit> =
        exchange(timeoutMs) { storageMkdirRequest = Storage.MkdirRequest.newBuilder().setPath(path).build() }.map { }

    suspend fun storageMd5(path: String, timeoutMs: Long = defaultTimeoutMs): RpcResult<String> =
        exchange(timeoutMs) { storageMd5SumRequest = Storage.Md5sumRequest.newBuilder().setPath(path).build() }
            .map { it.last().storageMd5SumResponse.md5Sum }

    suspend fun storageRename(from: String, to: String, timeoutMs: Long = defaultTimeoutMs): RpcResult<Unit> =
        exchange(timeoutMs) {
            storageRenameRequest = Storage.RenameRequest.newBuilder().setOldPath(from).setNewPath(to).build()
        }.map { }

    /**
     * Writes [data] to [path], replacing any existing file (the firmware opens with create-always;
     * there is no append or offset). Sends `storage_write_request` chunks of at most [chunkSize]
     * bytes, all with one `command_id`, `has_next` on all but the last; the device answers once at
     * the end, or early with an error.
     *
     * If any other call starts while this one is streaming, the stream is closed with an empty
     * final chunk and this returns [RpcResult.Aborted]; the file then holds the bytes sent so far.
     */
    suspend fun storageWrite(
        path: String,
        data: ByteArray,
        timeoutMs: Long = defaultTimeoutMs * 6,
        chunkSize: Int = STORAGE_CHUNK_BYTES,
    ): RpcResult<Unit> {
        if (closed) return RpcResult.Disconnected("client closed")
        val id = allocateId()
        val ch = Channel<Flipper.Main>(Channel.UNLIMITED)
        pending[id] = ch
        var began = false
        return try {
            withTimeoutOrNull(timeoutMs) {
                while (!writeGate.tryBegin(id)) writeGate.preempt()
                began = true
                streamWrite(id, ch, path, data, chunkSize)
            } ?: RpcResult.TimedOut(timeoutMs)
        } catch (e: ClosedReceiveChannelException) {
            RpcResult.Disconnected("link closed")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            RpcResult.Disconnected(e.message ?: e.javaClass.simpleName)
        } finally {
            if (began) writeGate.finish(id)
            pending.remove(id)
        }
    }

    private suspend fun streamWrite(
        id: Int,
        ch: Channel<Flipper.Main>,
        path: String,
        data: ByteArray,
        chunkSize: Int,
    ): RpcResult<Unit> {
        val chunks = if (data.isEmpty()) listOf(data) else (data.indices step chunkSize).map { data.copyOfRange(it, minOf(it + chunkSize, data.size)) }
        var sent = 0
        for ((i, chunk) in chunks.withIndex()) {
            // The device answers mid-stream only on a write error.
            ch.tryReceive().getOrNull()?.let { early ->
                return if (early.commandStatus == CommandStatus.OK) RpcResult.Ok(Unit) else RpcResult.Failed(early.commandStatus)
            }
            if (!writeGate.shouldContinue(id)) {
                send(writeMessage(id, path, ByteArray(0), hasNext = false))
                ch.receive() // the device closes the file and answers; status is irrelevant here
                return RpcResult.Aborted(sent)
            }
            send(writeMessage(id, path, chunk, hasNext = i < chunks.lastIndex))
            sent += chunk.size
        }
        val reply = ch.receive()
        return if (reply.commandStatus == CommandStatus.OK) RpcResult.Ok(Unit) else RpcResult.Failed(reply.commandStatus)
    }

    private fun writeMessage(id: Int, path: String, chunk: ByteArray, hasNext: Boolean): Flipper.Main =
        Flipper.Main.newBuilder()
            .setCommandId(id)
            .setHasNext(hasNext)
            .setStorageWriteRequest(
                Storage.WriteRequest.newBuilder().setPath(path)
                    .setFile(Storage.File.newBuilder().setData(ByteString.copyFrom(chunk))),
            ).build()

    // ---- GUI -------------------------------------------------------------------------------

    /** Starts unsolicited screen frames ([screenFrames]). `ERROR_VIRTUAL_DISPLAY_ALREADY_STARTED` if already on. */
    suspend fun startScreenStream(timeoutMs: Long = defaultTimeoutMs): RpcResult<Unit> =
        exchange(timeoutMs) { guiStartScreenStreamRequest = Gui.StartScreenStreamRequest.getDefaultInstance() }
            .map { streaming = true }

    suspend fun stopScreenStream(timeoutMs: Long = defaultTimeoutMs): RpcResult<Unit> =
        exchange(timeoutMs) { guiStopScreenStreamRequest = Gui.StopScreenStreamRequest.getDefaultInstance() }
            .map { streaming = false }

    /** Whether this client started a screen stream that it has not stopped. */
    val isScreenStreaming: Boolean get() = streaming

    suspend fun sendInputEvent(key: Gui.InputKey, type: Gui.InputType, timeoutMs: Long = defaultTimeoutMs): RpcResult<Unit> =
        exchange(timeoutMs) {
            guiSendInputEventRequest = Gui.SendInputEventRequest.newBuilder().setKey(key).setType(type).build()
        }.map { }

    /** A full button press: press, then short or long, then release (the firmware expects all three). */
    suspend fun pressButton(key: Gui.InputKey, long: Boolean, timeoutMs: Long = defaultTimeoutMs): RpcResult<Unit> {
        for (type in listOf(Gui.InputType.PRESS, if (long) Gui.InputType.LONG else Gui.InputType.SHORT, Gui.InputType.RELEASE)) {
            val r = sendInputEvent(key, type, timeoutMs)
            if (r !is RpcResult.Ok) return r
        }
        return RpcResult.Ok(Unit)
    }

    /** One still: starts the stream if needed, waits for the next frame, stops it again if we started it. */
    suspend fun captureFrame(timeoutMs: Long = defaultTimeoutMs): RpcResult<GuiFrame> = coroutineScope {
        val next = async(start = CoroutineStart.UNDISPATCHED) { withTimeoutOrNull(timeoutMs) { screenFrames.first() } }
        val startedHere = !streaming
        if (startedHere) {
            val started = startScreenStream(timeoutMs)
            if (started !is RpcResult.Ok) {
                next.cancel()
                return@coroutineScope started.map { error("unreachable") }
            }
        }
        val frame = next.await()
        if (startedHere) stopScreenStream(timeoutMs)
        frame?.let { RpcResult.Ok(it) } ?: RpcResult.TimedOut(timeoutMs)
    }

    // ---- RpcClient -------------------------------------------------------------------------

    override suspend fun handshake(): HandshakeResult {
        if (transport.state.value != TransportState.Connected) throw RpcException("Transport not connected")
        // A new BLE link means a new firmware session; the client is reusable across reconnects.
        closed = false
        streaming = false
        decoder.reset()
        val (major, minor) = getProtobufVersion().getOrNull() ?: throw RpcException("Protobuf version request failed")
        val info = getDeviceInfo().getOrNull() ?: throw RpcException("Device info request failed")
        return HandshakeResult(major, minor, info["hardware_name"] ?: "KineticOS").also { session = it }
    }

    override suspend fun call(request: RpcRequest): RpcResponse {
        if (session == null) throw RpcException("Handshake required")
        return when (request) {
            RpcRequest.Ping -> ping().toResponse { RpcResponse.Pong }
            RpcRequest.DeviceInfo -> getDeviceInfo().toResponse { RpcResponse.DeviceInfo(it) }
            is RpcRequest.ListDirectory -> storageList(request.path).toResponse { e ->
                RpcResponse.DirectoryListing(request.path, e.map { it.name })
            }
            RpcRequest.PowerInfo -> getPowerInfo().toResponse { m ->
                RpcResponse.PowerInfo(m["charge_level"]?.toIntOrNull() ?: 0, m["charge_state"] == "charging")
            }
            RpcRequest.FirmwareVersion -> getDeviceInfo().toResponse { m ->
                RpcResponse.FirmwareVersion(m["firmware_version"] ?: "unknown")
            }
            is RpcRequest.StorageInfo -> storageInfo(request.path).toResponse { (total, free) ->
                RpcResponse.StorageInfo(request.path, total, free)
            }
            // The device does not echo input; OK status is the acknowledgement.
            is RpcRequest.Input -> pressButton(request.key.toPb(), request.type == InputType.Long).toResponse {
                RpcResponse.InputEcho(request.key, request.type)
            }
            RpcRequest.Ring -> playAlert().toResponse { RpcResponse.Ok }
            RpcRequest.ScreenFrame -> captureFrame().toResponse { it.toScreenFrame() }
            is RpcRequest.ListFiles -> storageList(request.path, includeMd5 = true, timeoutMs = defaultTimeoutMs * 4).toResponse { e ->
                RpcResponse.FileListing(request.path, e.filter { !it.isDirectory }.map { RemoteFile(it.name, it.size, it.md5) })
            }
            is RpcRequest.ReadFile -> storageRead(request.path, defaultTimeoutMs * 6).toResponse { RpcResponse.FileContents(request.path, it) }
            is RpcRequest.Md5 -> storageMd5(request.path).toResponse { RpcResponse.Md5(request.path, it) }
            is RpcRequest.Rename -> storageRename(request.from, request.to).toResponse { RpcResponse.Ok }
            is RpcRequest.Delete -> storageDelete(request.path).toResponse { RpcResponse.Ok }
        }
    }

    /** Sends `StopSession` (the only place it is sent), then drops the link. [handshake] reopens after a reconnect. */
    override suspend fun close() {
        if (closed) return
        if (transport.state.value == TransportState.Connected) {
            if (streaming) stopScreenStream(STOP_TIMEOUT_MS)
            exchange(STOP_TIMEOUT_MS) { stopSession = Flipper.StopSession.getDefaultInstance() }
        }
        closed = true
        session = null
        failAll()
        transport.disconnect()
    }

    private inline fun <T> RpcResult<T>.toResponse(ok: (T) -> RpcResponse): RpcResponse = when (this) {
        is RpcResult.Ok -> ok(value)
        is RpcResult.Failed -> RpcResponse.Error(status.number, status.name)
        is RpcResult.TimedOut -> RpcResponse.Error(-1, "Timed out after $afterMs ms")
        is RpcResult.Aborted -> RpcResponse.Error(-2, "Aborted after $bytesSent bytes")
        is RpcResult.Disconnected -> RpcResponse.Error(-3, "Disconnected: $reason")
    }

    private fun InputKey.toPb(): Gui.InputKey = when (this) {
        InputKey.Up -> Gui.InputKey.UP
        InputKey.Down -> Gui.InputKey.DOWN
        InputKey.Left -> Gui.InputKey.LEFT
        InputKey.Right -> Gui.InputKey.RIGHT
        InputKey.Ok -> Gui.InputKey.OK
        InputKey.Back -> Gui.InputKey.BACK
    }

    companion object {
        /** File data per message (`rpc_storage.c:21`). */
        const val STORAGE_CHUNK_BYTES = 512
        const val STOP_TIMEOUT_MS = 1_000L
    }
}
