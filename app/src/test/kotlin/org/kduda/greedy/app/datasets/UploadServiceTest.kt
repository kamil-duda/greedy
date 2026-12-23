package org.kduda.greedy.app.datasets

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import me.desair.tus.server.HttpMethod
import me.desair.tus.server.TusFileUploadService
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.GreedyProperties
import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.domain.OwnerId
import org.springframework.dao.DataAccessResourceFailureException
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.util.unit.DataSize
import java.util.UUID

class UploadServiceTest {
	private val owner = OwnerId(3)
	private val id = DatasetId(7)
	private val key = UUID.randomUUID()
	private val tus = mockk<TusFileUploadService>(relaxed = true)
	private val parts = mockk<UploadParts>(relaxed = true)
	private val datasets = mockk<DatasetRepository>(relaxed = true)
	private val progress = mockk<DatasetProgress>(relaxed = true)
	private val jobs = mockk<StorageJobs>(relaxed = true)
	private val properties = GreedyProperties(uploads = GreedyProperties.Uploads(headerLimit = DataSize.ofBytes(LIMIT)))
	private val service = UploadService(tus, parts, datasets, progress, jobs, properties)

	init {
		every { tus.supportedHttpMethods } returns
			setOf(HttpMethod.POST, HttpMethod.PATCH, HttpMethod.DELETE, HttpMethod.HEAD, HttpMethod.OPTIONS)
		every { parts.find("/uploads/$UPLOAD", owner) } returns UPLOAD
	}

	@Test
	fun `a created upload gets a dataset with the name as sent`() {
		created(UploadState("../../x.csv", 10, 0))

		val response = response(CREATED)
		service.process(request("POST", "/uploads"), response, owner)

		response.getHeader("Greedy-File") shouldBe "$key"
		verify { tus.process(any(), any(), "3") }
		verify { datasets.insert(owner, "../../x.csv", 10, DatasetStatus.UPLOADING, UPLOAD) }
		verify(exactly = 0) { progress.failed(any(), any(), any()) }
	}

	@Test
	fun `an upload without a name or a length gets both later`() {
		created(UploadState(null, null, 0))

		service.process(request("POST", "/uploads"), response(CREATED), owner)

		verify { datasets.insert(owner, "upload", 0, DatasetStatus.UPLOADING, UPLOAD) }
	}

	@Test
	fun `an upload of length 0 is refused at creation, for no PATCH will follow`() {
		created(UploadState("x.csv", 0, 0))

		service.process(request("POST", "/uploads"), response(CREATED), owner)

		verifyOrder {
			progress.failed(id, "empty-file", emptyList())
			parts.delete(UPLOAD)
		}
	}

	@Test
	fun `a creation that tus refused makes no dataset, one the database refuses leaves no parts`() {
		service.process(request("POST", "/uploads"), response(TOO_LARGE), owner)
		verify(exactly = 0) { datasets.insert(any(), any(), any(), any(), any()) }

		created(UploadState("x.csv", 10, 0))
		every { datasets.insert(any(), any(), any(), any(), any()) } throws DataAccessResourceFailureException("down")
		shouldThrow<DataAccessResourceFailureException> {
			service.process(request("POST", "/uploads"), response(CREATED), owner)
		}
		verify { parts.delete(UPLOAD) }
	}

	@Test
	fun `only the request that completes the upload hands it over`() {
		uploading(UploadState("x.csv", 10, 10), "a,d\n1,y\n2,")
		every { progress.uploaded(id) } returnsMany listOf(true, false)

		service.process(patch(0), response(NO_CONTENT), owner)
		service.process(patch(0), response(NO_CONTENT), owner)

		verify(exactly = 1) { jobs.submit(id) }
	}

	@Test
	fun `a chunk in the middle changes nothing, POST with a method override counts as PATCH`() {
		uploading(UploadState("x.csv", 100, 10), "a,d\n1,y\n2,")
		val request = request("POST", "/uploads/$UPLOAD").apply { addHeader("X-HTTP-Method-Override", "PATCH") }

		service.process(request, response(NO_CONTENT), owner)

		verify(exactly = 0) { progress.uploaded(any()) }
		verify(exactly = 0) { datasets.insert(any(), any(), any(), any(), any()) }
		verify(exactly = 0) { progress.failed(any(), any(), any()) }
	}

