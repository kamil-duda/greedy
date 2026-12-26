package org.kduda.greedy.app.web

import org.junit.jupiter.api.Test
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.setup.MockMvcBuilders

class ProblemsTest {
	private val texts = Texts(testMessages())
	private val mockMvc = MockMvcBuilders.standaloneSetup(Failing()).setControllerAdvice(Problems(texts)).build()

	@Test
	fun `what the services throw becomes the status that says it`() {
		mockMvc.get("/failing/not-found").andExpect { status { isNotFound() } }
		mockMvc.get("/failing/not-ready").andExpect { status { isConflict() } }
		mockMvc.get("/failing/not-at-all?number=x").andExpect { status { isBadRequest() } }
		mockMvc.get("/failing/busy").andExpect {
			status { isServiceUnavailable() }
			header { string("Retry-After", "10") }
		}
		mockMvc.get("/failing/not-at-all").andExpect { status { isOk() } }
	}
}
