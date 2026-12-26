package org.kduda.greedy.rules.benchmark

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.SerializationFeature
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.ObjectNode

import java.nio.file.Files
import java.nio.file.Path
import scala.jdk.CollectionConverters._

/** One number for the Connect server, which plans and keeps the state of a run, and one for the executor, which holds
  * the rows.
  */
final case class PerProcess(driver: Double, executor: Double)

/** The end of a round, in a run that stops there for a garbage collection.
  *
  * @param heap
  *   bytes still in use after it
  * @param checkpoints
  *   bytes of the tables that Spark keeps between rounds
  */
final case class RoundMeasured(jobs: Int, tasks: Int, heap: PerProcess, checkpoints: Double)

/** What a case took.
  *
  * @param commit
  *   the state of the code, with a word when the engine had changes that were in no commit
  * @param problem
  *   why there are no more numbers: the time was up, or what Spark said
  * @param note
  *   what is different about these numbers
  * @param dataHash
  *   of the table, in any order of its rows
  * @param rulesHash
  *   of the rules, in any order
  * @param seconds
  *   of each run whose time counts
  * @param roundSeconds
  *   of each round, in the run in the middle of those
  * @param cpuSeconds
  *   of both processes with everything they do, in the same run, as are `peak` and `collecting`
  * @param peak
  *   the most memory the processes of each container held, without what the system keeps of files. Java keeps memory it
  *   has once taken, so this follows the limits it was given more than what the engine needs
  * @param collecting
  *   seconds in the garbage collector
  * @param rounds
  *   from a run of its own; none if that did not end
  * @param taskMemory
  *   working memory of a task in bytes, on average in the stage where that is the most
  * @param spilled
  *   bytes that did not fit in the memory and went to disk
  * @param shuffled
  *   bytes that went from one stage to the next
  */
final case class CaseMeasured(
    name: String,
    group: String,
    rows: Long,
    columns: Int,
    commit: String,
    date: String,
    problem: Option[String],
    note: Option[String],
    dataHash: String,
    rules: Long,
    rulesHash: String,
    seconds: Seq[Double],
    roundSeconds: Seq[Double],
    cpuSeconds: PerProcess,
    peak: PerProcess,
    collecting: PerProcess,
    rounds: Seq[RoundMeasured],
    taskMemory: Double,
    spilled: Double,
    shuffled: Double
) {
  def median: Double = Measured.median(seconds)

  /** The most of `value` at the end of a round. */
  def most(value: RoundMeasured => Double): Option[Double] = rounds.map(value).maxOption
}

/** A series of cases, all with the same engine on the same machine.
  *
  * @param machine
  *   what Docker has; two series can be compared only when it is the same
  * @param settings
  *   Spark's own, which a change of the engine may include
  */
final case class Measured(
    label: String,
    machine: Map[String, String],
    settings: Map[String, String],
    cases: Seq[CaseMeasured]
)

/** Series as JSON files. */
object Measured {
  private val mapper = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT)

  def median(values: Seq[Double]): Double = if (values.isEmpty) 0 else values.sorted.apply(values.size / 2)

  def write(measured: Measured, file: Path): Unit = {
    val root = mapper.createObjectNode()
    root.put("label", measured.label)
    texts(root.putObject("machine"), measured.machine)
    texts(root.putObject("settings"), measured.settings)
    val cases = root.putArray("cases")
    measured.cases.foreach(write(_, cases.addObject()))
    Files.createDirectories(file.getParent)
    Files.writeString(file, mapper.writeValueAsString(root) + "\n")
  }

  private def write(measured: CaseMeasured, node: ObjectNode): Unit = {
    import measured._
    node.put("name", name).put("group", group).put("rows", rows).put("columns", columns)
    node.put("commit", commit).put("date", date)
    problem.foreach(node.put("problem", _))
    note.foreach(node.put("note", _))
    node.put("dataHash", dataHash).put("rules", measured.rules).put("rulesHash", rulesHash)
    numbers(node.putArray("seconds"), seconds)
    numbers(node.putArray("roundSeconds"), roundSeconds)
    both(node.putObject("cpuSeconds"), cpuSeconds)
    both(node.putObject("peak"), peak)
    both(node.putObject("collecting"), collecting)
    val ends = node.putArray("rounds")
    rounds.foreach { round =>
      val end = ends.addObject().put("jobs", round.jobs).put("tasks", round.tasks)
      both(end.putObject("heap"), round.heap)
      end.put("checkpoints", round.checkpoints)
    }
    node.put("taskMemory", taskMemory).put("spilled", spilled).put("shuffled", shuffled): Unit
  }

  private def texts(node: ObjectNode, values: Map[String, String]): Unit =
    values.toSeq.sorted.foreach { case (key, value) => node.put(key, value) }

  private def numbers(node: ArrayNode, values: Seq[Double]): Unit = values.foreach(node.add(_: Double))

  private def both(node: ObjectNode, values: PerProcess): Unit =
    node.put("driver", values.driver).put("executor", values.executor): Unit

  def read(file: Path): Measured = {
    val root = mapper.readTree(Files.readString(file))
    Measured(
      root.get("label").asText,
      texts(root.get("machine")),
      texts(root.get("settings")),
      root.get("cases").elements().asScala.toSeq.map(readCase)
    )
  }

  private def readCase(node: JsonNode) = CaseMeasured(
    node.get("name").asText,
    node.get("group").asText,
    node.get("rows").asLong,
    node.get("columns").asInt,
    node.get("commit").asText,
    node.get("date").asText,
    Option(node.get("problem")).map(_.asText),
    Option(node.get("note")).map(_.asText),
    node.get("dataHash").asText,
    node.get("rules").asLong,
    node.get("rulesHash").asText,
    numbers(node.get("seconds")),
    numbers(node.get("roundSeconds")),
    both(node.get("cpuSeconds")),
    both(node.get("peak")),
    both(node.get("collecting")),
    node.get("rounds").elements().asScala.toSeq.map { end =>
      RoundMeasured(
        end.get("jobs").asInt,
        end.get("tasks").asInt,
        both(end.get("heap")),
        end.get("checkpoints").asDouble
      )
    },
    node.get("taskMemory").asDouble,
    node.get("spilled").asDouble,
    node.get("shuffled").asDouble
  )

  private def texts(node: JsonNode): Map[String, String] =
    node.fieldNames().asScala.map(key => key -> node.get(key).asText).toMap

  private def numbers(node: JsonNode): Seq[Double] = node.elements().asScala.map(_.asDouble).toSeq

  private def both(node: JsonNode) = PerProcess(node.get("driver").asDouble, node.get("executor").asDouble)
}
