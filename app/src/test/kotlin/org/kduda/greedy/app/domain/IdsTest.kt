package org.kduda.greedy.app.domain

import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.junit.jupiter.api.Test

class IdsTest {
	@Test
	fun `ids are equal by their value and carry it unchanged`() {
		OwnerId(7).value shouldBe 7L
		DatasetId(Long.MAX_VALUE).value shouldBe Long.MAX_VALUE
		RunId(3) shouldBe RunId(3)
		RunId(3) shouldNotBe RunId(4)
		setOf(DatasetId(1), DatasetId(1), DatasetId(2)).size shouldBe 2
	}
}
