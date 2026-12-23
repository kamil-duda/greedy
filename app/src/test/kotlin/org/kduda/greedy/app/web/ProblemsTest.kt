package org.kduda.greedy.app.web

import org.junit.jupiter.api.Test
import org.kduda.greedy.app.export.FormatUnavailable
import org.kduda.greedy.app.export.LegacyFormat
import org.springframework.context.support.ResourceBundleMessageSource
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.setup.MockMvcBuilders

class ProblemsTest {
	private val texts = Texts(ResourceBundleMessageSource().apply { setBasename("messages") })
	private val mockMvc = MockMvcBuilders.standaloneSetup(Failing()).setControllerAdvice(Problems(texts)).build()

	@Test
	fun `what the services throw becomes the status that says it`() {
		mockMvc.get("/failing/not-found").andExpect { status { isNotFound() } }
		mockMvc.get("/failing/not-ready").andExpect { status { isConflict() } }
		mockMvc.get("/failing/not-at-all?number=x").andExpect { status { isBadRequest() } }
		mockMvc.get("/failing/no-statistics").andExpect {
			status { isConflict() }
			request { attribute("sentence", texts.of(FormatUnavailable(LegacyFormat.CSV_WITH_METADATA))) }
		}
		mockMvc.get("/failing/busy").andExpect {
			status { isServiceUnavailable() }
			header { string("Retry-After", "10") }
		}
		mockMvc.get("/failing/not-at-all").andExpect { status { isOk() } }
	}
}
