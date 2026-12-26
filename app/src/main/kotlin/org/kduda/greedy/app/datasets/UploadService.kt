package org.kduda.greedy.app.datasets

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import me.desair.tus.server.HttpMethod
import me.desair.tus.server.TusFileUploadService
import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.domain.LimitReached
import org.kduda.greedy.app.domain.OwnerId
import org.springframework.dao.DataAccessException
import org.springframework.stereotype.Service

/**
 * The tus protocol for one owner's uploads: tus keeps the bytes and answers the client, and each upload has a dataset
 * that follows it. The header is checked as soon as it has arrived, and the completed file is handed to the background.
 */
@Service
class UploadService(
	private val tus: TusFileUploadService,
	private val parts: UploadParts,
	private val datasets: DatasetRepository,
	private val limits: StorageLimits,
	private val progress: DatasetProgress,
	private val jobs: StorageJobs,
) {
	/**
	 * Answers a tus request of [owner]. Another owner's uploads are not found.
	 *
	 * @throws LimitReached for a new upload that does not fit; nothing is written then
	 */
	fun process(
		request: HttpServletRequest,
		response: HttpServletResponse,
		owner: OwnerId,
	) {
		// The method as tus reads it, from the override header too: were the two to differ, an upload could be created or
		// completed that no dataset follows
		when (HttpMethod.getMethodIfSupported(request, tus.supportedHttpMethods)) {
			HttpMethod.POST -> create(request, response, owner)

			// tus holds a chunk to the announced length only when the chunk says how long it is
			HttpMethod.PATCH -> if (request.contentLengthLong < 0) refuseLength(response) else append(request, response, owner)

			HttpMethod.DELETE -> terminate(request, response, owner)

			HttpMethod.HEAD -> resume(request, response, owner)

			else -> forward(request, response, owner)
		}
	}

	private fun refuseLength(response: HttpServletResponse) = response.sendError(HttpServletResponse.SC_LENGTH_REQUIRED)

	private fun forward(
		request: HttpServletRequest,
		response: HttpServletResponse,
		owner: OwnerId,
	) = tus.process(request, response, owner.value.toString())

	private fun create(
		request: HttpServletRequest,
		response: HttpServletResponse,
		owner: OwnerId,
	) {
		val length = request.getHeader("Upload-Length")?.toLongOrNull()
		if (length == null) {
			// tus lets a client tell the length later, but then the limits would be checked too late
			refuseLength(response)
		} else {
			limits.adding(owner, length) { add(request, response, owner) }
		}
	}

	private fun add(
		request: HttpServletRequest,
		response: HttpServletResponse,
		owner: OwnerId,
	) {
		forward(request, response, owner)
		if (response.status != HttpServletResponse.SC_CREATED) return
		val uploadId = checkNotNull(parts.find(response.getHeader("Location"), owner)) { "tus created no upload" }
		val state = checkNotNull(parts.state(uploadId)) { "tus created upload $uploadId and does not know it" }
		val dataset =
			try {
				datasets.insert(owner, state.displayName(), state.length ?: 0, DatasetStatus.UPLOADING, uploadId)
			} catch (e: DataAccessException) {
				parts.delete(uploadId)
				throw e
			}
		response.setHeader(FILE, "${dataset.key}")
		if (state.isComplete) refuse(dataset.id, uploadId, EmptyFile)
	}

	private fun append(
		request: HttpServletRequest,
		response: HttpServletResponse,
		owner: OwnerId,
	) {
		forward(request, response, owner)
		val uploadId = parts.find(request.requestURI, owner) ?: return
		val id = datasets.uploading(owner, uploadId)
		val state = parts.state(uploadId)
		if (id == null || state == null) return
		val startedAt = request.getHeader("Upload-Offset")?.toLongOrNull() ?: 0
		val problem = if (startedAt < parts.headerLimit) headerProblem(uploadId, state) else null
		when {
			problem != null -> {
				refuse(id, uploadId, problem)
				// to the client all is well: the chunk has arrived
				response.setHeader(REFUSED, problem.code)
			}

			// a conditional change: of several requests that see the upload complete, one hands it over
			state.isComplete -> {
				if (progress.uploaded(id)) jobs.submit(id)
			}
		}
	}

	/**
	 * A client that goes on with an upload learns which file it is, as it did when the upload was new, also when nothing
	 * is left to send. tus answers first: while another request writes the upload, only tus can tell so.
	 */
	private fun resume(
		request: HttpServletRequest,
		response: HttpServletResponse,
		owner: OwnerId,
	) {
		forward(request, response, owner)
		if (response.status >= HttpServletResponse.SC_BAD_REQUEST) return
		val uploadId = parts.find(request.requestURI, owner) ?: return
		datasets.ofUpload(owner, uploadId)?.let { response.setHeader(FILE, "${it.key}") }
	}

	/** An upload that is complete is the app's: its bytes are being stored. */
	private fun terminate(
		request: HttpServletRequest,
		response: HttpServletResponse,
		owner: OwnerId,
	) {
		val id = parts.find(request.requestURI, owner)?.let { datasets.uploading(owner, it) }
		if (id == null) {
			response.sendError(HttpServletResponse.SC_NOT_FOUND)
		} else {
			forward(request, response, owner)
			progress.deleteUploading(id)
		}
	}

	private fun headerProblem(
		uploadId: String,
		state: UploadState,
	): UploadProblem? {
		val prefix = parts.header(uploadId)
		val complete = state.isComplete && prefix.size.toLong() == state.offset
		return try {
			when (SourceFormat.of(state.displayName())) {
				SourceFormat.CSV -> HeaderChecks.firstRecord(prefix, complete, parts.headerLimit)
				SourceFormat.TAB -> TabReader.columns(prefix, complete, parts.headerLimit)
			}?.let(HeaderChecks::validate)
			null
		} catch (e: UploadRejected) {
			e.problem
		}
	}

	private fun refuse(
		id: DatasetId,
		uploadId: String,
		problem: UploadProblem,
	) {
		progress.failed(id, problem.code, problem.args)
		parts.delete(uploadId)
	}

	companion object {
		const val PATH = "/uploads"

		/** The answer to a new upload names the file's key: a search may be started while the file is still arriving. */
		private const val FILE = "Greedy-File"

		/** The answer to a chunk that ends the upload says so: the file's header is refused, for the reason it names. */
		private const val REFUSED = "Greedy-Refused"
	}
}

/** The name as sent, display text only; PostgreSQL text cannot hold a NUL. */
private fun UploadState.displayName(): String = fileName?.replace('\u0000', '\uFFFD') ?: "upload"
