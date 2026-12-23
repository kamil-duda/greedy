package org.kduda.greedy.app.runs

import org.kduda.greedy.app.CoveredByIntegrationTests
import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.domain.RunId
import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.util.UUID

/**
 * A user's runs and what they found: every method takes their [OwnerId] and finds only their own. [RunProgress] is for
 * the queue and what executes the runs.
 */
@Repository
@CoveredByIntegrationTests
class RunRepository(
	private val jdbc: JdbcTemplate,
) {
	/**
	 * A new run in QUEUED, or null when [dataset] is not [owner]'s, was refused or is being deleted. It may still be on
	 * its way to READY. Locks the dataset's row: whoever refuses or deletes the dataset sees the run, or none is made.
	 */
	fun create(
		owner: OwnerId,
		dataset: DatasetId,
		mode: Mode,
		heuristic: Heuristic,
	): NewRun? =
		jdbc
			.query(
				"insert into runs (owner_id, dataset_id, mode, heuristic, status) " +
					"select owner_id, id, ?, ?, 'QUEUED' from datasets " +
					"where id = ? and owner_id = ? and status not in ('FAILED', 'DELETING') for share returning id, key",
				{ row, _ -> NewRun(RunId(row.getLong("id")), row.getObject("key", UUID::class.java)) },
				mode.code(),
				heuristic.code(),
				dataset.value,
				owner.value,
			).singleOrNull()

	fun find(
		owner: OwnerId,
		id: RunId,
	): Run? =
		jdbc
			.query("select * from runs where id = ? and owner_id = ?", { row, _ -> RunRow.read(row) }, id.value, owner.value)
			.singleOrNull()

	/** Run [key] as an address names it. */
	fun find(
		owner: OwnerId,
		key: UUID,
	): Run? =
		jdbc
			.query("select * from runs where key = ? and owner_id = ?", { row, _ -> RunRow.read(row) }, key, owner.value)
			.singleOrNull()

	/** Newest first. */
	fun all(owner: OwnerId): List<Run> =
		jdbc.query("select * from runs where owner_id = ? order by id desc", { row, _ -> RunRow.read(row) }, owner.value)

	/** How many rules each of [owner]'s runs has found; only runs that have any. */
	fun ruleCounts(owner: OwnerId): Map<RunId, Long> =
		jdbc
			.query(
				"select s.run_id, sum(s.rules) from run_statistics s join runs r on r.id = s.run_id " +
					"where r.owner_id = ? group by s.run_id",
				{ row, _ -> RunId(row.getLong(1)) to row.getLong(2) },
				owner.value,
			).toMap()

	/** How many of [owner]'s runs have not started yet. */
	fun waiting(owner: OwnerId): Int =
		checkNotNull(
			jdbc.queryForObject(
				"select count(*) from runs where owner_id = ? and status = 'QUEUED'",
				Int::class.java,
				owner.value,
			),
		)

	/** By decision attribute, in the dataset's order; only attributes that have rules. */
	fun statistics(
		owner: OwnerId,
		id: RunId,
	): List<RunStatistics> =
		jdbc.query(
			"select * from run_statistics where run_id = ? and owner_id = ? order by decision_attr",
			{ row, _ ->
				RunStatistics(
					row.getInt("decision_attr"),
					row.getLong("rules"),
					row.getLong("coverage_min"),
					row.getLong("coverage_max"),
					row.getLong("coverage_sum"),
					row.getLong("length_min"),
					row.getLong("length_max"),
					row.getLong("length_sum"),
				)
			},
			id.value,
			owner.value,
		)
}
