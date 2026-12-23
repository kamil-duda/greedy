package org.kduda.greedy.app.web

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Numbers, sizes and times as people read them, in the language of the request. */
object Readable {
	private const val STEP = 1024.0

	/** From here on a size is written in the next unit: 1023.95 KB would be written as 1024.0 KB. */
	private const val NEXT_UNIT = STEP - 0.05
	private val UNITS = listOf("KB", "MB", "GB")
	private val TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

	fun number(value: Long): String = "%,d".format(locale(), value)

	fun decimal(value: Double): String = "%,.1f".format(locale(), value)

	/** The smallest and largest of [count] values and their average. */
	fun range(
		min: Long,
		max: Long,
		sum: Long,
		count: Long,
	): String {
		val separator = if (Language.current() == Language.POLISH) "; " else ", "
		return "${number(min)} – ${number(max)}$separator${decimal(sum.toDouble() / count)}"
	}

	fun size(bytes: Long): String {
		if (bytes < STEP) return "$bytes B"
		var size = bytes / STEP
		var unit = 0
		while (size >= NEXT_UNIT && unit < UNITS.lastIndex) {
			size /= STEP
			unit++
		}
		return "${DecimalFormat("0.#", DecimalFormatSymbols.getInstance(locale())).format(size)} ${UNITS[unit]}"
	}

	fun time(instant: Instant): String = TIME.format(instant.atZone(ZoneId.systemDefault()))

	private fun locale() = Language.current().locale
}
