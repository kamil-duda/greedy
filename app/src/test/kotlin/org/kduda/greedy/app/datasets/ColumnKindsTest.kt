package org.kduda.greedy.app.datasets

import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.nio.charset.Charset

class ColumnKindsTest {
	private fun digits(vararg values: String): Int? =
		ColumnKinds(listOf("a")).also { kinds -> values.forEach { kinds.add(listOf(it)) } }.digits.single()

	private fun charset(
		name: String,
		vararg values: String,
	): Charset = ColumnKinds(listOf(name)).also { kinds -> values.forEach { kinds.add(listOf(it)) } }.charset

	@Test
	fun `a column of plain numbers has as many digits after the point as its longest`() {
		digits("1", "2") shouldBe 0
		digits("38.7", "36") shouldBe 1
		digits("1.0", "1.5") shouldBe 1
		digits("-3", "0", "10") shouldBe 0
		digits("0.25", "-0.5", "100") shouldBe 2
		digits("1.50", "2.00", "1.50") shouldBe 2
	}

	@Test
	fun `two spellings of one number make the column text`() {
		digits("1", "1.0") shouldBe null
		digits("1.0", "1") shouldBe null
		digits("2.50", "3", "2.5") shouldBe null
	}

	@Test
	fun `anything but a plain number makes the column text`() {
		val others =
			listOf("007", "+1", "1e3", "1,5", "-0", "-0.0", "-", ".", ".5", "5.", "1.2.3", " 1", "1 ", "٣", "NaN", "0x1", "--1")
		for (value in others) withClue(value) { digits(value) shouldBe null }
		withClue("among numbers") { digits("1", "2", "two", "3") shouldBe null }
	}

	@Test
	fun `more digits than a computer's number holds are text`() {
		digits("123456789012345") shouldBe 0
		digits("1234567890123456") shouldBe null
		digits("12345678.12345678") shouldBe null
		digits("0.12345678901234") shouldBe 14
	}

	@Test
	fun `missing values say nothing about a column`() {
		digits("1", "", "?", "NULL", "missing", "2.5") shouldBe 1
		digits("", "?") shouldBe null
		digits() shouldBe null
	}

	@Test
	fun `columns are told apart`() {
		val kinds = ColumnKinds(listOf("a", "b", "c"))
		kinds.add(listOf("1", "x", "0.5"))
		kinds.add(listOf("2", "3", "1"))
		kinds.digits shouldBe listOf(0, null, 1)
	}

	@Test
	fun `what a file says of its columns itself is kept, whatever the values are`() {
		val kinds = ColumnKinds(listOf("a", "ą", "c"), declared = listOf(1, null, 0))
		kinds.add(listOf("one", "2", "3.5"))
		kinds.digits shouldBe listOf(1, null, 0)
		kinds.charset shouldBe Charsets.ISO_8859_2
	}

	@Test
	fun `the character set is the first of RSES's two that has every letter`() {
		charset("a", "x", "1") shouldBe Charsets.ISO_8859_2
		charset("a", "zażółć gęślą jaźń") shouldBe Charsets.ISO_8859_2
		charset("a", "x", "España") shouldBe Charsets.ISO_8859_1
		charset("a", "ą", "ñ") shouldBe Charsets.UTF_8
		charset("a", "日本") shouldBe Charsets.UTF_8
		charset("a", "😀") shouldBe Charsets.UTF_8
	}

	@Test
	fun `the names of the columns count for the letters`() {
		charset("ñ", "x") shouldBe Charsets.ISO_8859_1
		charset("ñ", "ą") shouldBe Charsets.UTF_8
	}
}

private val Charsets.ISO_8859_2: Charset get() = Charset.forName("ISO-8859-2")
