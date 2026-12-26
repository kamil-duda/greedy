package org.kduda.greedy.app.export

import org.kduda.greedy.app.datasets.Dataset
import org.kduda.greedy.app.datasets.DatasetRepository
import org.kduda.greedy.app.datasets.DatasetStatus
import org.kduda.greedy.app.datasets.LargeObjects
import org.kduda.greedy.app.domain.NotFound
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.domain.RunId
import org.kduda.greedy.app.runs.RunRepository
import org.kduda.greedy.app.runs.RunStatus
import org.springframework.stereotype.Service

/** Downloads of the rules a run has found, in any format, chosen per download. */
@Service
class ExportService(
	private val runs: RunRepository,
	private val datasets: DatasetRepository,
	private val rules: RuleRepository,
	private val largeObjects: LargeObjects,
) {
	/**
	 * The rules of [owner]'s run [run] as a file in [format], read from the database while it is written.
	 *
	 * @throws NotFound when [owner] has no such run, it has not SUCCEEDED, or its dataset is being deleted
	 */
	fun download(
		owner: OwnerId,
		run: RunId,
		format: RuleFormat,
	): Download {
		val found = runs.find(owner, run)?.takeIf { it.status == RunStatus.SUCCEEDED }
		val dataset = found?.let { datasets.find(owner, it.dataset) }?.takeIf { it.status == DatasetStatus.READY }
		if (found == null || dataset == null) throw NotFound()

		val fileName = format.fileName(dataset.name, found.mode, found.heuristic)
		val columns = checkNotNull(dataset.columns)
		val files = RsesFiles(dataset, found)
		val charset = if (format == RuleFormat.RSES) files.charset else Charsets.UTF_8
		val type = format.contentType(found.mode)
		return Download(
			fileName,
			if (format.isArchive(found.mode)) type else "$type;charset=$charset",
			DownloadNames.contentDisposition(fileName),
		) { out ->
			when {
				format != RuleFormat.RSES -> {
					val writer = out.bufferedWriter()
					rules.stream(owner, run, columns) { LegacyFormats.write(format, it, writer) }
					writer.flush()
				}

				format.isArchive(found.mode) -> {
					files.writeAll(out) { rules.ruleSets(owner, run, columns, it) }
				}

				else -> {
					files.writeOne(out) { rules.ruleSets(owner, run, columns, it) }
				}
			}
		}
	}

	/**
	 * The file as it was uploaded, under its own name.
	 *
	 * @throws NotFound when it is not stored (yet), also while it is written
	 */
	fun original(dataset: Dataset): Download {
		fun oid() = datasets.original(dataset.owner, dataset.id) ?: throw NotFound()
		oid()
		val fileName = DownloadNames.safe(dataset.name)
		return Download(fileName, "application/octet-stream", DownloadNames.contentDisposition(fileName)) { out ->
			largeObjects.open(oid()).use { it.transferTo(out) }
		}
	}
}
