package org.kduda.greedy.rules

import org.apache.spark.sql.Column
import org.apache.spark.sql.DataFrame
import org.apache.spark.sql.Row
import org.apache.spark.sql.functions.col
import org.apache.spark.sql.functions.lit
import org.apache.spark.sql.functions.when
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

/** The score keys against the reference comparator with legacy arithmetic: keys are compared inside Spark, as the
  * engine compares them.
  */
class ScoresSpec extends AnyFunSuite with Matchers {

  private val heuristics = Heuristic.values.toSeq

  /** Counts with the given RM fraction `m / nTa`. */
  private def rm(m: Long, nTa: Long): Counts = Counts(nTa, nTa - m, nTa, nTa - m)

  /** Counts with the given `beta` and `alpha + 2`. */
  private def log(beta: Long, alphaPlusTwo: Long): Counts = Counts(alphaPlusTwo - 1 + beta, alphaPlusTwo - 1, 1, 1)

  /** Per pair: per heuristic, the sign of key(x) against key(y) as Spark compares them, and eligible(x). */
  private def evaluated(pairs: Seq[(Counts, Counts)]): Seq[(Map[Heuristic, Int], Map[Heuristic, Boolean])] = {
    val schema = StructType(
      Seq(StructField("pair", IntegerType), StructField("side", IntegerType)) ++
        Seq("nT", "nTd", "nTa", "nTad").map(StructField(_, LongType))
    )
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

  test("for 500 generated pairs, keys order and eligibility match the reference with legacy arithmetic") {
    val pairs = Iterator
      .iterate(Seed(20261212L))(_.next)
      .map(seed => Gen.zip(Generators.counts, Generators.counts).pureApply(Gen.Parameters.default, seed))
      .take(500)
      .toSeq
    pairs.zip(evaluated(pairs)).foreach { case ((x, y), (signs, eligible)) =>
      heuristics.foreach { h =>
        withClue(s"$h on $x and $y: ") {
          signs(h) shouldBe OracleScores.compare(h, Arithmetic.Legacy)(x, y)
          eligible(h) shouldBe OracleScores.eligible(h, x)
        }
      }
    }
  }

  test("RM fractions equal as Float32 give equal keys, as in legacy") {
    // 5592385 / 16777154 is just above 1/3 and rounds to 1.0f/3.0f
    val (signs, _) = evaluated(Seq(rm(1, 3) -> rm(5592385, 16777154))).head
    signs(Heuristic.RM) shouldBe 0
  }

  test("log keys tie where legacy doubles tie, and order where they differ") {
    val signs = evaluated(Seq(log(1, 2) -> log(2, 4), log(1, 5) -> log(2, 25), log(1, 5) -> log(3, 125))).map(_._1)
    val (twoFour, fiveTwentyFive, fiveOneTwentyFive) = (signs(0), signs(1), signs(2))
    twoFour(Heuristic.LOG) shouldBe 0
    fiveTwentyFive(Heuristic.LOG) shouldBe 0
    // legacy: 0.430676558073393 against 0.4306765580733931, so the second is better
    fiveOneTwentyFive(Heuristic.LOG) shouldBe 1
  }
}
