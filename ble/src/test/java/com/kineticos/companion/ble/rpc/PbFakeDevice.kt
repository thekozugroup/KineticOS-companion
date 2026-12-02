package com.kineticos.companion.ble.rpc

import com.google.protobuf.ByteString
import com.kineticos.companion.ble.transport.DeviceDescriptor
import com.kineticos.companion.ble.transport.Transport
import com.kineticos.companion.ble.transport.TransportKind
import com.kineticos.companion.ble.transport.TransportState
import com.kineticos.companion.proto.Flipper
import com.kineticos.companion.proto.Flipper.CommandStatus
import com.kineticos.companion.proto.storage.Storage
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import java.io.ByteArrayOutputStream
import com.kineticos.companion.proto.system.System as PbSystem

/**
 * Minimal protobuf-speaking device for JVM tests. Mirrors the firmware behaviours the client
 * depends on (Companion-Protocol.md sections 2 and 5): varint framing, command_id echo, has_next
 * streams, write streams answered once at the end, and ERROR_CONTINUOUS_COMMAND_INTERRUPTED when
 * a different request arrives while a write is open.
 */
class PbFakeDevice(
    /** Virtual delay per client send, so a long write can be interleaved. */
    private val sendDelayMs: Long = 0,
    /** Reply chunk size, to exercise reassembly across "indications". */
    private val replyChunk: Int = 20,
) : Transport {
    override val kind = TransportKind.InMemory
    override val state: StateFlow<TransportState> = MutableStateFlow(TransportState.Connected)
    private val inbox = Channel<ByteArray>(Channel.UNLIMITED)
    override val incoming: Flow<ByteArray> = inbox.receiveAsFlow()
    private val decoder = PbFraming.Decoder()

    val files = mutableMapOf<String, ByteArray>()
    val received = mutableListOf<Flipper.Main>()
    var interruptedWrites = 0
    var silent = false
    var stopSessions = 0

    private var openWrite: Pair<Int, String>? = null
    private var writeBuf = ByteArrayOutputStream()

    override suspend fun connect(device: DeviceDescriptor) = Unit
    override suspend fun disconnect() {
        (state as MutableStateFlow).value = TransportState.Disconnected
    }

    override suspend fun send(bytes: ByteArray) {
        check(state.value == TransportState.Connected) { "Not connected" }
        if (sendDelayMs > 0) delay(sendDelayMs)
        decoder.feed(bytes).forEach { handle(it) }
    }

    fun pushUnsolicited(m: Flipper.Main) = reply(m)

    private fun reply(m: Flipper.Main) {
        val bytes = PbFraming.encode(m)
        for (i in bytes.indices step replyChunk) inbox.trySend(bytes.copyOfRange(i, minOf(i + replyChunk, bytes.size)))
    }

    private fun main(id: Int, status: CommandStatus = CommandStatus.OK, hasNext: Boolean = false) =
        Flipper.Main.newBuilder().setCommandId(id).setCommandStatus(status).setHasNext(hasNext)

    private fun empty(id: Int, status: CommandStatus = CommandStatus.OK) =
        reply(main(id, status).setEmpty(Flipper.Empty.getDefaultInstance()).build())

    private fun handle(m: Flipper.Main) {
        received += m
        val id = m.commandId
        val open = openWrite
        if (open != null && (m.contentCase != Flipper.Main.ContentCase.STORAGE_WRITE_REQUEST || id != open.first)) {
            // rpc_storage.c:36-58 — the firmware aborts the open write.
            interruptedWrites++
            openWrite = null
            empty(open.first, CommandStatus.ERROR_CONTINUOUS_COMMAND_INTERRUPTED)
        }
        if (silent) return
        when (m.contentCase) {
            Flipper.Main.ContentCase.SYSTEM_PING_REQUEST -> reply(
                main(id).setSystemPingResponse(PbSystem.PingResponse.newBuilder().setData(m.systemPingRequest.data)).build(),
            )
            Flipper.Main.ContentCase.SYSTEM_PROTOBUF_VERSION_REQUEST -> reply(
                main(id).setSystemProtobufVersionResponse(PbSystem.ProtobufVersionResponse.newBuilder().setMajor(0).setMinor(25)).build(),
            )
            Flipper.Main.ContentCase.SYSTEM_DEVICE_INFO_REQUEST -> {
                val pairs = listOf("hardware_name" to "Kinetic", "firmware_version" to "1.5.1-kineticos", "protobuf_version_minor" to "25")
                pairs.forEachIndexed { i, (k, v) ->
                    reply(main(id, hasNext = i < pairs.lastIndex)
                        .setSystemDeviceInfoResponse(PbSystem.DeviceInfoResponse.newBuilder().setKey(k).setValue(v)).build())
                }
            }
            Flipper.Main.ContentCase.STORAGE_WRITE_REQUEST -> {
                val w = m.storageWriteRequest
                if (openWrite == null) {
                    openWrite = id to w.path
                    writeBuf = ByteArrayOutputStream()
                    files[w.path] = ByteArray(0) // create-always truncates on the first chunk
                }
                writeBuf.write(w.file.data.toByteArray())
                files[w.path] = writeBuf.toByteArray()
                if (!m.hasNext) {
                    openWrite = null
                    empty(id)
                }
            }
            Flipper.Main.ContentCase.STORAGE_READ_REQUEST -> {
                val data = files[m.storageReadRequest.path]
                if (data == null) return empty(id, CommandStatus.ERROR_STORAGE_NOT_EXIST)
                val chunks = if (data.isEmpty()) listOf(data) else (data.indices step 512).map { data.copyOfRange(it, minOf(it + 512, data.size)) }
                chunks.forEachIndexed { i, c ->
                    reply(main(id, hasNext = i < chunks.lastIndex).setStorageReadResponse(
                        Storage.ReadResponse.newBuilder().setFile(Storage.File.newBuilder().setData(ByteString.copyFrom(c))),
                    ).build())
                }
            }
            Flipper.Main.ContentCase.STORAGE_LIST_REQUEST -> {
                val prefix = m.storageListRequest.path.trimEnd('/') + "/"
                val names = files.keys.filter { it.startsWith(prefix) }.map { it.removePrefix(prefix) }.sorted()
                val pages = names.chunked(8).ifEmpty { listOf(emptyList()) }
                pages.forEachIndexed { i, page ->
                    reply(main(id, hasNext = i < pages.lastIndex).setStorageListResponse(
                        Storage.ListResponse.newBuilder().addAllFile(page.map {
                            Storage.File.newBuilder().setName(it).setSize(files[prefix + it]!!.size).build()
                        }),
                    ).build())
                }
            }
            Flipper.Main.ContentCase.STORAGE_INFO_REQUEST -> reply(
                main(id).setStorageInfoResponse(Storage.InfoResponse.newBuilder().setTotalSpace(32_000_000_000).setFreeSpace(27_000_000_000)).build(),
            )
            Flipper.Main.ContentCase.STORAGE_MKDIR_REQUEST -> empty(id)
            Flipper.Main.ContentCase.STORAGE_DELETE_REQUEST -> {
                files.remove(m.storageDeleteRequest.path)
                empty(id)
            }
            Flipper.Main.ContentCase.STORAGE_MD5SUM_REQUEST -> {
                val data = files[m.storageMd5SumRequest.path] ?: return empty(id, CommandStatus.ERROR_STORAGE_NOT_EXIST)
                val hex = java.security.MessageDigest.getInstance("MD5").digest(data).joinToString("") { "%02x".format(it) }
                reply(main(id).setStorageMd5SumResponse(Storage.Md5sumResponse.newBuilder().setMd5Sum(hex)).build())
            }
            Flipper.Main.ContentCase.PROPERTY_GET_REQUEST -> {
                reply(main(id, hasNext = true).setPropertyGetResponse(
                    com.kineticos.companion.proto.property.Property.GetResponse.newBuilder().setKey("pwrinfo.charge.level").setValue("82"),
                ).build())
                empty(id)
            }
            Flipper.Main.ContentCase.GUI_START_SCREEN_STREAM_REQUEST,
            Flipper.Main.ContentCase.GUI_STOP_SCREEN_STREAM_REQUEST,
            Flipper.Main.ContentCase.GUI_SEND_INPUT_EVENT_REQUEST -> empty(id)
            Flipper.Main.ContentCase.STOP_SESSION -> {
                stopSessions++
                empty(id)
            }
            else -> empty(id, CommandStatus.ERROR_NOT_IMPLEMENTED)
        }
    }
}
