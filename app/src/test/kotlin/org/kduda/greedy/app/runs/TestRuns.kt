package org.kduda.greedy.app.runs

import org.kduda.greedy.app.datasets.Dataset
import org.kduda.greedy.app.datasets.DatasetStatus
import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.domain.RunId
import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import java.time.Instant
import java.util.UUID

/** A run that is going, as the queue hands it to the executor. */
class TestRuns(
	private val runs: RunRepository,
	private val progress: RunProgress,
) {
	fun created(
		owner: OwnerId,
		dataset: DatasetId,
		mode: Mode,
		heuristic: Heuristic,
	): RunId = checkNotNull(runs.create(owner, dataset, mode, heuristic)) { "dataset ${dataset.value} takes no runs" }.id

	fun started(
		owner: OwnerId,
		dataset: DatasetId,
		mode: Mode,
		heuristic: Heuristic,
	): Run {
		val id = created(owner, dataset, mode, heuristic)
		check(progress.start(id)) { "run ${id.value} does not start" }
		return checkNotNull(runs.find(owner, id))
	}
}

/** Executes [run] as the queue does. Were it not among [going], the app would take it for one that nobody executes. */
fun RunExecutor.execute(
	run: Run,
	going: GoingRuns,
) {
	going.add(run.id)
	try {
		execute(run)
	} finally {
		going.remove(run.id)
	}
}

/** A dataset of two columns and two rows. */
fun testDataset(
	id: DatasetId,
	owner: OwnerId,
	status: DatasetStatus,
) = Dataset(
	id = id,
	key = UUID.randomUUID(),
	owner = owner,
	name = "x.csv",
	status = status,
	sizeBytes = 10,
	columns = listOf("a", "d"),
	columnDigits = null,
	charset = null,
	rowCount = 2,
	errorCode = null,
	errorArgs = emptyList(),
	uploadedAt = Instant.EPOCH,
)

/** A run of owner 1 on dataset 1. */
fun testRun(
	id: Long,
	status: RunStatus = RunStatus.RUNNING,
) = Run(
	id = RunId(id),
	key = UUID.randomUUID(),
	owner = OwnerId(1),
	dataset = DatasetId(1),
	mode = Mode.DECISION_TABLE,
	heuristic = Heuristic.M,
	status = status,
	errorCode = null,
	round = 0,
	createdAt = Instant.EPOCH,
)
