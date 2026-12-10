package com.focusblock.app

/**
 * Pure-Kotlin persistence codec for [BlockWindow] lists. One window per line:
 * id|label|daysCsv|startMinutes|endMinutes. Labels are sanitised so they can
 * never break the framing.
 */
object WindowCodec {

    fun encode(windows: List<BlockWindow>): String =
        windows.joinToString("\n") { w ->
            listOf(
                w.id.ifEmpty { "w" },
                w.label.replace('|', ' ').replace('\n', ' '),
                w.days.sorted().joinToString(","),
                w.startMinutes.toString(),
                w.endMinutes.toString()
            ).joinToString("|")
        }

    fun decode(raw: String): List<BlockWindow> =
        raw.split("\n").mapNotNull { line ->
            val p = line.split("|")
            if (p.size < 5) return@mapNotNull null
            val days = p[2].split(",").mapNotNull { it.toIntOrNull() }.toSet()
            val start = p[3].toIntOrNull() ?: return@mapNotNull null
            val end = p[4].toIntOrNull() ?: return@mapNotNull null
            BlockWindow(id = p[0], label = p[1], days = days, startMinutes = start, endMinutes = end)
        }
}