	@Test
	fun `the method override counts in any case, a word that is no method does not`() {
		uploading(UploadState("x.csv", 10, 10), "a,d\n1,y\n2,")
		every { progress.uploaded(id) } returns true
		val patch = request("POST", "/uploads/$UPLOAD").apply { addHeader("X-HTTP-Method-Override", "patch") }
		service.process(patch, response(NO_CONTENT), owner)
		verify { jobs.submit(id) }

		created(UploadState("x.csv", 10, 0))
		val post = request("POST", "/uploads").apply { addHeader("X-HTTP-Method-Override", "FETCH") }
		service.process(post, response(CREATED), owner)
		verify { datasets.insert(owner, "x.csv", 10, DatasetStatus.UPLOADING, UPLOAD) }
	}

	@Test
	fun `a refused header ends the upload, a header checked before is not checked again`() {
		uploading(UploadState("x.csv", 100, 8), "a,a\n1,2\n")

		service.process(patch(LIMIT), response(NO_CONTENT), owner)
		verify(exactly = 0) { progress.failed(any(), any(), any()) }

		service.process(patch(0), response(NO_CONTENT), owner)
		verifyOrder {
			progress.failed(id, "duplicate-column-names", listOf("a"))
			parts.delete(UPLOAD)
		}
		verify(exactly = 0) { jobs.submit(any()) }
	}

	@Test
	fun `a chunk of an upload that is gone or not uploading any more is left to tus`() {
		every { datasets.uploading(owner, UPLOAD) } returns null
		service.process(patch(0), response(NOT_FOUND), owner)

		every { datasets.uploading(owner, UPLOAD) } returns id
		every { parts.state(UPLOAD) } returns null
		service.process(patch(0), response(NOT_FOUND), owner)

		verify(exactly = 0) { jobs.submit(any()) }
	}

	@Test
	fun `a client may end an upload that runs, not one being stored`() {
		every { datasets.uploading(owner, UPLOAD) } returns id
		service.process(request("DELETE", "/uploads/$UPLOAD"), response(NO_CONTENT), owner)
		verify { progress.deleteUploading(id) }

		every { datasets.uploading(owner, UPLOAD) } returns null
		val refused = response(OK)
		service.process(request("DELETE", "/uploads/$UPLOAD"), refused, owner)
		refused.status shouldBe NOT_FOUND
		verify(exactly = 1) { tus.process(any(), any(), any<String>()) }
	}

	@Test
	fun `a HEAD goes to tus only`() {
		service.process(request("HEAD", "/uploads/$UPLOAD"), response(OK), owner)
		verify { tus.process(any(), any(), "3") }
		verify(exactly = 0) { datasets.uploading(any(), any()) }
	}

	private fun created(state: UploadState) {
		every { parts.state(UPLOAD) } returns state
		every { datasets.insert(any(), any(), any(), any(), any()) } returns NewDataset(id, key)
	}

	private fun uploading(
		state: UploadState,
		content: String,
	) {
		every { datasets.uploading(owner, UPLOAD) } returns id
		every { parts.state(UPLOAD) } returns state
		every { parts.prefix(UPLOAD, LIMIT.toInt()) } returns content.toByteArray()
	}

	private fun patch(offset: Long) =
		request("PATCH", "/uploads/$UPLOAD").apply { addHeader("Upload-Offset", offset.toString()) }

	private fun request(
		method: String,
		uri: String,
	) = MockHttpServletRequest(method, uri)

	private fun response(answer: Int) =
		MockHttpServletResponse().apply {
			status = answer
			if (answer == CREATED) setHeader("Location", "/uploads/$UPLOAD")
		}

	private companion object {
		const val UPLOAD = "11111111-2222-3333-4444-555555555555"
		const val LIMIT = 64L
		const val OK = 200
		const val CREATED = 201
		const val NO_CONTENT = 204
		const val NOT_FOUND = 404
		const val TOO_LARGE = 413
	}
}
