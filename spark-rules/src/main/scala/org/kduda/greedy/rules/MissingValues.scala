package org.kduda.greedy.rules

import org.apache.spark.sql.Column
import org.apache.spark.sql.functions.lit
import org.apache.spark.sql.functions.when

import java.util.regex.Pattern

/** Which cells of an uploaded table have no value (registry #9): empty ones, and those that hold one of the words RSES
  * 2.2 writes for a missing value. The words count in any case but not with anything around them, so `" ?"` is a text.
  *
  * In the decision tables and in rules a missing value is the empty text, whichever way the file wrote it.
  */
object MissingValues {
  val Words: Seq[String] = Seq("MISSING", "NULL", "?")

  // Without UNICODE_CASE only A-Z and a-z match in either case, and \z, unlike $, does not skip a line break
  private val Expression = Words.map(Pattern.quote).mkString("(?i)\\A(?:", "|", ")?\\z")
  private val Matching = Pattern.compile(Expression)

  def isMissing(value: String): Boolean = Matching.matcher(value).find()

  /** `value`, or the empty text where it is null or missing. */
  private[rules] def normalized(value: Column): Column =
    when(value.isNull || value.rlike(Expression), lit("")).otherwise(value)
}
