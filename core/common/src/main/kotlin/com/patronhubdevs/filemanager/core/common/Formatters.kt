package com.patronhubdevs.filemanager.core.common

import java.text.DateFormat
import java.util.Date
import java.util.Locale

object Formatters {
    private val units = arrayOf("B", "KB", "MB", "GB", "TB")

    fun size(bytes: Long): String {
        if (bytes < 0) return "—"
        if (bytes < 1024) return "$bytes B"
        var value = bytes.toDouble()
        var idx = 0
        while (value >= 1024 && idx < units.lastIndex) {
            value /= 1024
            idx++
        }
        return String.format(Locale.getDefault(), "%.1f %s", value, units[idx])
    }

    fun date(epochMillis: Long): String =
        if (epochMillis <= 0) "—"
        else DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(epochMillis))
}
