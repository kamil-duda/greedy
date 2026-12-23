package org.kduda.greedy.app.web

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Numbers, sizes and times as people read them. */
object Readable {
	private const val STEP = 1024.0

	/** From here on a size is written in the next unit: 1023.95 KB would be written as 1024.0 KB. */
	private const val NEXT_UNIT = STEP - 0.05
	private val UNITS = listOf("KB", "MB", "GB")
	private val TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

	fun number(value: Long): String = "%,d".format(Locale.ENGLISH, value)

	/** The smallest and largest of [count] values and their average. */
	fun range(
		min: Long,
		max: Long,
		sum: Long,
		count: Long,
	): String = "${number(min)} – ${number(max)}, ${"%,.1f".format(Locale.ENGLISH, sum.toDouble() / count)}"

	fun size(bytes: Long): String {
		if (bytes < STEP) return if (bytes == 1L) "1 byte" else "$bytes bytes"
		var size = bytes / STEP
		var unit = 0
		while (size >= NEXT_UNIT && unit < UNITS.lastIndex) {
			size /= STEP
			unit++
		}
		return "%.1f %s".format(Locale.ENGLISH, size, UNITS[unit])
	}

	fun time(instant: Instant): String = TIME.format(instant.atZone(ZoneId.systemDefault()))
}
