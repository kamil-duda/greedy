package org.kduda.greedy.app.web

import org.kduda.greedy.app.datasets.Dataset
import org.kduda.greedy.app.datasets.DatasetRepository
import org.kduda.greedy.app.datasets.DatasetStatus
import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.domain.NotFound
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.domain.RunId
import org.kduda.greedy.app.runs.Run
import org.kduda.greedy.app.runs.RunRepository
import org.kduda.greedy.app.runs.RunStatistics
import org.kduda.greedy.app.runs.RunStatus
import org.springframework.stereotype.Component
import java.util.UUID

/** A result in a list. */
class ResultLine(
	val key: UUID,
	val mode: String,
	val heuristic: String,
	val state: String,
)

/** A file with its results. */
data class FileView(
	val key: UUID,
	val name: String,
	val uploaded: String,
	val size: String,
	val state: String,
	val columns: List<String>,
	val rows: String?,
	/** Rules can be looked for, now or once the file is ready. */
	val isUsable: Boolean,
	val isReady: Boolean,
	val results: List<ResultLine>,
)

/** The rules for one column, in numbers. */
class ColumnLine(
	val column: String,
	val rules: String,
	val coverage: String,
	val length: String,
)

/** A search: how far it is, or what it found. */
data class ResultView(
	val key: UUID,
	val fileKey: UUID,
	val fileName: String,
	val mode: String,
	val heuristic: String,
	val state: String,
	/** It waits or is going, so it can be stopped. */
	val isActive: Boolean,
	val columns: List<ColumnLine>,
	val formats: List<Choice>,
)

/** What the pages show, in words and numbers for people. */
@Component
class Views(
	private val datasets: DatasetRepository,
	private val runs: RunRepository,
	private val texts: Texts,
	private val choices: Choices,
) {
	/** [owner]'s files, newest first. */
	fun files(owner: OwnerId): List<FileView> {
		val found = runs.ruleCounts(owner)
		val results = runs.all(owner).groupBy { it.dataset }
		return datasets.all(owner).map { file(it, results[it.id].orEmpty(), found) }
	}

	fun file(dataset: Dataset): FileView =
		file(dataset, runs.all(dataset.owner).filter { it.dataset == dataset.id }, runs.ruleCounts(dataset.owner))

	fun result(run: Run): ResultView {
		val dataset = dataset(run.owner, run.dataset)
		val statistics = if (run.status == RunStatus.SUCCEEDED) runs.statistics(run.owner, run.id) else emptyList()
		val rules = statistics.sumOf { it.rules }
		return ResultView(
			key = run.key,
			fileKey = dataset.key,
			fileName = dataset.name,
			mode = texts.name(run.mode),
			heuristic = texts.name(run.heuristic),
			state = texts.state(run, dataset, rules),
			isActive = run.status == RunStatus.QUEUED || run.status == RunStatus.RUNNING,
			columns = statistics.map { line(it, dataset) },
			formats = if (rules > 0) choices.formats() else emptyList(),
		)
	}

	private fun file(
		dataset: Dataset,
		results: List<Run>,
		found: Map<RunId, Long>,
	) = FileView(
		key = dataset.key,
		name = dataset.name,
		uploaded = Readable.time(dataset.uploadedAt),
		size = Readable.size(dataset.sizeBytes),
		state = texts.state(dataset),
		columns = dataset.columns.orEmpty(),
		rows = dataset.rowCount?.let(Readable::number),
		isUsable = dataset.status != DatasetStatus.FAILED,
		isReady = dataset.status == DatasetStatus.READY,
		results =
			results.map {
				val state = texts.state(it, dataset, found[it.id] ?: 0)
				ResultLine(it.key, texts.name(it.mode), texts.name(it.heuristic), state)
			},
	)

	private fun line(
		statistics: RunStatistics,
		dataset: Dataset,
	) = with(statistics) {
		ColumnLine(
			column = checkNotNull(dataset.columns)[decisionAttribute],
			rules = Readable.number(rules),
			coverage = Readable.range(coverageMin, coverageMax, coverageSum, rules),
			length = Readable.range(lengthMin, lengthMax, lengthSum, rules),
		)
	}

	/** The dataset may be on its way out since the run was read. */
	private fun dataset(
		owner: OwnerId,
		id: DatasetId,
	): Dataset = datasets.find(owner, id)?.takeIf { it.status != DatasetStatus.DELETING } ?: throw NotFound()
}
