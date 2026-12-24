package io.github.ald3b4r4n.argos.core

import java.util.Locale

object Formatters {
    private val PT_BR = Locale.forLanguageTag("pt-BR")

    fun bytes(size: Long): String {
        val b = size.coerceAtLeast(0L)
        return when {
            b < 1024L -> "$b B"
            b < 1024L * 1024L -> String.format(PT_BR, "%.1f KB", b / 1024.0)
            b < 1024L * 1024L * 1024L -> String.format(PT_BR, "%.1f MB", b / (1024.0 * 1024.0))
            else -> String.format(PT_BR, "%.2f GB", b / (1024.0 * 1024.0 * 1024.0))
        }
    }

    fun duration(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val hours = totalSec / 3600L
        val minutes = (totalSec % 3600L) / 60L
        val seconds = totalSec % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun timerFull(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val hours = totalSec / 3600L
        val minutes = (totalSec % 3600L) / 60L
        val seconds = totalSec % 60L
        return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
    }

    fun bitrate(bps: Int): String = String.format(PT_BR, "%.1f Mbps", bps / 1_000_000.0)
}
