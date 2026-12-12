package org.kduda.greedy.rules

import org.apache.spark.sql.Column
import org.apache.spark.sql.DataFrame
import org.apache.spark.sql.Row
import org.apache.spark.sql.functions.col
import org.apache.spark.sql.functions.lit
import org.apache.spark.sql.functions.when
import org.apache.spark.sql.types.DecimalType
import org.apache.spark.sql.types.IntegerType
import org.apache.spark.sql.types.LongType
import org.apache.spark.sql.types.StructField
import org.apache.spark.sql.types.StructType
import org.kduda.greedy.rules.oracle.Arithmetic
import org.kduda.greedy.rules.oracle.Counts
import org.kduda.greedy.rules.oracle.OracleScores
import org.kduda.greedy.rules.testing.Generators
import org.kduda.greedy.rules.testing.TestSpark
import org.scalacheck.Gen
import org.scalacheck.rng.Seed
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

import scala.jdk.CollectionConverters._

/** The score keys against the reference comparator with exact arithmetic (registry #12): keys are compared inside
  * Spark, as the engine compares them.
  */
class ScoresSpec extends AnyFunSuite with Matchers {

  private val heuristics = Heuristic.values.toSeq

  /** Counts with the given RM fraction `m / nTa`. */
  private def rm(m: Long, nTa: Long): Counts = Counts(nTa, nTa - m, nTa, nTa - m)

  /** Counts with the given poly fraction `beta / (alpha + 1)`. */
  private def poly(beta: Long, alphaPlusOne: Long): Counts = Counts(alphaPlusOne + beta, alphaPlusOne, 1, 1)

  /** Counts with the given `beta` and `alpha + 2`. */
  private def log(beta: Long, alphaPlusTwo: Long): Counts = Counts(alphaPlusTwo - 1 + beta, alphaPlusTwo - 1, 1, 1)

  private val schema = StructType(
    Seq(StructField("pair", IntegerType), StructField("side", IntegerType)) ++
      Seq("nT", "nTd", "nTa", "nTad").map(StructField(_, LongType))
  )

  /** Per pair: per heuristic, the sign of key(x) against key(y) as Spark compares them, and eligible(x). */
  private def evaluated(pairs: Seq[(Counts, Counts)]): Seq[(Map[Heuristic, Int], Map[Heuristic, Boolean])] = {
    val rows = pairs.zipWithIndex.flatMap { case ((x, y), pair) =>
      Seq(x, y).zipWithIndex.map { case (c, side) => Row(pair, side, c.nT, c.nTd, c.nTa, c.nTad) }
    }
    val scored: DataFrame = TestSpark.session
      .createDataFrame(rows.asJava, schema)
      .select(
        Seq(col("pair"), col("side")) ++
          heuristics.flatMap(h => Seq(Scores.key(h).as(s"key_$h"), Scores.eligible(h).as(s"eligible_$h"))): _*
      )
    val x = scored.where(col("side") === 0).as("x")
    val y = scored.where(col("side") === 1).as("y")
    def sign(h: Heuristic): Column = {
      val (kx, ky) = (col(s"x.key_$h"), col(s"y.key_$h"))
      when(kx < ky, lit(-1)).when(kx > ky, lit(1)).otherwise(lit(0)).as(s"sign_$h")
    }
    x.join(y, col("x.pair") === col("y.pair"))
      .select(Seq(col("x.pair")) ++ heuristics.map(sign) ++ heuristics.map(h => col(s"x.eligible_$h")): _*)
      .collect()
      .toSeq
      .sortBy(_.getInt(0))
      .map { row =>
        (
          heuristics.zipWithIndex.map { case (h, i) => h -> row.getInt(1 + i) }.toMap,
          heuristics.zipWithIndex.map { case (h, i) => h -> row.getBoolean(1 + heuristics.size + i) }.toMap
        )
      }
  }

  /** The signs of `heuristic` on each pair, checked against the exact reference too. */
  private def signs(heuristic: Heuristic, pairs: (Counts, Counts)*): Seq[Int] = {
    val computed = evaluated(pairs).map(_._1(heuristic))
    computed shouldBe pairs.map { case (x, y) => OracleScores.compare(heuristic, Arithmetic.Exact)(x, y) }
    computed
  }

  test("for 500 generated pairs, keys order and eligibility match the reference with exact arithmetic") {
    val pairs = Iterator
      .iterate(Seed(20261212L))(_.next)
      .map(seed => Gen.zip(Generators.counts, Generators.counts).pureApply(Gen.Parameters.default, seed))
      .take(500)
      .toSeq
    pairs.zip(evaluated(pairs)).foreach { case ((x, y), (signs, eligible)) =>
      heuristics.foreach { h =>
        withClue(s"$h on $x and $y: ") {
          signs(h) shouldBe OracleScores.compare(h, Arithmetic.Exact)(x, y)
          eligible(h) shouldBe OracleScores.eligible(h, x)
        }
      }
    }
  }

  test("RM orders fractions exactly below 10^9 rows") {
    signs(
      Heuristic.RM,
      // equal as Float32, which legacy tied: 5592385 / 16777154 is just above 1/3
      rm(1, 3) -> rm(5592385, 16777154),
      // Farey neighbours, just over 10^-18 apart
      rm(499999998, 999999997) -> rm(499999999, 999999999),
      rm(1, 2) -> rm(499999999, 999999998)
    ) shouldBe Seq(-1, -1, 0)
  }

  test("poly orders fractions exactly where Float32 ties them") {
    signs(Heuristic.POLY, poly(1, 3) -> poly(5592385, 16777154), poly(1, 2) -> poly(499999999, 999999998)) shouldBe
      Seq(1, 0)
  }

  test("log keys tie exactly where the scores are equal, and keep the exact order elsewhere") {
    signs(
      Heuristic.LOG,
      log(1, 5) -> log(2, 25),
      log(3, 8) -> log(1, 2),
      log(2, 9) -> log(3, 27),
      // legacy's doubles ordered this tie (0.430676558073393 against 0.4306765580733931)
      log(1, 5) -> log(3, 125),
      log(1, 6) -> log(1, 7),
      log(0, 6) -> log(0, 7)
    ) shouldBe Seq(0, 0, 0, 0, -1, 0)
  }

  test("RM and poly keys are decimals with at least 18 fraction digits, whatever allowPrecisionLoss says") {
    val conf = TestSpark.session.conf
    val setting = "spark.sql.decimalOperations.allowPrecisionLoss"
    val original = conf.getOption(setting)
    val counts = TestSpark.session.createDataFrame(Seq(Row(0, 0, 1L, 1L, 1L, 1L)).asJava, schema)
    try
      Seq("true", "false").foreach { value =>
        conf.set(setting, value)
        Seq(Heuristic.RM, Heuristic.POLY).foreach { h =>
          withClue(s"$h with $setting=$value: ") {
            counts.select(Scores.key(h)).schema.head.dataType match {
              case decimal: DecimalType =>
                decimal.precision shouldBe 38
                decimal.scale should be >= 18
              case other => fail(s"not a decimal: $other")
            }
          }
        }
      }
    finally original.fold(conf.unset(setting))(conf.set(setting, _))
  }
}
