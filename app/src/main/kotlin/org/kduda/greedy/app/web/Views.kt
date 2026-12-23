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
	/** It waits or is going, so its state will change by itself. */
	val isActive: Boolean,
)

/** A file with its results. */
data class FileView(
	val key: UUID,
	val name: String,
	val uploaded: String,
	val size: String,
	val state: String,
	/** The first [SHOWN_COLUMNS] columns, or all of them when asked for. */
	val columns: List<String>,
	val columnCount: String,
	val hasMoreColumns: Boolean,
	val rows: String?,
	/** Rules can be looked for, now or once the file is ready. */
	val isUsable: Boolean,
	val isReady: Boolean,
	val results: List<ResultLine>,
	val isComparable: Boolean,
	/** Something here will change by itself, so the page asks again. */
	val isChanging: Boolean,
) {
	companion object {
		const val SHOWN_COLUMNS = 20
	}
}

/** A step of a search, for the list of what is done, what is going on and what comes. */
class Step(
	val name: String,
	val isDone: Boolean,
	val isCurrent: Boolean,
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
	val steps: List<Step>,
	/** How many conditions the rules have so far, while they are being found. */
	val conditions: Int?,
	val columns: List<ColumnLine>,
	val formats: List<Choice>,
	/** Null while there are none. */
	val rules: RuleTable?,
)

/** What the pages show, in words and numbers for people. */
@Component
class Views(
	private val datasets: DatasetRepository,
	private val runs: RunRepository,
	private val texts: Texts,
	private val choices: Choices,
	private val tables: RuleTables,
) {
	/** [owner]'s files, newest first. */
	fun files(owner: OwnerId): List<FileView> {
		val found = runs.ruleCounts(owner)
		val results = runs.all(owner).groupBy { it.dataset }
		return datasets.all(owner).map { file(it, results[it.id].orEmpty(), found) }
	}

	fun file(
		dataset: Dataset,
		allColumns: Boolean = false,
	): FileView {
		val results = runs.all(dataset.owner).filter { it.dataset == dataset.id }
		return file(dataset, results, runs.ruleCounts(dataset.owner), allColumns)
	}

	/** The search [run], with those of its rules that [address] asks for. */
	fun result(
		run: Run,
		address: RuleAddress,
	): ResultView {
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
			isActive = run.isActive(),
			steps = if (run.isActive()) steps(run, dataset) else emptyList(),
			conditions = run.round.takeIf { run.status == RunStatus.RUNNING && it > 0 },
			columns = statistics.map { line(it, dataset) },
			formats = if (rules > 0) choices.formats() else emptyList(),
			rules = if (rules > 0) tables.of(run, dataset, statistics, address) else null,
		)
	}

	private fun file(
		dataset: Dataset,
		results: List<Run>,
		found: Map<RunId, Long>,
		allColumns: Boolean = false,
	) = FileView(
		key = dataset.key,
		name = dataset.name,
		uploaded = Readable.time(dataset.uploadedAt),
		size = Readable.size(dataset.sizeBytes),
		state = texts.state(dataset),
		columns = dataset.columns.orEmpty().let { if (allColumns) it else it.take(FileView.SHOWN_COLUMNS) },
		columnCount =
			Readable.number(
				dataset.columns
					.orEmpty()
					.size
					.toLong(),
			),
		hasMoreColumns = !allColumns && dataset.columns.orEmpty().size > FileView.SHOWN_COLUMNS,
		rows = dataset.rowCount?.let(Readable::number),
		isUsable = dataset.status != DatasetStatus.FAILED,
		isReady = dataset.status == DatasetStatus.READY,
		results =
			results.map {
				val state = texts.state(it, dataset, found[it.id] ?: 0)
				ResultLine(it.key, texts.name(it.mode), texts.name(it.heuristic), state, it.isActive())
			},
		isComparable = Comparisons.arePossible(results),
		isChanging = dataset.status !in setOf(DatasetStatus.READY, DatasetStatus.FAILED) || results.any { it.isActive() },
	)

	private fun Run.isActive() = status == RunStatus.QUEUED || status == RunStatus.RUNNING

	/** What a search goes through, in the words that also tell its state. */
	private fun steps(
		run: Run,
		dataset: Dataset,
	): List<Step> {
		val waiting = run.copy(status = RunStatus.QUEUED)
		val reading = run.copy(status = RunStatus.RUNNING, round = 0)
		val steps = listOf(waiting, reading, reading.copy(round = 1)).map { texts.state(it, dataset, 0) }
		val current = steps.indexOf(texts.state(run, dataset, 0))
		return steps.mapIndexed { i, name -> Step(name, isDone = i < current, isCurrent = i == current) }
	}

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
