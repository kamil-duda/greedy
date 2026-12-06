package org.kduda.greedy.rules.testing

import org.kduda.greedy.testing.golden.InputTable

import scala.jdk.CollectionConverters._

/** A table held in memory: column names in upload order and rows of string values, an empty cell as `""`. The common
  * input of the engine (through [[Tables.dataFrame]]) and of the reference implementation.
  */
final case class InMemoryTable(columns: Vector[String], rows: Vector[Vector[String]])

object InMemoryTable {

  /** A table from comma-separated fields, e.g. `literal("A,B,D", "0,1,y", ",1,n")`. An empty field is `""`; values
    * containing commas cannot be expressed here.
    */
  def literal(header: String, rows: String*): InMemoryTable =
    InMemoryTable(header.split(",", -1).toVector, rows.map(_.split(",", -1).toVector).toVector)

  /** A golden input file as read by `InputTables.read`. */
  def fromInput(input: InputTable): InMemoryTable =
    InMemoryTable(input.getColumns.asScala.toVector, input.getRows.asScala.toVector.map(_.asScala.toVector))
}
