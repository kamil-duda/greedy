package org.kduda.greedy.app.web

import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.BeforeEach
import org.kduda.greedy.app.WithoutDatabase
import org.kduda.greedy.app.accounts.account
import org.kduda.greedy.app.datasets.DatasetDeletion
import org.kduda.greedy.app.datasets.DatasetRepository
import org.kduda.greedy.app.datasets.DatasetStatus
import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.export.RuleListing
import org.kduda.greedy.app.export.RulePage
import org.kduda.greedy.app.runs.RunRepository
import org.kduda.greedy.app.runs.RunRequests
import org.kduda.greedy.app.runs.testDataset
import org.kduda.greedy.app.runs.testRun
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.test.context.bean.override.convention.TestBean
import org.springframework.test.web.servlet.MvcResult
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post

/** The pages of files and results, over repositories that know one file of ewa's with one search. */
abstract class PageTest : WithoutDatabase() {
	@TestBean
	protected lateinit var datasets: DatasetRepository

	@TestBean
	protected lateinit var runs: RunRepository

	@TestBean
	protected lateinit var requests: RunRequests

	@TestBean
	protected lateinit var deletion: DatasetDeletion

	@TestBean
	protected lateinit var listing: RuleListing

	protected val ewa = account(2, "ewa")
	protected val file = testDataset(DatasetId(7), ewa.id, DatasetStatus.READY)
	protected val run = testRun(5).copy(owner = ewa.id, dataset = file.id)

	@BeforeEach
	fun fresh() {
		clearMocks(datasets, runs, requests, deletion)
		every { datasets.find(any(), any<java.util.UUID>()) } returns null
		every { runs.find(any(), any<java.util.UUID>()) } returns null
		known(file)
		known(run)
		every { runs.ruleCounts(ewa.id) } returns emptyMap()
		every { listing.page(any(), any(), any(), any()) } returns RulePage(emptyList(), null)
	}

	protected fun known(file: org.kduda.greedy.app.datasets.Dataset) {
		every { datasets.find(ewa.id, file.key) } returns file
		every { datasets.find(ewa.id, file.id) } returns file
		every { datasets.all(ewa.id) } returns listOf(file)
	}

	protected fun known(run: org.kduda.greedy.app.runs.Run) {
		every { runs.find(ewa.id, run.key) } returns run
		every { runs.find(ewa.id, run.id) } returns run
		every { runs.all(ewa.id) } returns listOf(run)
	}

	protected fun get(path: String): MvcResult = mockMvc.get(path) { with(signedIn(ewa)) }.andReturn()

	protected fun page(path: String): String = get(path).response.contentAsString

	protected fun post(
		path: String,
		vararg params: Pair<String, String>,
	): MvcResult =
		mockMvc
			.post(path) {
				with(signedIn(ewa))
				with(csrf())
				params.forEach { (name, value) -> param(name, value) }
			}.andReturn()

	companion object {
		@JvmStatic
		fun datasets(): DatasetRepository = mockk()

		@JvmStatic
		fun runs(): RunRepository = mockk()

		@JvmStatic
		fun requests(): RunRequests = mockk(relaxed = true)

		@JvmStatic
		fun deletion(): DatasetDeletion = mockk()

		@JvmStatic
		fun listing(): RuleListing = mockk()
	}
}
