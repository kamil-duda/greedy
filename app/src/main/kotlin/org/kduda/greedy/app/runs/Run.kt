package org.kduda.greedy.app.runs

import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.domain.RunId
import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import java.time.Instant
import java.util.UUID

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

	/** Stopped, or called off with its dataset; then [Run.errorCode] is the dataset's. */
	CANCELLED,
}

/** What a run is known by: its id inside, its random key in addresses. */
data class NewRun(
	val id: RunId,
	val key: UUID,
)

/** A search for rules in a dataset with one heuristic. Only a SUCCEEDED run has rules to show. */
data class Run(
	val id: RunId,
	/** Stands for it in addresses: ids are numbered for all users together. */
	val key: UUID,
	val owner: OwnerId,
	val dataset: DatasetId,
	val mode: Mode,
	val heuristic: Heuristic,
	val status: RunStatus,
	val errorCode: String?,
	/** The last finished round, in each of which every unfinished rule gained a condition; 0 before the first. */
	val round: Int,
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
