package org.kduda.greedy.app.runs

import org.kduda.greedy.app.CoveredByIntegrationTests
import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.domain.RunId
import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import java.sql.ResultSet
import java.util.UUID

/** A row of `runs`, for the repositories that read it. */
@CoveredByIntegrationTests
internal object RunRow {
	fun read(row: ResultSet) =
		Run(
			id = RunId(row.getLong("id")),
			key = row.getObject("key", UUID::class.java),
			owner = OwnerId(row.getLong("owner_id")),
			dataset = DatasetId(row.getLong("dataset_id")),
			mode = Mode.fromCode(row.getString("mode")),
			heuristic = Heuristic.fromCode(row.getString("heuristic")),
			status = RunStatus.valueOf(row.getString("status")),
			errorCode = row.getString("error_code"),
			round = row.getInt("progress"),
			createdAt = row.getTimestamp("created_at").toInstant(),
		)
}
