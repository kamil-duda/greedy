package org.kduda.greedy.app.runs

import org.kduda.greedy.app.CoveredByIntegrationTests
import org.kduda.greedy.app.domain.RunId
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional

/**
 * The status of runs, for the app itself: no owner is checked here, so an id must come from [RunRepository] or from
 * this class. Every change is conditional on the status before it.
 */
@Repository
@CoveredByIntegrationTests
class RunProgress(
	private val jdbc: JdbcTemplate,
) {
	/**
	 * The QUEUED run to start next, or null when none can: one whose dataset is READY, of the user with the fewest runs
	 * going, then of the one whose last run started longest ago, then the oldest.
	 */
	fun next(): Run? =
		jdbc
			.query(
				"select r.* from runs r join datasets d on d.id = r.dataset_id " +
					"where r.status = 'QUEUED' and d.status = 'READY' order by " +
					"(select count(*) from runs g where g.owner_id = r.owner_id and g.status = 'RUNNING'), " +
					"(select max(l.started_at) from runs l where l.owner_id = r.owner_id) nulls first, r.id limit 1",
			) { row, _ -> RunRow.read(row) }
			.singleOrNull()

	/** Every run in RUNNING, of any owner. */
	fun running(): List<Run> =
		jdbc.query("select * from runs where status = 'RUNNING' order by id") { row, _ -> RunRow.read(row) }

	/** QUEUED to RUNNING, while the dataset is READY. Locks the dataset's row, so it is not marked DELETING in between. */
	fun start(id: RunId): Boolean =
		jdbc.update(
			"with ready as (select d.id from datasets d join runs r on r.dataset_id = d.id " +
				"where r.id = ? and d.status = 'READY' for share of d) " +
				"update runs set status = 'RUNNING', started_at = now() " +
				"where id = ? and status = 'QUEUED' and dataset_id in (select id from ready)",
			id.value,
			id.value,
		) == 1

	/** The run has finished [round]. */
	fun round(
		id: RunId,
		round: Int,
	) {
		jdbc.update("update runs set progress = ? where id = ? and status = 'RUNNING'", round, id.value)
	}

	/** How many rules are stored for a run. */
	fun storedRules(id: RunId): Long =
		checkNotNull(jdbc.queryForObject("select count(*) from rules where run_id = ?", Long::class.java, id.value))

	/** RUNNING to SUCCEEDED, with its statistics. */
	@Transactional
	fun succeeded(
		id: RunId,
		statistics: List<RunStatistics>,
	) {
		jdbc.batchUpdate(
			"insert into run_statistics (run_id, owner_id, decision_attr, rules, coverage_min, coverage_max, coverage_sum, " +
				"length_min, length_max, length_sum) select id, owner_id, ?, ?, ?, ?, ?, ?, ?, ? from runs where id = ?",
			statistics.map {
				arrayOf<Any>(
					it.decisionAttribute,
					it.rules,
					it.coverageMin,
					it.coverageMax,
					it.coverageSum,
					it.lengthMin,
					it.lengthMax,
					it.lengthSum,
					id.value,
				)
			},
		)
		jdbc.update(
			"update runs set status = 'SUCCEEDED', finished_at = now() where id = ? and status = 'RUNNING'",
			id.value,
		)
	}

	/** RUNNING to FAILED with [code], or to CANCELLED; what the run has stored so far goes. */
	@Transactional
	fun ended(
		id: RunId,
		status: RunStatus,
		code: String?,
	) {
		val ended =
			jdbc.update(
				"update runs set status = ?, error_code = ?, finished_at = now() where id = ? and status = 'RUNNING'",
				status.name,
				code,
				id.value,
			) == 1
		if (ended) {
			jdbc.update("delete from rules where run_id = ?", id.value)
			jdbc.update("delete from run_statistics where run_id = ?", id.value)
		}
	}

	/** QUEUED to CANCELLED; false when the run does not wait any more. */
	fun callOff(id: RunId): Boolean =
		jdbc.update(
			"update runs set status = 'CANCELLED', finished_at = now() where id = ? and status = 'QUEUED'",
			id.value,
		) == 1
}
