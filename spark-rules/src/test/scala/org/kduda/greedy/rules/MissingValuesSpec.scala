package org.kduda.greedy.rules

import org.kduda.greedy.rules.testing.TestSpark
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

import scala.jdk.CollectionConverters._

class MissingValuesSpec extends AnyFunSuite with Matchers {

  private val missing = Seq("", "?", "MISSING", "NULL", "missing", "null", "Missing", "nUlL")
  private val texts = Seq(" ", " ?", "? ", "??", "?\n", "\n", "N/A", "NULLS", "mıssıng", "MİSSİNG", "0", "-")

  test("an empty text and the words in any case are missing, nothing else is") {
    missing.filterNot(MissingValues.isMissing) shouldBe empty
    texts.filter(MissingValues.isMissing) shouldBe empty
    MissingValues.Words.filterNot(MissingValues.isMissing) shouldBe empty
  }

  test("a column gives an empty text for what is missing, null included, and leaves the rest") {
    val spark = TestSpark.session
    import org.apache.spark.sql.functions._
    import org.apache.spark.sql.Encoders
    val values = spark.createDataset((missing ++ texts).asJava)(Encoders.STRING).toDF("v")
    values.select(col("v"), MissingValues.normalized(col("v"))).collect().toSeq.foreach { row =>
      withClue(s"'${row.getString(0)}': ") {
        row.getString(1) shouldBe (if (missing.contains(row.getString(0))) "" else row.getString(0))
      }
    }
    spark.range(1).select(MissingValues.normalized(lit(null).cast("string"))).head().getString(0) shouldBe ""
  }
}
