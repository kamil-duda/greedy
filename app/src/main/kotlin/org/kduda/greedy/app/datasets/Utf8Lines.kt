package org.kduda.greedy.app.datasets

import java.io.FilterInputStream
import java.io.InputStream

/**
 * Passes the bytes of [input] through unchanged and throws [UploadRejected] at the first one that is not part of
 * well-formed UTF-8 ([NotUtf8]: no overlong forms, surrogates or code points above U+10FFFF) or is NUL
 * ([NulCharacter]). `\n`, `\r\n` and a lone `\r` each end a line, as in FastCSV.
 */
class Utf8Lines(
	input: InputStream,
) : FilterInputStream(input) {
	private var line = 1L
	private var afterCarriageReturn = false

	/** Continuation bytes the current sequence still needs, and the values its next byte may have. */
	private var missing = 0
	private var next = CONTINUATION

	override fun read(): Int {
		val byte = super.read()
		if (byte < 0) end() else check(byte)
		return byte
	}

	override fun read(
		buffer: ByteArray,
		offset: Int,
		length: Int,
	): Int {
		val count = super.read(buffer, offset, length)
		if (count < 0) end()
		for (i in offset until offset + count) check(buffer[i].toInt() and BYTE)
		return count
	}

	/** Reads what it skips, so that no byte goes unchecked. */
	override fun skip(count: Long): Long {
		var skipped = 0L
		while (skipped < count && read() >= 0) skipped++
		return skipped
	}

	override fun markSupported() = false

	private fun end() {
		if (missing > 0) throw UploadRejected(NotUtf8(line))
	}

	private fun check(byte: Int) {
		when {
			missing > 0 -> continueSequence(byte)
			byte <= ASCII_MAX -> ascii(byte)
			else -> startSequence(byte)
		}
	}

	private fun ascii(byte: Int) {
		if (byte == 0) throw UploadRejected(NulCharacter(line))
		if (byte == CR || (byte == LF && !afterCarriageReturn)) line++
		afterCarriageReturn = byte == CR
	}

	/** Table 3-7 of the Unicode Standard, "Well-Formed UTF-8 Byte Sequences". */
	@Suppress("MagicNumber")
	private fun startSequence(byte: Int) {
		afterCarriageReturn = false
		missing =
			when (byte) {
				in TWO_BYTES -> 1
				in THREE_BYTES -> 2
				in FOUR_BYTES -> 3
				else -> throw UploadRejected(NotUtf8(line))
			}
		next =
			when (byte) {
				0xE0 -> 0xA0..0xBF

				// below: an overlong form
				0xED -> 0x80..0x9F

				// above: a surrogate
				0xF0 -> 0x90..0xBF

				// below: an overlong form
				0xF4 -> 0x80..0x8F

				// above: beyond U+10FFFF
				else -> CONTINUATION
			}
	}

	private fun continueSequence(byte: Int) {
		if (byte !in next) throw UploadRejected(NotUtf8(line))
		missing--
		next = CONTINUATION
	}

	private companion object {
		const val BYTE = 0xFF
		const val ASCII_MAX = 0x7F
		const val CR = '\r'.code
		const val LF = '\n'.code
		val CONTINUATION = 0x80..0xBF
		val TWO_BYTES = 0xC2..0xDF
		val THREE_BYTES = 0xE0..0xEF
		val FOUR_BYTES = 0xF0..0xF4
	}
}
