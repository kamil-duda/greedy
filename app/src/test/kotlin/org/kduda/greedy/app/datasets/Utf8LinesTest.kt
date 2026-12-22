package org.kduda.greedy.app.datasets

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class Utf8LinesTest {
	@ParameterizedTest
	@ValueSource(strings = ["C3 28", "C0 AF", "ED A0 80", "F4 90 80 80", "E2 82", "80", "F8 88 80 80 80", "FF"])
	fun `malformed UTF-8 on line 3 is rejected with that line`(sequence: String) {
		val bytes = "a,b\n1,2\r\n3,".toByteArray() + hex(sequence)

		problemOf(bytes) shouldBe NotUtf8(3)
		problemOf(bytes, oneByteAtATime = true) shouldBe NotUtf8(3)
	}

	@Test
	fun `a sequence cut off by a line break is rejected on the line it started`() {
		problemOf("a\nx".toByteArray() + hex("E2 82") + "\ny".toByteArray()) shouldBe NotUtf8(2)
	}

	@Test
	fun `a NUL byte is rejected with its line`() {
		problemOf("a,b\n1,".toByteArray() + byteArrayOf(0) + ",2\n".toByteArray()) shouldBe NulCharacter(2)
	}

	@Test
	fun `a lone CR and a CRLF each end one line`() {
		problemOf("a\rb\r\nc\n\rd".toByteArray() + byteArrayOf(0)) shouldBe NulCharacter(5)
	}

	@Test
	fun `valid input passes byte for byte`() {
		val text = "a,b\r\nżółw,\"say \"\"hi\"\"\"\n€,𝄞\rend"
		val bytes = "\uFEFF$text".toByteArray()

		read(bytes) shouldBe bytes
		read(bytes, oneByteAtATime = true) shouldBe bytes
	}

	@Test
	fun `the first and last characters of every sequence length pass`() {
		val edges = listOf(0x80, 0x7FF, 0x800, 0xD7FF, 0xE000, 0xFFFF, 0x10000, 0x10FFFF)
		val bytes = edges.joinToString("") { Character.toString(it) }.toByteArray()

		read(bytes) shouldBe bytes
	}

	@Test
	fun `skipped bytes are checked too, and the stream cannot be rewound`() {
		val lines = Utf8Lines(ByteArrayInputStream("a\n".toByteArray() + byteArrayOf(0)))

		lines.markSupported() shouldBe false
		shouldThrow<UploadRejected> { lines.skip(3) }.problem shouldBe NulCharacter(2)
	}

	private fun problemOf(
		bytes: ByteArray,
		oneByteAtATime: Boolean = false,
	): UploadProblem = shouldThrow<UploadRejected> { read(bytes, oneByteAtATime) }.problem

	private fun read(
		bytes: ByteArray,
		oneByteAtATime: Boolean = false,
	): ByteArray {
		val lines = Utf8Lines(ByteArrayInputStream(bytes))
		if (!oneByteAtATime) return lines.readAllBytes()
		val out = ByteArrayOutputStream()
		while (true) {
			val b = lines.read()
			if (b < 0) return out.toByteArray()
			out.write(b)
		}
	}

	private fun hex(sequence: String): ByteArray = sequence.split(" ").map { it.toInt(16).toByte() }.toByteArray()
}
