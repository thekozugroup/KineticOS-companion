package com.kineticos.companion.ble.fake

import com.kineticos.companion.ble.rpc.RemoteFile
import java.security.MessageDigest

/**
 * In-memory microSD for previews and tests. File contents are small Flipper-File-Format-like
 * text so that md5 checks over a "transfer" are real checks over real bytes.
 */
class FakeFileSystem(seed: Map<String, List<String>> = DEFAULT_SEED) {
    private val dirs: MutableMap<String, MutableMap<String, ByteArray>> =
        seed.mapValuesTo(linkedMapOf()) { (dir, names) ->
            names.associateWithTo(linkedMapOf()) { name -> contentFor(dir, name) }
        }

    fun list(path: String): List<RemoteFile>? =
        dirs[path]?.map { (name, bytes) -> RemoteFile(name, bytes.size.toLong(), md5Hex(bytes)) }

    fun read(path: String): ByteArray? {
        val (dir, name) = split(path) ?: return null
        return dirs[dir]?.get(name)
    }

    fun rename(from: String, to: String): Boolean {
        val (dir, name) = split(from) ?: return false
        val (toDir, toName) = split(to) ?: return false
        if (dir != toDir) return false
        val files = dirs[dir] ?: return false
        if (toName in files) return false
        val bytes = files.remove(name) ?: return false
        files[toName] = bytes
        return true
    }

    fun delete(path: String): Boolean {
        val (dir, name) = split(path) ?: return false
        return dirs[dir]?.remove(name) != null
    }

    private fun split(path: String): Pair<String, String>? {
        val i = path.lastIndexOf('/')
        if (i <= 0 || i == path.lastIndex) return null
        return path.substring(0, i) to path.substring(i + 1)
    }

    companion object {
        val DEFAULT_SEED: Map<String, List<String>> = linkedMapOf(
            "/ext/nfc" to listOf("Office badge.nfc", "Gym locker.nfc", "Transit card.nfc"),
            "/ext/lfrfid" to listOf("Garage fob.rfid", "Parking gate.rfid"),
            "/ext/infrared" to listOf("Living room TV.ir", "Air conditioner.ir", "Soundbar.ir", "Projector.ir"),
            "/ext/subghz" to listOf("Garage door.sub", "Weather station.sub"),
            "/ext/ibutton" to listOf("Intercom key.ibtn"),
            "/ext/apps" to listOf("Snake.fap", "GPIO tools.fap", "Clock.fap"),
            "/ext/badusb" to listOf("Open notes.txt", "Demo.txt"),
        )

        fun md5Hex(bytes: ByteArray): String =
            MessageDigest.getInstance("MD5").digest(bytes).joinToString("") { "%02x".format(it) }

        private fun contentFor(dir: String, name: String): ByteArray {
            val type = dir.substringAfterLast('/')
            val body = buildString {
                appendLine("Filetype: Fake $type file")
                appendLine("Version: 1")
                appendLine("# $name")
                // Vary size by name so the list shows different sizes.
                repeat(name.length * 3) { appendLine("Data: %08x".format((name.hashCode() + it) * 2654435761L.toInt())) }
            }
            return body.encodeToByteArray()
        }
    }
}
