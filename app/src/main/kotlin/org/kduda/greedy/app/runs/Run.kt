package org.kduda.greedy.app.runs

import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.domain.RunId
import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import java.time.Instant

/** Where a run is (`runs.status`). */
enum class RunStatus {
	/** Waiting for its turn. */
	QUEUED,

	/** Spark works on it. */
	RUNNING,

	/** Its rules and statistics are complete. */
	SUCCEEDED,

	/** Ended without a result; [Run.errorCode] says why. */
	FAILED,

	/** Called off before it had a result. */
	CANCELLED,
}

/** A search for rules in a dataset with one heuristic. Only a SUCCEEDED run has rules to show. */
data class Run(
	val id: RunId,
	val owner: OwnerId,
	val dataset: DatasetId,
	val mode: Mode,
	val heuristic: Heuristic,
	val status: RunStatus,
	val errorCode: String?,
	val createdAt: Instant,
)

/** The number of rules a run found for one decision attribute, with their coverage (support) and length. */
data class RunStatistics(
	/** The attribute's position in the dataset, from 0. */
	val decisionAttribute: Int,
	val rules: Long,
	val coverageMin: Long,
	val coverageMax: Long,
	val coverageSum: Long,
	val lengthMin: Long,
	val lengthMax: Long,
	val lengthSum: Long,
)
