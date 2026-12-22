package org.kduda.greedy.rules

import org.apache.spark.sql.Row
import org.apache.spark.sql.types.ArrayType
import org.apache.spark.sql.types.LongType
import org.apache.spark.sql.types.StringType
import org.apache.spark.sql.types.StructField
import org.apache.spark.sql.types.StructType
import org.kduda.greedy.rules.testing.TestSpark
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

import scala.jdk.CollectionConverters._

class JdbcDatasetsSpec extends AnyFunSuite with Matchers {

  private val source = new JdbcSource("jdbc:postgresql://db:5432/greedy", "reader", "test-only", 5000)

  test("every column has its name verbatim and its element of each row, in order") {
    val names = Array("a.b", "`x`", " padded ", "łzawienie", "d")
    val schema = StructType(
      Seq(
        StructField("row_no", LongType, nullable = false),
        StructField("vals", ArrayType(StringType), nullable = false)
      )
    )
    val rows = Seq(Row(1L, Seq("1", "", "NULL", " p ", "y")), Row(2L, Seq("2", "\\N", "{a,b}", "ą", "n")))

    val table = JdbcDatasets.named(TestSpark.session.createDataFrame(rows.asJava, schema), names)

    table.columns shouldBe names
    table.schema.map(_.dataType).distinct shouldBe Seq(StringType)
    table.collect().map(_.toSeq).toSet shouldBe
      Set(Seq("1", "", "NULL", " p ", "y"), Seq("2", "\\N", "{a,b}", "ą", "n"))
  }

  test("a dataset is read in ranges of its row numbers") {
    JdbcDatasets.options(source, datasetId = 7, rowCount = 1000, partitions = 4) shouldBe Map(
      "url" -> "jdbc:postgresql://db:5432/greedy",
      "user" -> "reader",
      "password" -> "test-only",
      "driver" -> "org.postgresql.Driver",
      "dbtable" -> "(select row_no, vals from dataset_rows where dataset_id = 7) as t",
      "partitionColumn" -> "row_no",
      "lowerBound" -> "1",
      "upperBound" -> "1001",
      "numPartitions" -> "4",
      "fetchsize" -> "5000"
    )
  }
}
