package com.kineticos.companion.ui.model

import java.security.MessageDigest
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Decimal units, matching how microSD cards are sold. */
fun formatBytes(bytes: Long): String = when {
    bytes >= 1_000_000_000 -> String.format(Locale.US, "%.1f GB", bytes / 1e9)
    bytes >= 1_000_000 -> String.format(Locale.US, "%.1f MB", bytes / 1e6)
    bytes >= 1_000 -> String.format(Locale.US, "%.1f KB", bytes / 1e3)
    else -> "$bytes B"
}

fun formatLastConnected(at: ZonedDateTime, now: ZonedDateTime): String {
    val time = at.format(DateTimeFormatter.ofPattern("HH:mm", Locale.US))
    val days = java.time.temporal.ChronoUnit.DAYS.between(at.toLocalDate(), now.toLocalDate())
    return when (days) {
        0L -> "Today $time"
        1L -> "Yesterday $time"
        else -> at.format(DateTimeFormatter.ofPattern("d MMM HH:mm", Locale.US))
    }
}

/** Signal as four bars and a word. Not a distance: walls and bodies change RSSI a lot. */
data class Signal(val bars: Int, val word: String)

fun signalFor(rssiDbm: Int?): Signal = when {
    rssiDbm == null -> Signal(0, "No signal")
    rssiDbm >= -55 -> Signal(4, "Here")
    rssiDbm >= -70 -> Signal(3, "Near")
    rssiDbm >= -85 -> Signal(2, "Far")
    else -> Signal(1, "Far")
}

/** Phone-side md5 used to check a transfer against the device's own md5sum reply. */
fun md5Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("MD5").digest(bytes).joinToString("") { "%02x".format(it) }
