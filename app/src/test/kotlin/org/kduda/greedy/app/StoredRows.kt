package org.kduda.greedy.app

import org.kduda.greedy.app.domain.DatasetId
import org.kduda.greedy.testing.containers.TestStack

/** What is in `dataset_rows`, read as the superuser: the app's own role may not read values. */
object StoredRows {
	/** Row number to values, in row order. */
	fun of(id: DatasetId): List<Pair<Long, List<String>>> =
		TestStack.superuser().use { connection ->
			connection.createStatement().use { statement ->
				statement
					.executeQuery("select row_no, vals from dataset_rows where dataset_id = ${id.value} order by row_no")
					.use { rows ->
						buildList {
							while (rows.next()) {
								add(rows.getLong(1) to (rows.getArray(2).array as Array<*>).map { it as String })
							}
						}
					}
			}
		}
}
