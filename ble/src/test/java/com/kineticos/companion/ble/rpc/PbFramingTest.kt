package com.kineticos.companion.ble.rpc

import com.google.protobuf.ByteString
import com.kineticos.companion.proto.Flipper
import com.kineticos.companion.proto.Flipper.CommandStatus
import com.kineticos.companion.proto.screen.Gui
import com.kineticos.companion.proto.storage.Storage
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.kineticos.companion.proto.system.System as PbSystem

class PbFramingTest {

    private fun hex(s: String): ByteArray = s.split(" ").filter { it.isNotEmpty() }.map { it.toInt(16).toByte() }.toByteArray()

    @Test
    fun varintGoldenVectors() {
        val vectors = mapOf(
            0 to "00",
            1 to "01",
            127 to "7F",
            128 to "80 01",
            300 to "AC 02",
            1024 to "80 08",
            16_384 to "80 80 01",
            Int.MAX_VALUE to "FF FF FF FF 07",
        )
        for ((value, bytes) in vectors) {
            assertArrayEquals("encode $value", hex(bytes), PbFraming.encodeVarint(value))
            assertEquals("decode $bytes", value to hex(bytes).size, PbFraming.readVarint(hex(bytes), 0))
        }
    }

    @Test
    fun truncatedVarintNeedsMoreBytes() {
        assertEquals(null, PbFraming.readVarint(hex("80"), 0))
    }

    @Test(expected = FramingException::class)
    fun overlongVarintIsRejected() {
        PbFraming.readVarint(hex("80 80 80 80 80 01"), 0)
    }

    /** Main{command_id=1, system_ping_request{}}: 08 01 | 2A 00, length 4. */
    @Test
    fun pingRequestGolden() {
        val m = Flipper.Main.newBuilder().setCommandId(1)
            .setSystemPingRequest(PbSystem.PingRequest.getDefaultInstance()).build()
        assertArrayEquals(hex("04 08 01 2A 00"), PbFraming.encode(m))
    }

    /** Main{command_id=7, storage_list_request{path="/ext"}}: tag 7 -> 3A. */
    @Test
    fun storageListRequestGolden() {
        val m = Flipper.Main.newBuilder().setCommandId(7)
            .setStorageListRequest(Storage.ListRequest.newBuilder().setPath("/ext")).build()
        assertArrayEquals(hex("0A 08 07 3A 06 0A 04 2F 65 78 74"), PbFraming.encode(m))
    }

    /** Storage write chunk with has_next: 08 05 | 18 01 | 5A (tag 11) {0A 02 "/a" 12 04 {22 02 "hi"}}. */
    @Test
    fun storageWriteChunkGolden() {
        val m = Flipper.Main.newBuilder().setCommandId(5).setHasNext(true)
            .setStorageWriteRequest(
                Storage.WriteRequest.newBuilder().setPath("/a")
                    .setFile(Storage.File.newBuilder().setData(ByteString.copyFromUtf8("hi"))),
            ).build()
        assertArrayEquals(hex("10 08 05 18 01 5A 0A 0A 02 2F 61 12 04 22 02 68 69"), PbFraming.encode(m))
    }

    /** Device-info response part: tag 33 is a two-byte key 8A 02. */
    @Test
    fun deviceInfoResponseGoldenDecodes() {
        val frame = hex("12 08 03 18 01 8A 02 0B 0A 04 6E 61 6D 65 12 03 61 62 63")
        val decoded = PbFraming.Decoder().feed(frame).single()
        assertEquals(3, decoded.commandId)
        assertTrue(decoded.hasNext)
        assertEquals("name", decoded.systemDeviceInfoResponse.key)
        assertEquals("abc", decoded.systemDeviceInfoResponse.value)
    }

    /** Error reply: Main{command_id=9, command_status=ERROR_STORAGE_NOT_EXIST(7), empty{}}. */
    @Test
    fun errorStatusGoldenDecodes() {
        val decoded = PbFraming.Decoder().feed(hex("06 08 09 10 07 22 00")).single()
        assertEquals(9, decoded.commandId)
        assertEquals(CommandStatus.ERROR_STORAGE_NOT_EXIST, decoded.commandStatus)
        assertEquals(Flipper.Main.ContentCase.EMPTY, decoded.contentCase)
    }

    @Test
    fun roundTripSurvivesArbitrarySplitsAndBatching() {
        val messages = listOf(
            Flipper.Main.newBuilder().setCommandId(1).setSystemPingRequest(
                PbSystem.PingRequest.newBuilder().setData(ByteString.copyFrom(ByteArray(300) { it.toByte() })),
            ).build(),
            Flipper.Main.newBuilder().setGuiScreenFrame(
                Gui.ScreenFrame.newBuilder().setData(ByteString.copyFrom(ByteArray(1024) { (it * 7).toByte() }))
                    .setOrientation(Gui.ScreenOrientation.VERTICAL),
            ).build(),
            Flipper.Main.newBuilder().setCommandId(2).setCommandStatus(CommandStatus.ERROR_BUSY)
                .setEmpty(Flipper.Empty.getDefaultInstance()).build(),
        )
        val stream = messages.map(PbFraming::encode).reduce { a, b -> a + b }
        for (split in listOf(1, 2, 3, 20, 243, 411, stream.size)) {
            val d = PbFraming.Decoder()
            val out = (stream.indices step split).flatMap { d.feed(stream.copyOfRange(it, minOf(it + split, stream.size))) }
            assertEquals("split $split", messages, out)
            assertEquals(0, d.pendingBytes)
        }
    }

    @Test(expected = FramingException::class)
    fun oversizedLengthIsRejected() {
        PbFraming.Decoder().feed(PbFraming.encodeVarint(PbFraming.MAX_FRAME_BYTES + 1))
    }

    @Test
    fun guiFrameConvertsFromTileLayout() {
        val data = ByteArray(1024)
        data[0] = 0x01 // (0,0)
        data[5] = 0x80.toByte() // (5,7)
        data[128 + 127] = 0x01 // (127,8)
        val f = GuiFrame(data, Gui.ScreenOrientation.HORIZONTAL).toScreenFrame()
        assertTrue(f.pixel(0, 0))
        assertTrue(f.pixel(5, 7))
        assertTrue(f.pixel(127, 8))
        var on = 0
        for (y in 0 until 64) for (x in 0 until 128) if (f.pixel(x, y)) on++
        assertEquals(3, on)
    }
}
