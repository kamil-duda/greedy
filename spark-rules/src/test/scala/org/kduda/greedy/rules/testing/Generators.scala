package org.kduda.greedy.rules.testing

import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import org.kduda.greedy.rules.oracle.Counts
import org.scalacheck.Gen

/** ScalaCheck generators. Domains are small, so duplicate rows, inconsistencies, MCD ties and score ties are common. */
object Generators {

  /** Successful samples per property: system property `greedy.scalacheck.tests`, default 25. */
  val minSuccessful: Int = sys.props.get("greedy.scalacheck.tests").map(_.toInt).getOrElse(25)

  /** Threads that check samples at a time: system property `greedy.scalacheck.workers`, default 1. */
  val workers: Int = sys.props.get("greedy.scalacheck.workers").map(_.toInt).getOrElse(1)

  /** 0-40 rows, condition columns `c1`..`cK` (K in 1-5) and the decision `d`. Each column takes 1-4 values from
    * `0 1 2 3` (the decision 1-3 from `a b c`); each cell is missing with probability 0.05.
    */
  val tables: Gen[InMemoryTable] = for {
    conditionCount <- Gen.choose(1, 5)
    rowCount <- Gen.choose(0, 40)
    conditionDomains <- Gen.listOfN(conditionCount, domain(Seq("0", "1", "2", "3")))
    decisionDomain <- domain(Seq("a", "b", "c"))
    rows <- Gen.listOfN(
      rowCount,
      Gen.sequence[Vector[String], String]((conditionDomains :+ decisionDomain).map(cell(_)))
    )
  } yield InMemoryTable((1 to conditionCount).map(i => s"c$i").toVector :+ "d", rows.toVector)

  /** Column names a reader may deliver that are awkward in Spark: dots, backticks, spaces, non-ASCII, internal names.
    */
  val AwkwardNames: Seq[String] =
    Seq("a.b", "`x`", "c d", " padded ", "łzawienie", "table", "row", "c0", "decision", "Z")

  /** Values whose orders differ: text against number (`10` < `9`), UTF-16 against code points (U+FFFF < 😀). */
  val AwkwardValues: Seq[String] = Seq("9", "10", "ą", "Z", "\uFFFF", "\uD83D\uDE00")

  /** Wider and stranger than [[tables]], for the larger engine-vs-reference run of the `golden` task: 1-7 condition
    * columns and a decision with distinct [[AwkwardNames]], 0-120 rows, each column 1-4 of the [[AwkwardValues]]; each
    * cell is missing with probability 0.08.
    */
  val wideTables: Gen[InMemoryTable] = for {
    conditionCount <- Gen.choose(1, 7)
    rowCount <- Gen.choose(0, 120)
    names <- Gen.pick(conditionCount + 1, AwkwardNames)
    domains <- Gen.listOfN(conditionCount + 1, domain(AwkwardValues))
    rows <- Gen.listOfN(rowCount, Gen.sequence[Vector[String], String](domains.map(cell(_, missingPercent = 8))))
  } yield InMemoryTable(names.toVector, rows.toVector)

  val modes: Gen[Mode] = Gen.oneOf(Mode.values.toSeq)

  val heuristics: Gen[Heuristic] = Gen.oneOf(Heuristic.values.toSeq)

  /** Counts that can occur together: `1 <= nTad <= min(nTa, nTd)`, `nTa - nTad <= nT - nTd`, `nTa <= nT`. Mostly small,
    * so ties are common, sometimes up to a thousand.
    */
  val counts: Gen[Counts] = for {
    nTad <- count.map(_ + 1)
    m <- count
    alpha <- count
    beta <- count
  } yield Counts(nTad + alpha + m + beta, nTad + alpha, nTad + m, nTad)

  private def count: Gen[Long] = Gen.frequency(4 -> Gen.choose(0L, 6L), 1 -> Gen.choose(0L, 1000L))

  private def domain(values: Seq[String]): Gen[Seq[String]] =
    Gen.choose(1, math.min(4, values.size)).flatMap(size => Gen.pick(size, values)).map(_.toSeq)

  private def cell(domain: Seq[String], missingPercent: Int = 5): Gen[String] =
    Gen.frequency(
      missingPercent -> Gen.oneOf("", "?", "NULL", "missing"),
      (100 - missingPercent) -> Gen.oneOf(domain)
    )
}
