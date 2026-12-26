package org.kduda.greedy.rules.oracle

/** How scores are computed and compared. */
sealed trait Arithmetic

object Arithmetic {

  /** Legacy's: Float for RM, poly and the maxCov counts, `β / (log10(α+2) / log10(2))` in double for log. */
  case object Legacy extends Arithmetic

  /** Exact rational comparison, so equal scores tie and unequal ones never do (registry #12). */
  case object Exact extends Arithmetic
}

/** How an inconsistent group picks among decisions with the same count. */
sealed trait McdTies

object McdTies {

  /** Per decision attribute, legacy's whole count-descending decision order with its ties resolved one way; only the
    * order among equal counts matters.
    */
  final case class Ranked(rankings: Map[String, Seq[String]]) extends McdTies

  /** The smallest decision value by code point wins (registry #2). */
  case object ValueAscending extends McdTies
}

/** Whether a group of rows with equal conditions, one of them empty, takes part in the MCD step. */
sealed trait EmptyConditionsInMcd

object EmptyConditionsInMcd {

  /** Legacy's: the group is left as it is (its join never matched the null condition), so induction later fails. */
  case object Legacy extends EmptyConditionsInMcd

  /** The group is merged like any other (registry #10). */
  case object Resolved extends EmptyConditionsInMcd
}

/** What an empty cell and the words for a missing value mean. */
sealed trait MissingValuesReading

object MissingValuesReading {

  /** Legacy's: an empty cell is a value of its own that never wins a group, and the words are ordinary texts. */
  case object Legacy extends MissingValuesReading

  /** Empty cells, `MISSING`, `NULL` and `?` (in any case) are one value; as a decision it takes the row out of the
    * decision table (registry #9).
    */
  case object OneValue extends MissingValuesReading
}

/** The variant of the rule semantics the reference implementation follows: legacy's, the target, or a state between
  * them as the registry changes land one by one.
  */
final case class Semantics(
    arithmetic: Arithmetic,
    mcdTies: McdTies,
    emptyConditionsInMcd: EmptyConditionsInMcd,
    missingValues: MissingValuesReading
)

object Semantics {

  /** The semantics after every registry change. */
  val Target: Semantics =
    Semantics(
      Arithmetic.Exact,
      McdTies.ValueAscending,
      EmptyConditionsInMcd.Resolved,
      MissingValuesReading.OneValue
    )

  /** Legacy semantics, with legacy's MCD tie order given per decision attribute. */
  def legacy(rankings: Map[String, Seq[String]]): Semantics =
    Semantics(Arithmetic.Legacy, McdTies.Ranked(rankings), EmptyConditionsInMcd.Legacy, MissingValuesReading.Legacy)

  /** Legacy semantics with ascending MCD ties: the reference for the interim engine on tables without MCD ties. */
  val LegacyWithAscendingTies: Semantics =
    Semantics(
      Arithmetic.Legacy,
      McdTies.ValueAscending,
      EmptyConditionsInMcd.Legacy,
      MissingValuesReading.Legacy
    )

  /** The registry changes to the semantics, in the order they landed. */
  val RegistryChain: Seq[Int] = Seq(2, 10, 12, 9)

  /** The semantics once registry change `number` has landed, in the order of [[RegistryChain]]. */
  def afterRegistry(number: Int): Semantics = number match {
    case 2  => LegacyWithAscendingTies
    case 10 => LegacyWithAscendingTies.copy(emptyConditionsInMcd = EmptyConditionsInMcd.Resolved)
    case 12 => Target.copy(missingValues = MissingValuesReading.Legacy)
    case 9  => Target
    case _  =>
      throw new IllegalArgumentException(
        s"registry #$number does not change the semantics (${RegistryChain.mkString(", ")} do)"
      )
  }
}
