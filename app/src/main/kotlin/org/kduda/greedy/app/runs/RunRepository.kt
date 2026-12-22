package org.kduda.greedy.app.runs

import org.kduda.greedy.app.CoveredByIntegrationTests
import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.domain.RunId
import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional
import java.sql.ResultSet

/**
 * The runs and what they found. The methods with an [OwnerId] find only that owner's; the others are for the app
 * itself, with an id that came from them. Creating and starting a run lock its dataset's row, so a dataset cannot be
 * marked for deletion in between.
 */
@Repository
@CoveredByIntegrationTests
class RunRepository(
	private val jdbc: JdbcTemplate,
) {
	/** A new run in QUEUED, or null when [dataset] is not a READY dataset of [owner]. */
	fun create(
		owner: OwnerId,
		dataset: DatasetId,
		mode: Mode,
		heuristic: Heuristic,
	): RunId? =
		jdbc
			.query(
				"insert into runs (owner_id, dataset_id, mode, heuristic, status) " +
					"select owner_id, id, ?, ?, 'QUEUED' from datasets " +
					"where id = ? and owner_id = ? and status = 'READY' for share returning id",
				{ row, _ -> RunId(row.getLong(1)) },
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
			.query("select * from runs where id = ? and owner_id = ?", { row, _ -> run(row) }, id.value, owner.value)
			.singleOrNull()

	/** QUEUED to RUNNING, while the dataset is READY. */
	fun start(id: RunId): Boolean =
		jdbc.update(
			"with ready as (select d.id from datasets d join runs r on r.dataset_id = d.id " +
				"where r.id = ? and d.status = 'READY' for share of d) " +
				"update runs set status = 'RUNNING', started_at = now() " +
				"where id = ? and status = 'QUEUED' and dataset_id in (select id from ready)",
			id.value,
			id.value,
		) == 1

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

	/** RUNNING to FAILED. */
	fun failed(
		id: RunId,
		code: String,
	) {
		jdbc.update(
			"update runs set status = 'FAILED', error_code = ?, finished_at = now() where id = ? and status = 'RUNNING'",
			code,
			id.value,
		)
	}

	/** Deletes what a run has stored so far. */
	@Transactional
	fun discard(id: RunId) {
		jdbc.update("delete from rules where run_id = ?", id.value)
		jdbc.update("delete from run_statistics where run_id = ?", id.value)
	}

	/** Every run in RUNNING, of any owner. */
	fun running(): List<Run> = jdbc.query("select * from runs where status = 'RUNNING' order by id") { row, _ -> run(row) }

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

	private fun run(row: ResultSet) =
		Run(
			id = RunId(row.getLong("id")),
			owner = OwnerId(row.getLong("owner_id")),
			dataset = DatasetId(row.getLong("dataset_id")),
			mode = Mode.fromCode(row.getString("mode")),
			heuristic = Heuristic.fromCode(row.getString("heuristic")),
			status = RunStatus.valueOf(row.getString("status")),
			errorCode = row.getString("error_code"),
			createdAt = row.getTimestamp("created_at").toInstant(),
		)
}
