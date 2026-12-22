package org.kduda.greedy.app.runs

import org.apache.spark.sql.Dataset
import org.apache.spark.sql.Row
import org.apache.spark.sql.RowFactory
import org.apache.spark.sql.SparkSession
import org.apache.spark.sql.types.DataTypes
import org.kduda.greedy.app.export.Condition
import org.kduda.greedy.app.export.Rule
import org.kduda.greedy.testing.golden.InputTable

/** Input files and rules on their way to and from Spark without PostgreSQL, to compare a stored run with. */
object InputFrames {
	/** [table] as `RuleInduction.induce` takes it: a string column per attribute. */
	fun of(
		session: SparkSession,
		table: InputTable,
	): Dataset<Row> =
		session.createDataFrame(
			table.rows.map { RowFactory.create(*it.toTypedArray()) },
			DataTypes.createStructType(table.columns.map { DataTypes.createStructField(it, DataTypes.StringType, true) }),
		)

	/** The rules in a DataFrame from `RuleInduction.induce`. */
	fun rules(induced: Dataset<Row>): List<Rule> =
		induced.collectAsList().map { row ->
			Rule(
				row.getAs("decision_attribute"),
				row.getList<Row>(row.fieldIndex("conditions")).map { Condition(it.getString(0), it.getString(1)) },
				row.getAs("decision"),
				row.getAs("support"),
			)
		}
}
